import 'dart:convert';

import 'package:flutter/foundation.dart';

dynamic _decode(String s) => jsonDecode(s);

/// Decodes JSON off the screen thread when it's big (chat history, chat list,
/// feed), so scrolling and animations don't freeze while a reply is read.
/// Small replies are decoded directly (starting a worker costs a few ms).
/// On web this always runs inline (no background workers there).
Future<dynamic> decodeJsonAsync(String body) {
  if (kIsWeb || body.length < 16 * 1024) return Future.value(jsonDecode(body));
  return compute(_decode, body, debugLabel: 'decodeJson');
}
