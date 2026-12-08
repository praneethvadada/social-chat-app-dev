import 'dart:io';

import 'package:path_provider/path_provider.dart';

Directory? _dir;

Future<Directory> _cacheDir() async {
  if (_dir != null) return _dir!;
  final base = await getApplicationSupportDirectory();
  final d = Directory('${base.path}/rcache');
  if (!await d.exists()) await d.create(recursive: true);
  return _dir = d;
}

String _safe(String key) => key.replaceAll(RegExp(r'[^A-Za-z0-9_\-]'), '_');

Future<void> write(String key, String value) async {
  final d = await _cacheDir();
  final tmp = File('${d.path}/${_safe(key)}.tmp');
  await tmp.writeAsString(value, flush: true);
  await tmp.rename('${d.path}/${_safe(key)}.json'); // atomic replace, never a half-written file
}

Future<String?> read(String key) async {
  final d = await _cacheDir();
  final f = File('${d.path}/${_safe(key)}.json');
  return await f.exists() ? f.readAsString() : null;
}

Future<void> clear() async {
  final d = await _cacheDir();
  if (await d.exists()) await d.delete(recursive: true);
  _dir = null;
}
