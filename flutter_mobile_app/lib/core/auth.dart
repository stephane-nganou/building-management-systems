import 'package:flutter/foundation.dart';

import 'api_client.dart';
import 'authenticator.dart';

/// Whether someone is signed in on this phone. The app root listens and shows
/// the sign-in or the buildings; a session that ends on its own (Keycloak
/// refused the refresh) signs out here too.
class Auth extends ChangeNotifier {
  Auth(this.client, this._authenticator) {
    client.onSessionEnded = notifyListeners;
  }

  final ApiClient client;
  final Authenticator _authenticator;

  bool get signedIn => client.session != null;

  Future<void> restore() async {
    await client.restore();
    notifyListeners();
  }

  /// Keycloak's page in the browser. Closing it is no failure: nothing
  /// changes. Throws [SignInFailed] when the sign-in went wrong.
  Future<void> signIn() async {
    final session = await _authenticator.signIn();
    if (session == null) {
      return;
    }
    await client.start(session);
    notifyListeners();
  }

  Future<void> signOut() async {
    await client.signOut();
    notifyListeners();
  }
}
