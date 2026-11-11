/// Helpers for the "MODERATION" notifications the backend sends ("Title: body",
/// ending in "Reference: #123."). The server does not send the event name, so the
/// few facts the app needs are read from the fixed wording in UserNotice.java.
class ModerationNotice {
  final String title;
  final String body;
  final int? reference;
  const ModerationNotice(this.title, this.body, this.reference);

  static ModerationNotice parse(String content) {
    final i = content.indexOf(': ');
    final title = i > 0 ? content.substring(0, i) : 'Account notice';
    final body = i > 0 ? content.substring(i + 2) : content;
    final m = RegExp(r'Reference: #(\d+)\.?\s*$').firstMatch(body);
    return ModerationNotice(title, body, m == null ? null : int.tryParse(m.group(1)!));
  }

  /// A decision the user may appeal (the reference is then a moderation action id).
  bool get canAppeal => reference != null && body.contains('you can appeal');

  /// An appeal we asked the user for more information about (the reference is an appeal id).
  bool get needsReply => reference != null && title.startsWith('We need more information');
}
