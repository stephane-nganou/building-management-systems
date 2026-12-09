import 'package:integration_test/integration_test.dart';

import '../test/app_test.dart' as app;

/// The app's widget tests on a phone or an emulator, drawn on its screen:
/// `flutter test integration_test -d <device>`.
void main() {
  IntegrationTestWidgetsFlutterBinding.ensureInitialized();
  app.main();
}
