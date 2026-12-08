import 'package:flutter/foundation.dart';

/// Where the API and Keycloak are. The one place this app writes a version
/// down.
///
/// All three are `--dart-define`s; `API_VERSION` is the setting the backend
/// and the Angular build read (BM-35). A debug build's defaults are the
/// development stack, reached through `adb reverse`: the phone's `localhost`
/// is then the host's, so the issuer is the one the backend expects, Keycloak's
/// fixed `KC_HOSTNAME`. A release build has no default and starts only on
/// `https`, as HMS's (HMS-108).
const apiVersion = String.fromEnvironment('API_VERSION', defaultValue: 'v1');

const _definedOrigin = String.fromEnvironment('API_ORIGIN');
const _definedIssuer = String.fromEnvironment('KEYCLOAK_ISSUER');

const apiOrigin = _definedOrigin != ''
    ? _definedOrigin
    : kReleaseMode
    ? ''
    : 'http://localhost:4200';

/// The realm, as every token's `iss` names it.
const keycloakIssuer = _definedIssuer != ''
    ? _definedIssuer
    : kReleaseMode
    ? ''
    : 'http://localhost:8081/realms/bms';

/// The prefix every request to the API is built on.
const apiBase = '$apiOrigin/api/$apiVersion';

/// The realm's public client for the phone, and the redirect it allows
/// (`docker/keycloak/realm-bms.json`).
const clientId = 'bms-mobile';
const redirectUri = 'app.bms.mobile:/oauth2redirect';

/// Refuses a release build whose API or Keycloak is missing or not `https`:
/// a token would travel in clear, or nowhere. Called first in `main`, so such
/// a build fails at start.
void checkOrigins(List<String> origins, {required bool release}) {
  if (!release) {
    return;
  }
  for (final origin in origins) {
    if (!origin.startsWith('https://')) {
      throw StateError(
        'A release build needs --dart-define=API_ORIGIN=https://<host> and '
        'KEYCLOAK_ISSUER=https://<host>/auth/realms/bms, got "$origin".',
      );
    }
  }
}
