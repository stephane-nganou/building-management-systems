import 'dart:async';
import 'dart:convert';

import 'package:http/http.dart' as http;

import 'authenticator.dart';
import 'config.dart';
import 'session.dart';
import 'store.dart';

/// A refusal from the API: the status and the envelope's code (BM-36).
/// Clients switch on the code and keep their own words. Status 0 is no
/// answer at all: no network, or none in time.
class ApiException implements Exception {
  const ApiException(this.status, this.code);

  final int status;
  final String code;

  /// Nothing judged the request: no answer, or a proxy's in front of a
  /// backend that gave none.
  bool get unanswered => status == 0 || status == 502 || status == 503 || status == 504;

  @override
  String toString() => 'ApiException($status, $code)';
}

/// Every request the app makes, with the session's bearer token. HMS's
/// client (HMS-19), with Keycloak holding the session (BM-40).
///
/// Nothing refreshes on a timer: a 401 spends the refresh token once, one
/// refresh in flight at a time, and retries. A 401 on the fresh token, or a
/// refresh Keycloak refused, ends the session rather than loop; no answer or a
/// 5xx to the refresh fails the request and keeps it.
class ApiClient {
  ApiClient(this._http, this._store, this._authenticator, {this.base = apiBase});

  static const timeout = Duration(seconds: 15);

  final http.Client _http;
  final Store _store;
  final Authenticator _authenticator;
  final String base;

  Session? _session;
  Future<bool>? _refreshing;

  /// Called when the session ends without the person asking.
  void Function()? onSessionEnded;

  Session? get session => _session;

  /// Picks up the session the last run left behind, without the network.
  Future<void> restore() async {
    final stored = await _store.read();
    _session = stored == null ? null : Session.fromJson(jsonDecode(stored) as Map<String, dynamic>);
  }

  Future<void> start(Session session) async {
    _session = session;
    await _store.write(jsonEncode(session.toJson()));
  }

  /// Forgets the session here first, then tells Keycloak; a failure there
  /// leaves an offline session that idles out, never a phone that cannot
  /// sign out.
  Future<void> signOut() async {
    final ending = _session;
    await _end();
    if (ending == null) {
      return;
    }
    try {
      await _authenticator.signOut(ending);
    } on ApiException {
      // Offline: Keycloak's session idles out instead.
    }
  }

  Future<dynamic> get(String path) async {
    final response = await _authorized('GET', path);
    if (response.statusCode >= 400) {
      throw _refused(response);
    }
    return response.body.isEmpty ? null : jsonDecode(response.body);
  }

  Future<http.Response> _authorized(String method, String path) async {
    final sent = _session;
    var response = await _request(method, path, sent?.accessToken);
    if (response.statusCode == 401 && sent != null && await _refresh(sent)) {
      response = await _request(method, path, _session!.accessToken);
      if (response.statusCode == 401) {
        await _endBySession();
      }
    }
    return response;
  }

  /// Whether a fresh pair is held. If another request already refreshed the
  /// pair `sent` carried, that one is used rather than spending it again.
  Future<bool> _refresh(Session sent) {
    if (!identical(_session, sent)) {
      return Future.value(_session != null);
    }
    return _refreshing ??= _rotate(sent).whenComplete(() => _refreshing = null);
  }

  Future<bool> _rotate(Session sent) async {
    final fresh = await _authenticator.refresh(sent);
    if (fresh == null) {
      await _endBySession();
      return false;
    }
    await start(fresh);
    return true;
  }

  Future<void> _endBySession() async {
    await _end();
    onSessionEnded?.call();
  }

  Future<void> _end() async {
    _session = null;
    await _store.clear();
  }

  Future<http.Response> _request(String method, String path, String? token) async {
    final request = http.Request(method, Uri.parse('$base$path'));
    if (token != null) {
      request.headers['Authorization'] = 'Bearer $token';
    }
    try {
      return await http.Response.fromStream(await _http.send(request)).timeout(timeout);
    } on http.ClientException {
      throw const ApiException(0, '');
    } on TimeoutException {
      throw const ApiException(0, '');
    }
  }

  /// The envelope's code; none when a proxy answered in its own words.
  ApiException _refused(http.Response response) {
    final code = switch (_decoded(response.body)) {
      {'error': {'code': final String code}} => code,
      _ => '',
    };
    return ApiException(response.statusCode, code);
  }

  Object? _decoded(String body) {
    try {
      return jsonDecode(body);
    } on FormatException {
      return null;
    }
  }
}
