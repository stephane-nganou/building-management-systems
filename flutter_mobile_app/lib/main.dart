import 'package:flutter/foundation.dart';
import 'package:flutter/widgets.dart';
import 'package:http/http.dart' as http;

import 'app.dart';
import 'core/authenticator.dart';
import 'core/config.dart';
import 'core/services.dart';
import 'core/store.dart';

Future<void> main() async {
  checkOrigins([apiOrigin, keycloakIssuer], release: kReleaseMode);
  WidgetsFlutterBinding.ensureInitialized();
  final client = http.Client();
  final services = Services(client, KeycloakAuthenticator(client), sessionStore: SecureStore('bms.session'));
  await services.start();
  runApp(BmsApp(services: services));
}
