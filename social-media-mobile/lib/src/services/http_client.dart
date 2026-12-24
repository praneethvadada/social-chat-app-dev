import 'dart:async';

import 'package:http/http.dart' as http;

/// One HTTP client for the whole app. Reusing it keeps the connection to the API server open
/// between requests, instead of a new TCP + TLS handshake for every call (the top-level
/// http.get/post helpers create and close a fresh client each time). Responses are gzip-decoded
/// automatically on phones.
///
/// Every request also gets a time limit here, so a screen on a bad network shows an error
/// (TimeoutException) instead of loading forever.
final http.Client httpClient = TimeoutHttpClient(http.Client());

class TimeoutHttpClient extends http.BaseClient {
  TimeoutHttpClient(
    this._inner, {
    this.timeout = const Duration(seconds: 30),
    this.uploadTimeout = const Duration(minutes: 10),
  });

  final http.Client _inner;

  /// Longest wait for the server to start answering, and between two chunks of the answer.
  final Duration timeout;

  /// File uploads: the wait includes sending the whole file.
  final Duration uploadTimeout;

  @override
  Future<http.StreamedResponse> send(http.BaseRequest request) async {
    final limit = request is http.MultipartRequest ? uploadTimeout : timeout;
    final res = await _inner.send(request).timeout(limit);
    return http.StreamedResponse(
      http.ByteStream(res.stream.timeout(timeout)),
      res.statusCode,
      contentLength: res.contentLength,
      request: res.request,
      headers: res.headers,
      isRedirect: res.isRedirect,
      persistentConnection: res.persistentConnection,
      reasonPhrase: res.reasonPhrase,
    );
  }

  @override
  void close() => _inner.close();
}
