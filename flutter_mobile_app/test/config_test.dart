import 'package:bms_mobile/core/config.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  test('a release build refuses an API or Keycloak not on https', () {
    expect(
      () => checkOrigins(['https://bms.test', 'http://bms.test/auth/realms/bms'], release: true),
      throwsStateError,
    );
    expect(() => checkOrigins(['', 'https://bms.test/auth/realms/bms'], release: true), throwsStateError);
  });

  test('a release build on https starts, and a debug build on the development stack', () {
    checkOrigins(['https://bms.test', 'https://bms.test/auth/realms/bms'], release: true);
    checkOrigins(['http://localhost:4200', 'http://localhost:8081/realms/bms'], release: false);
  });

  test('every request is built on the versioned API', () {
    expect(apiBase, '$apiOrigin/api/$apiVersion');
  });
}
