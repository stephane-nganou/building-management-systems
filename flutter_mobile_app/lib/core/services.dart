import 'package:http/http.dart' as http;

import 'api_client.dart';
import 'auth.dart';
import 'authenticator.dart';
import 'store.dart';

/// What the app is made of, built once in `main` and handed down by
/// constructor: no state library (BM-40, as HMS).
class Services {
  Services(http.Client http, Authenticator authenticator, {required Store sessionStore})
    : client = ApiClient(http, sessionStore, authenticator) {
    auth = Auth(client, authenticator);
  }

  final ApiClient client;
  late final Auth auth;

  /// Picks up the last run's session, without the network.
  Future<void> start() => auth.restore();
}
