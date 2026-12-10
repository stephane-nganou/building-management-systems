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

/// What a list answers: a page.
Map<String, dynamic> page(List<Map<String, dynamic>> items) => {
  'items': items,
  'total': items.length,
  'limit': 200,
  'offset': 0,
};

/// What a list of `items` answers `request`: the page its offset and limit
/// ask for, as the backend pages (BM-41).
Map<String, dynamic> pageOf(List<Map<String, dynamic>> items, http.Request request) {
  final offset = int.parse(request.url.queryParameters['offset'] ?? '0');
  final limit = int.parse(request.url.queryParameters['limit'] ?? '50');
  return {'items': items.skip(offset).take(limit).toList(), 'total': items.length, 'limit': limit, 'offset': offset};
}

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

/// What `GET /apartments` answers for one apartment: every field the backend
/// writes, as it writes them, money as a JSON number.
Map<String, dynamic> apartment(
  String label, {
  int rooms = 3,
  num rent = 850,
  String status = 'OCCUPIED',
  String currency = 'EUR',
}) => {
  'id': 'apt-$label',
  'buildingId': 'id-Lindenhof',
  'buildingName': 'Lindenhof',
  'label': label,
  'floor': 1,
  'sizeSqm': 72.5,
  'rooms': rooms,
  'bedrooms': 2,
  'bathrooms': 1,
  'kitchens': 1,
  'toilets': 2,
  'baseRent': rent,
  'utilitiesAdvance': 120,
  'status': status,
  'currency': currency,
};

/// What `GET /tenants` answers for one tenant of `apartmentLabel`.
Map<String, dynamic> tenant(String apartmentLabel, String firstName, String lastName, {bool active = true}) => {
  'id': 'tenant-$lastName',
  'apartmentId': 'apt-$apartmentLabel',
  'apartmentLabel': apartmentLabel,
  'buildingId': 'id-Lindenhof',
  'buildingName': 'Lindenhof',
  'firstName': firstName,
  'lastName': lastName,
  'email': null,
  'phone': null,
  'leaseStart': '2025-01-01',
  'leaseEnd': null,
  'deposit': 1700,
  'active': active,
  'currency': 'EUR',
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
