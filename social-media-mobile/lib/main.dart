import 'dart:async';
import 'package:flutter/material.dart';
import 'package:flutter/foundation.dart' show kIsWeb, kReleaseMode;
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:provider/provider.dart' as provider;
import 'src/app.dart';
import 'src/services/chat_websocket_service.dart';
import 'src/services/api_service.dart';
import 'src/services/call_signaling_service.dart';
import 'src/services/call_overlay_manager.dart';
import 'src/services/group_call_signaling_service.dart';
import 'src/services/group_call_overlay_manager.dart';
import 'src/services/call_notification_platform.dart';
import 'src/services/lock_screen_call_guard.dart';
import 'src/services/notification_service.dart';
import 'src/services/connectivity_service.dart';
import 'src/services/message_queue_service.dart';
import 'src/services/firebase_messaging_service.dart';
import 'src/services/crash_reporting.dart';
import 'src/state/chat_store.dart';
import 'src/state/call_state_manager.dart';
import 'src/state/missed_calls_store.dart';
import 'src/database/database_helper.dart';
import 'src/services/sqlite_persistence_helper.dart';
import 'src/services/sqlite_loader_service.dart';
import 'src/services/mobile_storage_gate.dart';

/// App lifecycle observer to handle presence updates (PHASE 3 - NEW)
class _AppLifecycleObserver extends WidgetsBindingObserver {
  final ChatWebSocketService _wsService = ChatWebSocketService();

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    switch (state) {
      case AppLifecycleState.resumed:
        print('[AppLifecycle] APP RESUMED - Sending ONLINE status');
        _wsService.sendPresenceUpdate(true);
        
        // 🔴 BUG FIX #3: Check if there's a pending incoming call when app resumes
        print('[AppLifecycle] 📞 Checking for pending incoming calls...');
        if (CallStateManager().currentState == CallState.incomingRinging) {
          print('[AppLifecycle] 📞 PENDING INCOMING CALL FOUND - showing IncomingCallScreen');
          // The CallOverlayManager should already be displaying it, but ensure it's visible
        }
        break;
      case AppLifecycleState.paused:
      case AppLifecycleState.detached:
        print('[AppLifecycle] APP PAUSED/DETACHED - Sending OFFLINE status');
        _wsService.sendPresenceUpdate(false);
        break;
      case AppLifecycleState.hidden:
        // NOTE: Don't send offline on 'hidden' - it fires too frequently during normal navigation
        // Only paused/detached indicate the app is actually in background
        print('[AppLifecycle] APP HIDDEN - Ignoring (only paused/detached trigger offline)');
        break;
      case AppLifecycleState.inactive:
        // NOTE: Don't send offline on 'inactive' - it fires during dialogs, permission prompts, etc.
        print('[AppLifecycle] APP INACTIVE - Ignoring (transitional state)');
        break;
    }
  }
}

