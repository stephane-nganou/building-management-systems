import 'package:flutter_secure_storage/flutter_secure_storage.dart';

/// Where a piece of state outlives the app, as one string: the session, in
/// the Keystore or Keychain.
abstract interface class Store {
  Future<String?> read();
  Future<void> write(String value);
  Future<void> clear();
}

/// The Android Keystore or the iOS Keychain, under `key`.
class SecureStore implements Store {
  SecureStore(this.key);

  final String key;
  final _storage = const FlutterSecureStorage();

  @override
  Future<String?> read() => _storage.read(key: key);

  @override
  Future<void> write(String value) => _storage.write(key: key, value: value);

  @override
  Future<void> clear() => _storage.delete(key: key);
}

/// For tests: forgets everything with the process.
class MemoryStore implements Store {
  MemoryStore([this.value]);

  String? value;

  @override
  Future<String?> read() async => value;

  @override
  Future<void> write(String value) async => this.value = value;

  @override
  Future<void> clear() async => value = null;
}
