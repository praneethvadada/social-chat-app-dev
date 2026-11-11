import 'package:flutter_test/flutter_test.dart';
import 'package:social_chat_app/src/utils/moderation_notice.dart';

void main() {
  test('suspension notice is appealable and exposes its reference', () {
    final n = ModerationNotice.parse(
        'Your account is suspended: Your account is suspended until 3 Dec for violating our community guidelines. If you think this is a mistake, you can appeal. Reference: #41.');
    expect(n.title, 'Your account is suspended');
    expect(n.reference, 41);
    expect(n.canAppeal, isTrue);
    expect(n.needsReply, isFalse);
  });

  test('information request opens the reply flow, not a new appeal', () {
    final n = ModerationNotice.parse('We need more information about your appeal: To review your appeal we need more from you: send a photo. Reference: #7.');
    expect(n.needsReply, isTrue);
    expect(n.canAppeal, isFalse);
    expect(n.reference, 7);
  });

  test('appeal result and restore notices are informational only', () {
    for (final c in [
      'Your appeal was approved: We reversed the decision. Reference: #9.',
      'Your post was restored: Your post is visible again. Sorry for the trouble. Reference: #3.',
    ]) {
      final n = ModerationNotice.parse(c);
      expect(n.canAppeal, isFalse);
      expect(n.needsReply, isFalse);
    }
  });

  test('text without a reference or title does not crash', () {
    final n = ModerationNotice.parse('Something happened');
    expect(n.reference, isNull);
    expect(n.canAppeal, isFalse);
    expect(n.title, 'Account notice');
  });
}
