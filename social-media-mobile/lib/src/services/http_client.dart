import 'package:http/http.dart' as http;

/// One HTTP client for the whole app. Reusing it keeps the connection to the API server open
/// between requests, instead of a new TCP + TLS handshake for every call (the top-level
/// http.get/post helpers create and close a fresh client each time). Responses are gzip-decoded
/// automatically on phones.
final http.Client httpClient = http.Client();
