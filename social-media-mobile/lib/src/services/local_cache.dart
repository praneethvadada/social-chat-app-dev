import 'dart:convert';

import '../utils/json_async.dart';
import 'package:flutter/foundation.dart' show kIsWeb;
import 'package:shared_preferences/shared_preferences.dart';

import 'local_cache_store_stub.dart' if (dart.library.io) 'local_cache_store_io.dart' as store;

/// Saves the last server answer for a screen (chat list, groups, a chat's latest messages, the feed)
/// so the screen can show it instantly next time, then refresh from the network.
/// Phones: one small file per key in app storage. Web: localStorage, list screens only.
/// Everything is per signed-in user and wiped on logout.
class LocalCache {
  LocalCache._();

  static final Map<String, String> _memory = {};

  static Future<String?> _userPrefix() async {
    final prefs = await SharedPreferences.getInstance();
    final id = prefs.getInt('userId');
    return id == null ? null : 'u$id';
  }

  /// Message pages are only kept on phones (web localStorage is small).
  static bool _allowed(String key) => !kIsWeb || !(key.startsWith('dm_') || key.startsWith('group_'));

  static Future<void> put(String key, String rawJson) async {
    if (!_allowed(key)) return;
    final u = await _userPrefix();
    if (u == null) return;
    final full = '${u}_$key';
    if (_memory[full] == rawJson) return;
    _memory[full] = rawJson;
    try {
      if (kIsWeb) {
        final prefs = await SharedPreferences.getInstance();
        await prefs.setString('rcache_$full', rawJson);
      } else {
        await store.write(full, rawJson);
      }
    } catch (_) {}
  }

  static Future<String?> getRaw(String key) async {
    if (!_allowed(key)) return null;
    final u = await _userPrefix();
    if (u == null) return null;
    final full = '${u}_$key';
    final hit = _memory[full];
    if (hit != null) return hit;
    try {
      final v = kIsWeb ? (await SharedPreferences.getInstance()).getString('rcache_$full') : await store.read(full);
      if (v != null) _memory[full] = v;
      return v;
    } catch (_) {
      return null;
    }
  }

  /// Decoded JSON, or null if nothing saved / unreadable.
  static Future<dynamic> getJson(String key) async {
    final raw = await getRaw(key);
    if (raw == null) return null;
    try {
      return await decodeJsonAsync(raw);
    } catch (_) {
      return null;
    }
  }

  /// Pulls the item list out of a Spring Page ({content:[...]}) or a bare list.
  static List<dynamic>? listOf(dynamic decoded) {
    if (decoded is List) return decoded;
    if (decoded is Map && decoded['content'] is List) return decoded['content'] as List;
    return null;
  }

  static Future<void> clearAll() async {
    _memory.clear();
    try {
      if (kIsWeb) {
        final prefs = await SharedPreferences.getInstance();
        for (final k in prefs.getKeys().where((k) => k.startsWith('rcache_')).toList()) {
          await prefs.remove(k);
        }
      } else {
        await store.clear();
      }
    } catch (_) {}
  }
}
