import 'package:firebase_core/firebase_core.dart';
import 'package:firebase_crashlytics/firebase_crashlytics.dart';
import 'package:flutter/foundation.dart';

/// Sends crashes of the released phone app to Firebase Crashlytics.
///
/// No user id, name, email or message text is attached. Debug builds and the web app (not
/// supported by Crashlytics) keep Flutter's normal error handling.
class CrashReporting {
  CrashReporting._();

  static Future<void> start() async {
    if (kIsWeb || Firebase.apps.isEmpty) return;
    final crashlytics = FirebaseCrashlytics.instance;
    await crashlytics.setCrashlyticsCollectionEnabled(kReleaseMode);
    if (!kReleaseMode) return;

    // Errors inside Flutter (build, layout, gestures). Not fatal: the app keeps running.
    FlutterError.onError = (details) {
      FlutterError.presentError(details);
      crashlytics.recordFlutterError(details);
    };
    // Everything else, such as an async error nobody caught.
    PlatformDispatcher.instance.onError = (error, stack) {
      crashlytics.recordError(error, stack);
      return true;
    };
  }
}
