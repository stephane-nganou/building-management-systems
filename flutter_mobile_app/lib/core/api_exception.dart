import 'dart:async';
import 'dart:convert';

import 'package:http/http.dart' as http;

/// A refusal from the API or Keycloak: the status and the envelope's code
/// (BM-36). Clients switch on the code and keep their own words. Status 0 is
/// no answer at all: no network, none in time, or one that is no JSON.
class ApiException implements Exception {
  const ApiException(this.status, this.code);

  static const none = ApiException(0, '');

  final int status;
  final String code;

  /// Nothing judged the request: no answer, or a proxy's in front of a
  /// backend that gave none.
  bool get unanswered => status == 0 || status == 502 || status == 503 || status == 504;

  @override
  String toString() => 'ApiException($status, $code)';
}

const timeout = Duration(seconds: 15);

/// `send`'s response, or [ApiException.none] when there was none in time.
Future<http.Response> answered(Future<http.Response> send) async {
  try {
    return await send.timeout(timeout);
  } on http.ClientException {
    throw ApiException.none;
  } on TimeoutException {
    throw ApiException.none;
  }
}

/// A success's JSON; one that is none, a captive portal's page say, is no
/// answer.
dynamic jsonOf(http.Response response) {
  try {
    return response.body.isEmpty ? null : jsonDecode(response.body);
  } on FormatException {
    throw ApiException.none;
  }
}
