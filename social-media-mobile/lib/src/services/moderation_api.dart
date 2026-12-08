import 'dart:convert';

import 'package:http/http.dart' as http;

import '../config/api_config.dart';
import 'api_service.dart';
import 'http_client.dart';

/// Reports for chat messages and groups, plus the appeal calls.
///
/// Appeals are authenticated with the account's own credentials on every call
/// (no token), because a suspended or banned user cannot sign in. Nothing here
/// stores the password.
class ModerationApi {
  static const _json = {'Content-Type': 'application/json'};

  static Future<bool> _report(String path, String reason, String? details) async {
    final token = await ApiService.getToken();
    if (token == null) throw Exception('Not authenticated');
    final r = await httpClient.post(
      Uri.parse('${ApiConfig.baseUrl}/social$path'),
      headers: {..._json, 'Authorization': 'Bearer $token'},
      body: json.encode({
        'reason': reason,
        if (details != null && details.trim().isNotEmpty) 'details': details.trim(),
      }),
    );
    if (r.statusCode != 200) throw Exception('Report failed (${r.statusCode})');
    final data = json.decode(r.body);
    return data is Map && data['alreadyReported'] == true;
  }

  static Future<bool> reportMessage(int messageId, String reason, String? details) =>
      _report('/messages/$messageId/report', reason, details);

  static Future<bool> reportGroup(int conversationId, String reason, String? details) =>
      _report('/conversations/$conversationId/report', reason, details);

  static Future<dynamic> _appeal(String path, Map<String, dynamic> body) async {
    final r = await httpClient.post(Uri.parse('${ApiConfig.baseUrl}/auth/appeals$path'), headers: _json, body: json.encode(body));
    dynamic data;
    try {
      data = r.body.isEmpty ? null : json.decode(r.body);
    } catch (_) {}
    if (r.statusCode >= 200 && r.statusCode < 300) return data;
    throw AppealException(_messageFor(r.statusCode, data));
  }

  static String _messageFor(int status, dynamic data) {
    if (status == 401) return 'Those details are not correct. Check your email or username and password.';
    if (status == 429) return 'Too many attempts. Please try again in a few minutes.';
    if (status == 503) return 'Appeals are temporarily unavailable. Please try again later.';
    if (data is Map) {
      final m = data['error'] ?? data['message'];
      if (m is String && m.isNotEmpty) return m;
    }
    return 'Something went wrong. Please try again.';
  }

  static Future<void> submit({
    required String identifier,
    required String password,
    required int actionId,
    required String reason,
    String? description,
  }) =>
      _appeal('', {
        'identifier': identifier,
        'password': password,
        'actionId': actionId,
        'reason': reason,
        if (description != null && description.trim().isNotEmpty) 'description': description.trim(),
      });

  static Future<List<Map<String, dynamic>>> list({required String identifier, required String password}) async {
    final data = await _appeal('/list', {'identifier': identifier, 'password': password});
    return data is List ? data.whereType<Map>().map((e) => Map<String, dynamic>.from(e)).toList() : <Map<String, dynamic>>[];
  }

  static Future<void> respond({required String identifier, required String password, required int appealId, required String text}) =>
      _appeal('/$appealId/respond', {'identifier': identifier, 'password': password, 'text': text});
}

class AppealException implements Exception {
  final String message;
  AppealException(this.message);
  @override
  String toString() => message;
}
