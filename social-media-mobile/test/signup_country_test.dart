import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:social_chat_app/src/components/phone_number_field.dart';

void main() {
  testWidgets('phone field is fixed to India (+91) and builds the full E.164 number', (tester) async {
    final ctrl = TextEditingController();
    await tester.pumpWidget(MaterialApp(home: Scaffold(body: PhoneNumberField(controller: ctrl))));
    expect(find.textContaining('+91'), findsOneWidget);
    await tester.enterText(find.byType(TextField), '9876543210');
    await tester.pump();
    expect(ctrl.text, '+919876543210');
  });

  testWidgets('India number must be exactly 10 digits', (tester) async {
    final ctrl = TextEditingController();
    await tester.pumpWidget(MaterialApp(home: Scaffold(body: PhoneNumberField(controller: ctrl))));
    await tester.enterText(find.byType(TextField), '98765');
    await tester.pump();
    expect(find.textContaining('10-digit'), findsOneWidget);
  });
}
