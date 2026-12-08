import 'package:flutter_appauth/flutter_appauth.dart';
import 'package:http/http.dart' as http;

import 'api_exception.dart';
import 'config.dart';
import 'session.dart';

/// Signing in failed in the browser or at the code exchange; the person did
/// not just close it.
class SignInFailed implements Exception {
  const SignInFailed(this.reason);

  final String reason;

  @override
  String toString() => 'SignInFailed($reason)';
}

/// What the app asks of Keycloak. An interface, so the tests sign in with a
/// fake and never open a browser.
abstract interface class Authenticator {
  /// Keycloak's own page in the system browser; null when the person closed
  /// it. Throws [SignInFailed] otherwise.
  Future<Session?> signIn();

  /// A fresh pair for `session`'s refresh token; null when Keycloak refused it
  /// (400 or 401), which ends the session. Throws [ApiException] on any other
  /// answer, a proxy's included, or none.
  Future<Session?> refresh(Session session);

  /// Ends the offline session at Keycloak, so its refresh token is dead.
  /// Throws [ApiException] when Keycloak did not answer.
  Future<void> signOut(Session session);
}

/// The authorization code flow with PKCE as the public client bms-mobile
/// (BM-40): AppAuth opens the browser and exchanges the code; a refresh and a
/// sign-out are plain form posts to Keycloak's endpoints.
class KeycloakAuthenticator implements Authenticator {
  KeycloakAuthenticator(this._http, {this.issuer = keycloakIssuer});

  final http.Client _http;
  final String issuer;
  final _appAuth = const FlutterAppAuth();

  String get _endpoints => '$issuer/protocol/openid-connect';

  @override
  Future<Session?> signIn() async {
    try {
      final result = await _appAuth.authorizeAndExchangeCode(
        AuthorizationTokenRequest(
          clientId,
          redirectUri,
          serviceConfiguration: AuthorizationServiceConfiguration(
            authorizationEndpoint: '$_endpoints/auth',
            tokenEndpoint: '$_endpoints/token',
          ),
          scopes: const ['openid', 'offline_access'],
          // Always the password: the browser may still hold someone else's
          // Keycloak session, and a phone changes hands.
          promptValues: const [Prompt.login],
          allowInsecureConnections: issuer.startsWith('http://'),
        ),
      );
      return Session(accessToken: result.accessToken!, refreshToken: result.refreshToken!);
    } on FlutterAppAuthUserCancelledException {
      return null;
    } on FlutterAppAuthPlatformException catch (failure) {
      throw SignInFailed(failure.platformErrorDetails.error ?? failure.code);
    }
  }

  @override
  Future<Session?> refresh(Session session) async {
    final response = await _post('/token', {
      'grant_type': 'refresh_token',
      'client_id': clientId,
      'refresh_token': session.refreshToken,
    });
    return switch (response.statusCode) {
      200 => Session.fromJson(jsonOf(response) as Map<String, dynamic>),
      // invalid_grant: the token expired, or its session was ended.
      400 || 401 => null,
      final status => throw ApiException(status, ''),
    };
  }

  @override
  Future<void> signOut(Session session) =>
      _post('/logout', {'client_id': clientId, 'refresh_token': session.refreshToken});

  Future<http.Response> _post(String path, Map<String, String> form) =>
      answered(_http.post(Uri.parse('$_endpoints$path'), body: form));
}
