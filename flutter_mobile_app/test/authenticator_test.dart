import 'package:bms_mobile/core/api_client.dart';
import 'package:bms_mobile/core/authenticator.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;

import 'fakes.dart';

/// The refresh and the sign-out, which are plain posts to Keycloak. The
/// sign-in opens the system browser, so it is walked on a phone instead.
void main() {
  KeycloakAuthenticator keycloakFor(FakeBackend backend) => KeycloakAuthenticator(backend.client, issuer: issuer);

  test('a refresh posts the refresh token as bms-mobile and keeps the fresh pair', () async {
    final backend = FakeBackend(
      (_) async => json({'access_token': 'a2', 'refresh_token': 'r2', 'token_type': 'Bearer'}),
    );

    final fresh = await keycloakFor(backend).refresh(signedIn);

    final request = backend.requests.single;
    expect(request.url.toString(), '$issuer/protocol/openid-connect/token');
    expect(request.bodyFields, {'grant_type': 'refresh_token', 'client_id': 'bms-mobile', 'refresh_token': 'r1'});
    expect((fresh!.accessToken, fresh.refreshToken), ('a2', 'r2'));
  });

  test('a refresh token Keycloak refuses is no session', () async {
    final backend = FakeBackend((_) async => json({'error': 'invalid_grant'}, 400));

    expect(await keycloakFor(backend).refresh(signedIn), isNull);
  });

  test('Keycloak failing or out of reach is no answer, not a refusal', () async {
    final failing = FakeBackend((_) async => json({}, 503));
    final unreachable = FakeBackend((_) async => throw http.ClientException('no route'));

    await expectLater(
      keycloakFor(failing).refresh(signedIn),
      throwsA(isA<ApiException>().having((e) => e.unanswered, 'unanswered', true)),
    );
    await expectLater(
      keycloakFor(unreachable).refresh(signedIn),
      throwsA(isA<ApiException>().having((e) => e.status, 'status', 0)),
    );
  });

  test('only Keycloak refusing the token ends the session: a proxy\'s 4xx does not', () async {
    final limited = FakeBackend((_) async => http.Response('slow down', 429));

    await expectLater(
      keycloakFor(limited).refresh(signedIn),
      throwsA(isA<ApiException>().having((e) => e.status, 'status', 429)),
    );
  });

  test('a success that is no JSON is no answer', () async {
    final portal = FakeBackend((_) async => http.Response('<html>sign in to the wifi</html>', 200));

    await expectLater(
      keycloakFor(portal).refresh(signedIn),
      throwsA(isA<ApiException>().having((e) => e.status, 'status', 0)),
    );
  });

  test('a sign-out ends the offline session by its refresh token', () async {
    final backend = FakeBackend((_) async => http.Response('', 204));

    await keycloakFor(backend).signOut(signedIn);

    final request = backend.requests.single;
    expect(request.url.toString(), '$issuer/protocol/openid-connect/logout');
    expect(request.bodyFields, {'client_id': 'bms-mobile', 'refresh_token': 'r1'});
  });
}
