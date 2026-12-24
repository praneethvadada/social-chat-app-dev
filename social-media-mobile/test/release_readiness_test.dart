import 'dart:async';
import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:social_chat_app/src/components/legal_links.dart';
import 'package:social_chat_app/src/screens/signup/signup_screen.dart';
import 'package:social_chat_app/src/services/api_service.dart';
import 'package:social_chat_app/src/services/http_client.dart';
import 'package:social_chat_app/src/utils/age.dart';
import 'package:social_chat_app/src/utils/friendly_error.dart';

String _jwt(Map<String, Object> claims) =>
    'h.${base64Url.encode(utf8.encode(json.encode(claims))).replaceAll('=', '')}.s';

void main() {
  test('minimum age: old enough on the 13th birthday, not the day before', () {
    final dob = DateTime(2013, 6, 15);
    expect(isOldEnough(dob, today: DateTime(2026, 6, 14)), isFalse);
    expect(isOldEnough(dob, today: DateTime(2026, 6, 15, 0, 1)), isTrue);
    expect(isOldEnough(DateTime(2012, 2, 29), today: DateTime(2025, 2, 28)), isFalse);
    expect(isOldEnough(DateTime(2012, 2, 29), today: DateTime(2025, 3, 1)), isTrue);
  });

  test('a server that never answers ends in a TimeoutException', () async {
    final client = TimeoutHttpClient(MockClient((_) => Completer<http.Response>().future),
        timeout: const Duration(milliseconds: 50));
    await expectLater(client.get(Uri.parse('https://example.com')), throwsA(isA<TimeoutException>()));
  });

  test('normal answers pass through unchanged', () async {
    final client = TimeoutHttpClient(MockClient((r) async => http.Response('got ${r.body}', 201, headers: {'x-a': 'b'})));
    final res = await client.post(Uri.parse('https://example.com'), body: 'hi');
    expect([res.statusCode, res.body, res.headers['x-a']], [201, 'got hi', 'b']);
  });

  test('token refresh time uses the lifetime, not the phone clock', () {
    final now = DateTime(2001);
    expect(ApiService.refreshTimeFor(_jwt({'iat': 1000, 'exp': 4600}), now), now.add(const Duration(seconds: 2880)));
    expect(ApiService.refreshTimeFor('not a token', now), isNull);
  });

  test('errorText keeps readable messages and hides technical ones', () {
    expect(errorText(Exception('Username already exists')), 'Username already exists');
    for (final e in [
      Exception('Failed to load statuses (500)'),
      Exception('ClientException with SocketException: errno = 111, uri=http://10.0.0.1/x'),
      const FormatException('Unexpected character <html>'),
      TypeError(),
    ]) {
      final shown = errorText(e);
      expect(shown, isNot(contains('10.0.0.1')));
      expect(shown.toLowerCase(), isNot(contains('exception')));
      expect(shown, isNot(contains('500')));
    }
  });

  testWidgets('signup asks for date of birth and terms, and links both policies', (tester) async {
    tester.view.physicalSize = const Size(1080, 3200);
    tester.view.devicePixelRatio = 2.5;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(const ProviderScope(child: MaterialApp(home: SignupScreen())));
    await tester.pump(const Duration(seconds: 1));
    expect(find.text('Date of birth'), findsOneWidget);
    expect(find.text('Terms of Service'), findsOneWidget);
    expect(find.text('Privacy Policy'), findsOneWidget);
    expect(tester.widget<Checkbox>(find.byType(Checkbox)).value, isFalse);

    final fields = find.byType(TextField);
    for (final (i, v) in ['Test User', 'testuser', 'a@example.com', 'secret1'].indexed) {
      await tester.enterText(fields.at(i), v);
    }
    await tester.tap(find.text('Sign Up'));
    await tester.pump();
    expect(find.text('Please enter your date of birth'), findsOneWidget);
  });

  testWidgets('policy links open the public pages', (tester) async {
    final opened = <String>[];
    tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(
        const MethodChannel('plugins.flutter.io/url_launcher'), (call) async {
      if (call.method == 'launch') opened.add((call.arguments as Map)['url'] as String);
      return true;
    });
    await tester.pumpWidget(const MaterialApp(home: Scaffold(body: LegalNotice(prefix: 'I agree to the'))));
    await tester.tap(find.text('Terms of Service'));
    await tester.tap(find.text('Privacy Policy'));
    await tester.pump();
    expect(opened, [
      'https://www.rchat.revolutionworldinc.com/terms',
      'https://www.rchat.revolutionworldinc.com/privacy',
    ]);
  });
}