/// Background initialization service - runs after UI is shown
Future<void> _initializeAppInBackground(ChatStore chatStore) async {
  print('\n\n===== [BACKGROUND_INIT] ===== Starting background initialization =====');

  // ✅ Initialize connectivity monitoring
  try {
    final connectivityService = ConnectivityService();
    await connectivityService.initialize();
    print('[BACKGROUND_INIT] ✅ ConnectivityService initialized');
  } catch (e) {
    print('[BACKGROUND_INIT] ⚠️ ConnectivityService error: $e');
  }

  // Attempt to initialize WebSocket if there is an existing session
  try {
    print('[BACKGROUND_INIT] 🔄 Checking for existing session...');
    final token = await ApiService.getToken();
    final userId = await ApiService.getUserId();
    
    if (token != null && userId != null && userId > 0) {
      print('[BACKGROUND_INIT] 🔐 Validating stored session...');
      final isValidSession = await ApiService.validateStoredSession();
      
      if (!isValidSession) {
        print('[BACKGROUND_INIT] ❌ Session validation FAILED');
      } else {
        try {
          print('[BACKGROUND_INIT] 🟡 Connecting WebSocket for user=$userId...');
          final wsService = ChatWebSocketService();
          await wsService.connect(token, userId);
          print('[BACKGROUND_INIT] ✅ WebSocket CONNECTED');
          
          chatStore.setUserOnline(userId, true);
          chatStore.setCurrentUserId(userId);

          // Local chat storage is Android/iOS only (spec: mobile local
          // chat storage), not web — sqflite has no web implementation and
          // previously this just threw MissingPluginException, silently
          // caught by the try/catch below with no distinction from a real
          // error. Explicit skip instead, so it's obvious in logs that web
          // intentionally has no offline cache rather than a broken one.
          if (kIsWeb) {
            print('[BACKGROUND_INIT] ℹ️ Skipping local SQLite chat storage on web (mobile-only by design)');
          } else {
            // Phase 3: this is a resumed session (app cold-start with an
            // existing token), not an interactive login, so the check must
            // stay silent — no conflict dialog here (spec §18: don't
            // intrusively prompt on every launch). If another device has
            // since taken over ownership, silentCheck() already clears any
            // stale local data; we just skip re-initializing/loading it.
            final isStorageOwner = await MobileStorageGate.silentCheck();
            if (isStorageOwner == false) {
              print('[BACKGROUND_INIT] ℹ️ Skipping local SQLite chat storage — another device owns it');
            } else {
              try {
                print('[BACKGROUND_INIT] 🗄️  Initializing SQLite...');
                final dbHelper = DatabaseHelper();
                await dbHelper.database;

                final persistenceHelper = SQLitePersistenceHelper();
                persistenceHelper.attachToChatService(
                  wsService.messageStream,
                  wsService.readReceiptStream,
                );

                print('[BACKGROUND_INIT] 📂 Loading chat data from SQLite...');
                final loaderService = SQLiteLoaderService();
                await loaderService.loadChatDataFromSQLite(chatStore, userId);
                print('[BACKGROUND_INIT] ✅ Chat data loaded (${chatStore.allConversations.length} conversations)');
              } catch (e) {
                print('[BACKGROUND_INIT] ⚠️ SQLite error: $e');
              }
            }
          }

          // Offline message queue: on mobile this also reloads any
          // still-pending messages from SQLite; on web it simply runs
          // in-memory for the current session (no persistent offline queue
          // across reloads, consistent with local storage being mobile-only).
          try {
            print('[BACKGROUND_INIT] 📋 Initializing message queue...');
            final messageQueueService = MessageQueueService();
            final connectivityService = ConnectivityService();
            await messageQueueService.initialize(wsService, connectivityService);
            print('[BACKGROUND_INIT] ✅ Message queue initialized');
          } catch (e) {
            print('[BACKGROUND_INIT] ⚠️ Message queue error: $e');
          }
          
          try {
            NotificationService().initialize();
            print('[BACKGROUND_INIT] ✅ NotificationService initialized');
            // Already signed in: this is the first moment we know the user is logged in, so ask now (not at launch).
            FirebaseMessagingService.requestPermissionsAfterLogin();
          } catch (e) {
            print('[BACKGROUND_INIT] ⚠️ NotificationService error: $e');
          }
        } catch (e) {
          print('[BACKGROUND_INIT] ❌ WebSocket connection failed: $e');
        }
      }
    } else {
      print('[BACKGROUND_INIT] ⚠️ No existing session');
    }
  } catch (e) {
    print('[BACKGROUND_INIT] ❌ Error: $e');
  }

  print('[BACKGROUND_INIT] ===== Background initialization complete =====\n');
}

Future<void> main() async {
  // Release builds swallow every print(): the app's debug logging includes
  // auth tokens, message bodies and other personal data, and print() still
  // reaches logcat in release. Debug/profile builds keep full logging.
  if (kReleaseMode) {
    await runZoned(
      _main,
      zoneSpecification: ZoneSpecification(print: (_, __, ___, ____) {}),
    );
  } else {
    await _main();
  }
}

