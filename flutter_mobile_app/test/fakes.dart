import 'dart:convert';

import 'package:bms_mobile/core/authenticator.dart';
import 'package:bms_mobile/core/session.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';

const base = 'http://api.test/api/v1';
const issuer = 'http://keycloak.test/realms/bms';

const signedIn = Session(accessToken: 'a1', refreshToken: 'r1');
const refreshed = Session(accessToken: 'a2', refreshToken: 'r2');

/// What `GET /me` answers an owner, an assistant given nothing, an
/// administrator: only the fields the phone reads, and one it does not.
Map<String, dynamic> me({bool admin = false, List<String> permissions = const ['BUILDING_READ']}) => {
  'name': 'Zoë Owner',
  'admin': admin,
  'permissions': permissions,
};

/// What `GET /buildings` answers: a page.
Map<String, dynamic> buildingsPage(List<Map<String, dynamic>> items) => {
  'items': items,
  'total': items.length,
  'limit': 200,
  'offset': 0,
};

Map<String, dynamic> building(String name, {String? street, String? city, int apartments = 0}) => {
  'id': 'id-$name',
  'name': name,
  'street': street,
  'city': city,
  'postalCode': city == null ? null : '10969',
  'country': 'DE',
  'notes': null,
  'currency': 'EUR',
  'apartmentCount': apartments,
};

/// As the backend writes JSON: no charset in the content type, and text that
/// is not ASCII.
http.Response json(Object body, [int status = 200]) =>
    http.Response.bytes(utf8.encode(jsonEncode(body)), status, headers: {'content-type': 'application/json'});

http.Response refused(int status, String code) => json({
  'error': {'code': code, 'message': code},
}, status);

/// A backend that answers each request with `handler`, recording them.
class FakeBackend {
  FakeBackend(this.handler);

  final Future<http.Response> Function(http.Request request) handler;
  final requests = <http.Request>[];

  late final client = MockClient((request) {
    requests.add(request);
    return handler(request);
  });

  List<String> get paths => [for (final request in requests) request.url.path.replaceFirst('/api/v1', '')];
}

/// Keycloak without a browser: each call answers as told, and is counted.
class FakeAuthenticator implements Authenticator {
  FakeAuthenticator({this.signInAnswer, this.refreshAnswer});

  /// What the sign-in gives: a session, null for a closed browser, or an
  /// exception to throw.
  Object? signInAnswer;

  /// What the refresh gives: a session, null for a refusal, an exception, or
  /// a future of one, to hold the refresh in flight.
  Object? refreshAnswer;

  int refreshes = 0;
  final signedOut = <Session>[];

  @override
  Future<Session?> signIn() async => _answer(signInAnswer);

  @override
  Future<Session?> refresh(Session session) async {
    refreshes++;
    final answer = refreshAnswer;
    return _answer(answer is Future ? await answer : answer);
  }

  @override
  Future<void> signOut(Session session) async => signedOut.add(session);

  Session? _answer(Object? answer) => switch (answer) {
    final Exception failure => throw failure,
    final Session? session => session,
    _ => throw StateError('not a session: $answer'),
  };
}
