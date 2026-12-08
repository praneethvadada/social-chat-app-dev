import 'dart:ui' show ImageFilter;

import 'package:cached_network_image/cached_network_image.dart';
import 'package:flutter/foundation.dart' show kIsWeb;
import 'package:flutter/widgets.dart';

/// Photo sizes the server can make (pixels wide). Small = avatars and the blurred
/// preview, medium = grids and chat bubbles, large = feed and post pages.
const int kImageSmall = 160;
const int kImageMedium = 640;
const int kImageLarge = 1080;

/// True for the server's own media links (`.../media/<key>?e=..&s=..`), which can be resized.
bool isMediaLink(String url) => url.contains('/media/') && url.contains('s=') && url.contains('e=');

/// The link for a photo at (at least) [w] pixels wide. Other links are returned as they are.
String sizedImageUrl(String url, int? w) {
  if (w == null || !isMediaLink(url)) return url;
  final size = w <= kImageSmall ? kImageSmall : (w <= kImageMedium ? kImageMedium : kImageLarge);
  return '$url&w=$size';
}

/// The phone cache key: the link without its signature/expiry part, so the same photo
/// is found in the cache even after the server hands out a newer link for it.
String _cacheKey(String url) {
  final u = Uri.tryParse(url);
  if (u == null || !u.hasQuery) return url;
  if (isMediaLink(url)) {
    final w = u.queryParameters['w'];
    return '${u.scheme}://${u.host}${u.path}${w == null ? '' : '?w=$w'}';
  }
  if (u.host.contains('amazonaws.com')) return '${u.scheme}://${u.host}${u.path}';
  return url;
}

/// Network image provider used everywhere in the app.
/// [w] asks the server for a copy about that many pixels wide (much smaller downloads).
/// Phones keep a disk cache, so photos and avatars are not downloaded again on every launch.
/// The web build keeps the browser's own HTTP cache (plain NetworkImage).
ImageProvider netImage(String url, {int? w}) {
  final src = sizedImageUrl(url, w);
  if (kIsWeb) return NetworkImage(src);
  return CachedNetworkImageProvider(src, cacheKey: _cacheKey(src));
}

/// The tiny copy of a photo shown blurred while the full one loads; null when the link can't be resized.
ImageProvider? previewImage(String url) => isMediaLink(url) ? netImage(url, w: kImageSmall) : null;

/// A network photo that shows a blurred tiny copy until the full one has loaded.
class BlurUpImage extends StatelessWidget {
  final String url;
  final int? w;
  final double? width;
  final double? height;
  final BoxFit fit;
  final ImageErrorWidgetBuilder? errorBuilder;

  const BlurUpImage(this.url, {super.key, this.w, this.width, this.height, this.fit = BoxFit.cover, this.errorBuilder});

  @override
  Widget build(BuildContext context) {
    final preview = (w ?? kImageLarge) > kImageSmall ? previewImage(url) : null;
    return Image(
      image: netImage(url, w: w),
      width: width,
      height: height,
      fit: fit,
      gaplessPlayback: true,
      errorBuilder: errorBuilder,
      frameBuilder: (context, child, frame, wasSynchronouslyLoaded) {
        if (wasSynchronouslyLoaded || frame != null || preview == null) return child;
        return ClipRect(
          child: ImageFiltered(
            imageFilter: ImageFilter.blur(sigmaX: 10, sigmaY: 10),
            child: Image(image: preview, width: width, height: height, fit: fit, gaplessPlayback: true,
                errorBuilder: (_, __, ___) => SizedBox(width: width, height: height)),
          ),
        );
      },
    );
  }
}
