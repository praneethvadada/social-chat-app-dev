import 'dart:io';

import 'package:flutter/foundation.dart' show kIsWeb;
import 'package:http/http.dart' as http;
import 'package:path_provider/path_provider.dart';
import 'package:share_plus/share_plus.dart';

import '../models/post.dart';
import 'media_type.dart';
import 'net_image.dart';

/// Shares a post to other apps (WhatsApp, Telegram, …) through the phone's share sheet.
/// A photo post is shared as the photo itself with the caption, not as a link:
/// our photo links expire after a few weeks and show up as long raw URLs.
Future<void> sharePost(Post post) async {
  final caption = post.content.trim();
  final first = post.imageUrls.isNotEmpty ? post.imageUrls.first : null;

  if (first != null && !kIsWeb && !isVideoMedia(first)) {
    try {
      final res = await http
          .get(Uri.parse(sizedImageUrl(first, kImageLarge)))
          .timeout(const Duration(seconds: 20));
      if (res.statusCode == 200 && res.bodyBytes.isNotEmpty) {
        final type = res.headers['content-type'] ?? 'image/jpeg';
        final ext = type.contains('png')
            ? 'png'
            : type.contains('webp')
                ? 'webp'
                : type.contains('gif')
                    ? 'gif'
                    : 'jpg';
        final dir = await getTemporaryDirectory();
        final file = File('${dir.path}/rchat_post_${post.id}.$ext');
        await file.writeAsBytes(res.bodyBytes, flush: true);
        await SharePlus.instance.share(ShareParams(
          files: [XFile(file.path, mimeType: type)],
          text: caption.isEmpty ? null : caption,
        ));
        return;
      }
    } catch (_) {
      // Fall through to sharing the caption alone.
    }
  }

  await SharePlus.instance.share(ShareParams(
    text: caption.isEmpty ? 'Post by ${post.authorName}' : caption,
  ));
}
