import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';

import '../state/call_state_manager.dart';
import '../state/group_call_state_manager.dart';

/// Keeps the lock screen private: the app may appear over the lock screen
/// only while a call screen (ringing, connecting, in call) is actually on
/// screen. As soon as the call ends or is minimized, Android is told to stop
/// showing the app over the lock screen — if the phone is locked, the app
/// moves behind it and the call carries on from the status-bar notification.
class LockScreenCallGuard {
  static const _channel = MethodChannel('com.example.social_chat_app/call');
  static bool _started = false;
  static bool _on = false;

  static void start() {
    if (_started || kIsWeb || defaultTargetPlatform != TargetPlatform.android) return;
    _started = true;
    CallStateManager().addListener(_sync);
    GroupCallStateManager().addListener(_sync);
  }

  static bool get _callScreenVisible {
    final cm = CallStateManager();
    final s = cm.currentState;
    final oneToOne = !cm.isMinimized &&
        (s == CallState.incomingRinging ||
            s == CallState.outgoingCalling ||
            s == CallState.connecting ||
            s == CallState.inCall ||
            s == CallState.reconnecting ||
            s == CallState.failed);
    final g = GroupCallStateManager();
    final group = !g.isMinimized && g.currentState != GroupCallState.idle;
    return oneToOne || group;
  }

  static void _sync() {
    final want = _callScreenVisible;
    if (want == _on) return;
    _on = want;
    _channel
        .invokeMethod('setLockScreenCallMode', {'enabled': want})
        .catchError((_) => null);
  }
}
