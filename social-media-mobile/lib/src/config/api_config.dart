class ApiConfig {
  // Production (Hostinger VPS) — picked up automatically whenever the app
  // is built in release mode (`flutter build web` defaults to --release,
  // so this needs no extra flags and no manual edit before shipping).
  // api-gateway (REST) and social-chats-service (WebSocket, proxied via
  // SockJS) both sit behind nginx on this same subdomain over HTTPS.
  static const String _prodApiHost = 'www.api.rchat.revolutionworldinc.com';
  static const String _prodBaseUrl = 'https://$_prodApiHost/api';
  // SockJS (see chat_websocket_service.dart's StompConfig.SockJS) takes an
  // http(s):// base URL, not ws(s):// — it negotiates the actual transport
  // itself, same convention the dev URL below already uses.
  static const String _prodWsUrl = 'https://$_prodApiHost/ws';
  static const String _prodServerUrl = 'https://$_prodApiHost';

  // The app ALWAYS talks to the production server (debug, emulator, simulator, web and release builds alike).
  // There is deliberately no localhost / 10.0.2.2 / LAN-IP option any more.
  static const String baseUrl = _prodBaseUrl;
  static const String wsUrl = _prodWsUrl;
  static const String serverUrl = _prodServerUrl;

  // Backend endpoints for call integration
  static const String agoraTokenEndpoint = '$baseUrl/calls/token';
  static const String callLogEndpoint = '$baseUrl/calls';

  // Public web domain used to build shareable profile links (/u/<username>).
  static const String webDomain = 'https://www.rchat.revolutionworldinc.com';

  // Public policy pages (sources in public-pages/ at the repo root).
  static const String termsUrl = '$webDomain/terms';
  static const String privacyUrl = '$webDomain/privacy';
  static const String childSafetyUrl = '$webDomain/child-safety';

  /// "Last updated" date of the terms the user accepts at signup. Change it together with the page.
  static const String termsVersion = '2026-12-24';
}
