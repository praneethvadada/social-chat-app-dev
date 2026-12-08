// Web build: LocalCache uses SharedPreferences directly; these are never called.
Future<void> write(String key, String value) async {}
Future<String?> read(String key) async => null;
Future<void> clear() async {}
