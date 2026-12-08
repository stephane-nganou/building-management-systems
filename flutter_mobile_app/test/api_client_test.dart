import 'dart:async';

import 'package:bms_mobile/core/api_client.dart';
import 'package:bms_mobile/core/session.dart';
import 'package:bms_mobile/core/store.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;

import 'fakes.dart';

void main() {
  ApiClient clientFor(FakeBackend backend, FakeAuthenticator keycloak, [MemoryStore? store]) =>
      ApiClient(backend.client, store ?? MemoryStore(), keycloak, base: base);

  /// Refuses the lapsed token `a1`, accepts the refreshed `a2`.
  FakeBackend lapsed() => FakeBackend(
    (request) async =>
        request.headers['Authorization'] == 'Bearer a2' ? json({'ok': true}) : refused(401, 'not_signed_in'),
  );

  test('every request carries the bearer, on the versioned API', () async {
    final backend = FakeBackend((_) async => json({}));
    final client = clientFor(backend, FakeAuthenticator());
    await client.start(signedIn);

    await client.get('/me');

    final request = backend.requests.single;
    expect(request.url.toString(), '$base/me');
    expect(request.headers['Authorization'], 'Bearer a1');
  });

  test('a refusal is its envelope code; a proxy page is no code', () async {
    final enveloped = clientFor(FakeBackend((_) async => refused(403, 'account_suspended')), FakeAuthenticator());
    final proxied = clientFor(FakeBackend((_) async => json('<html>bad gateway</html>', 502)), FakeAuthenticator());

    await expectLater(
      enveloped.get('/buildings'),
      throwsA(isA<ApiException>().having((e) => e.code, 'code', 'account_suspended')),
    );
    await expectLater(
      proxied.get('/buildings'),
      throwsA(isA<ApiException>().having((e) => e.unanswered, 'unanswered', true)),
    );
  });

  test('a session is stored, and the next run picks it up without the network', () async {
    final store = MemoryStore();
    await clientFor(FakeBackend((_) async => json({})), FakeAuthenticator(), store).start(signedIn);

    final next = clientFor(FakeBackend((_) async => json({})), FakeAuthenticator(), store);
    await next.restore();

    expect(next.session?.accessToken, 'a1');
  });

  test('a 401 refreshes once at Keycloak and retries with the fresh token', () async {
    final backend = lapsed();
    final keycloak = FakeAuthenticator(refreshAnswer: refreshed);
    final store = MemoryStore();
    final client = clientFor(backend, keycloak, store);
    await client.start(signedIn);

    expect(await client.get('/me'), {'ok': true});

    expect(keycloak.refreshes, 1);
    expect([for (final request in backend.requests) request.headers['Authorization']], ['Bearer a1', 'Bearer a2']);
    expect(store.value, contains('r2'));
  });

  test('requests refused together spend the refresh token once', () async {
    final keycloak = FakeAuthenticator(refreshAnswer: refreshed);
    final client = clientFor(lapsed(), keycloak);
    await client.start(signedIn);

    await Future.wait([client.get('/me'), client.get('/buildings')]);

    expect(keycloak.refreshes, 1);
  });

  test('a refresh Keycloak refuses ends the session, and says so', () async {
    final store = MemoryStore();
    final client = clientFor(lapsed(), FakeAuthenticator(refreshAnswer: null), store);
    var ended = false;
    client.onSessionEnded = () => ended = true;
    await client.start(signedIn);

    await expectLater(client.get('/me'), throwsA(isA<ApiException>().having((e) => e.status, 'status', 401)));

    expect(client.session, isNull);
    expect(store.value, isNull);
    expect(ended, isTrue);
  });

  test('a refresh Keycloak does not answer fails the request and keeps the session', () async {
    final client = clientFor(lapsed(), FakeAuthenticator(refreshAnswer: const ApiException(0, '')));
    await client.start(signedIn);

    await expectLater(client.get('/me'), throwsA(isA<ApiException>().having((e) => e.unanswered, 'unanswered', true)));

    expect(client.session, isNotNull);
  });

  test('a 401 on the fresh token ends the session rather than loop', () async {
    final backend = FakeBackend((_) async => refused(401, 'not_signed_in'));
    final keycloak = FakeAuthenticator(refreshAnswer: refreshed);
    final client = clientFor(backend, keycloak);
    await client.start(signedIn);

    await expectLater(client.get('/me'), throwsA(isA<ApiException>()));

    expect(keycloak.refreshes, 1);
    expect(backend.requests, hasLength(2));
    expect(client.session, isNull);
  });

  test('sign-out forgets the session first, then ends it at Keycloak', () async {
    final store = MemoryStore();
    final keycloak = FakeAuthenticator();
    final client = clientFor(FakeBackend((_) async => json({})), keycloak, store);
    await client.start(signedIn);

    await client.signOut();

    expect(store.value, isNull);
    expect(keycloak.signedOut.single.refreshToken, 'r1');
  });

  test('a refresh that lands after sign-out does not bring the session back', () async {
    final store = MemoryStore();
    final pending = Completer<Session?>();
    final client = clientFor(lapsed(), FakeAuthenticator(refreshAnswer: pending.future), store);
    await client.start(signedIn);

    final request = client.get('/me');
    await pumpEventQueue();
    await client.signOut();
    pending.complete(refreshed);

    await expectLater(request, throwsA(isA<ApiException>()));
    expect(client.session, isNull);
    expect(store.value, isNull);
  });

  test('a success that is no JSON, a captive portal say, is no answer', () async {
    final client = clientFor(
      FakeBackend((_) async => http.Response('<html>sign in to the wifi</html>', 200)),
      FakeAuthenticator(),
    );

    await expectLater(client.get('/me'), throwsA(isA<ApiException>().having((e) => e.unanswered, 'unanswered', true)));
  });
}
