/// The file part of a media link, lowercased, without `?query` or `#fragment`.
/// Media links now carry a signature after the file name (`photo.jpg?e=..&s=..`),
/// so checks like `url.endsWith('.jpg')` must look at this instead of the whole link.
String mediaPath(String url) {
  var u = url;
  final q = u.indexOf('?');
  if (q >= 0) u = u.substring(0, q);
  final h = u.indexOf('#');
  if (h >= 0) u = u.substring(0, h);
  return u.toLowerCase();
}

bool isImageMedia(String url) {
  final p = mediaPath(url);
  return p.endsWith('.png') || p.endsWith('.jpg') || p.endsWith('.jpeg') || p.endsWith('.gif') ||
      p.endsWith('.webp') || p.endsWith('.heic') || p.endsWith('.heif') || p.endsWith('.bmp') ||
      p.contains('/images/');
}

bool isVideoMedia(String url) {
  final p = mediaPath(url);
  return p.endsWith('.mp4') || p.endsWith('.mov') || p.endsWith('.m4v') || p.endsWith('.webm') ||
      p.endsWith('.3gp') || p.endsWith('.3gpp') || p.endsWith('.mkv') || p.contains('/videos/');
}

bool isAudioMedia(String url) {
  final p = mediaPath(url);
  return p.endsWith('.m4a') || p.endsWith('.aac') || p.endsWith('.mp3') || p.endsWith('.wav') ||
      p.endsWith('.ogg') || p.endsWith('.opus') || p.endsWith('.amr');
}