Future<void> _main() async {
  // ⚡ MINIMAL INITIALIZATION - Show UI immediately!
  WidgetsFlutterBinding.ensureInitialized();
  print('\n\n===== [MAIN] ===== APP STARTING (Fast Mode) =====');

  // Initialize FCM early so foreground/background handlers are always ready.
  try {
    await FirebaseMessagingService.initializeFirebase();
    print('[MAIN] ✅ Firebase Messaging initialized at startup');
  } catch (e) {
    print('[MAIN] ⚠️ Firebase init error at startup: $e');
  }

  try {
    await CrashReporting.start();
  } catch (e) {
    print('[MAIN] ⚠️ Crash reporting not started: $e');
  }

  // Only initialize critical services that must run before UI
  try {
    WidgetsBinding.instance.addObserver(_AppLifecycleObserver());
    print('[MAIN] ✅ Lifecycle observer registered');
  } catch (e) {
    print('[MAIN] ⚠️ Lifecycle observer error: $e');
  }

  try {
    CallOverlayManager();
    print('[MAIN] ✅ CallOverlayManager initialized');
  } catch (e) {
    print('[MAIN] ⚠️ CallOverlayManager error: $e');
  }

  try {
    GroupCallOverlayManager();
    print('[MAIN] ✅ GroupCallOverlayManager initialized');
  } catch (e) {
    print('[MAIN] ⚠️ GroupCallOverlayManager error: $e');
  }

  // Create global ChatStore instance
  final chatStore = ChatStore();
  print('[MAIN] ✅ ChatStore created');

  try {
    ChatWebSocketService().setChatStore(chatStore);
    print('[MAIN] ✅ ChatStore injected');
  } catch (e) {
    print('[MAIN] ❌ ChatStore injection failed: $e');
  }

  try {
    // ignore: unused_local_variable
    final cs = CallSignalingService();
    print('[MAIN] ✅ CallSignalingService initialized');
  } catch (e) {
    print('[MAIN] ❌ CallSignalingService failed: $e');
  }

  try {
    // ignore: unused_local_variable
    final gcs = GroupCallSignalingService();
    print('[MAIN] ✅ GroupCallSignalingService initialized');
  } catch (e) {
    print('[MAIN] ❌ GroupCallSignalingService failed: $e');
  }

  try {
    MissedCallsStore().init();
    print('[MAIN] ✅ MissedCallsStore initialized');
  } catch (e) {
    print('[MAIN] ⚠️ MissedCallsStore error: $e');
  }

  try {
    CallNotificationPlatform.initializeMethodHandlers();
    LockScreenCallGuard.start(); // only call screens may show over the lock screen
    CallNotificationPlatform.signalFlutterReady();
    print('[MAIN] ✅ Native method handlers initialized');
  } catch (e) {
    print('[MAIN] ⚠️ Native handlers error: $e');
  }

  try {
    final cm = CallStateManager();
    if (cm.currentState != CallState.idle) {
      print('[MAIN] ⚠️ Resetting orphaned call state...');
      cm.reset();
    }
  } catch (e) {
    print('[MAIN] ⚠️ CallStateManager error: $e');
  }

  print('[MAIN] ===== UI READY - Showing splash screen =====\n');

  // ⚡ START THE APP IMMEDIATELY - Show UI now!
  runApp(
    provider.MultiProvider(
      providers: [
        provider.ChangeNotifierProvider.value(value: chatStore),
        provider.ChangeNotifierProvider.value(value: CallStateManager()),
        provider.ChangeNotifierProvider.value(value: NotificationService()),
      ],
      child: const ProviderScope(child: MyApp()),
    ),
  );

  // 🔥 Do heavy initialization in background AFTER UI is shown
  _initializeAppInBackground(chatStore).catchError((e) {
    print('[MAIN] ❌ Background initialization error: $e');
  });
}
