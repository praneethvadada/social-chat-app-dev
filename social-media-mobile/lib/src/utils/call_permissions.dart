import 'package:flutter/material.dart';
import 'package:permission_handler/permission_handler.dart';

import '../navigation/root_navigator_key.dart';

/// Reasons sent to the other person when a call can't go ahead
/// (carried as `reason` in CALL_REJECT / CALL_END).
const String kCallReasonNoPermission = 'no_permission';
const String kCallReasonFailed = 'call_failed';

/// Local only: Accept tapped on a call this phone had already turned down as busy.
const String kCallReasonStaleAccept = 'stale_accept';

/// Asks for the microphone (and camera for video) before a call starts.
/// Returns true when everything needed is allowed. When something is
/// refused it explains which one and offers to open the app's settings,
/// and returns false — the call must not start.
Future<bool> ensureCallPermissions({required bool isVideo}) async {
  final needed = isVideo ? [Permission.microphone, Permission.camera] : [Permission.microphone];
  final missing = <Permission>[];
  for (final p in needed) {
    var status = await p.status;
    if (!status.isGranted) status = await p.request();
    if (!status.isGranted) missing.add(p);
  }
  if (missing.isEmpty) return true;

  final what = missing.length == 2
      ? 'microphone and camera'
      : (missing.first == Permission.camera ? 'camera' : 'microphone');
  final ctx = rootNavigatorKey.currentContext;
  if (ctx != null && ctx.mounted) {
    await showDialog<void>(
      context: ctx,
      builder: (c) => AlertDialog(
        title: const Text('Permission needed'),
        content: Text(
          'RChat needs access to your $what for ${isVideo ? 'video' : 'voice'} calls. '
          'Allow it in Settings, then try again.',
        ),
        actions: [
          TextButton(onPressed: () => Navigator.of(c).pop(), child: const Text('Cancel')),
          TextButton(
            onPressed: () {
              Navigator.of(c).pop();
              openAppSettings();
            },
            child: const Text('Open Settings'),
          ),
        ],
      ),
    );
  }
  return false;
}

/// Tells this user why the other side couldn't take or continue the call.
/// Shown a moment later so the call screen has closed first.
void showCallNotice(String? reason) {
  final String message;
  if (reason == kCallReasonNoPermission) {
    message = "The call couldn't connect: the other person hasn't allowed "
        'microphone/camera access for RChat.';
  } else if (reason == kCallReasonFailed) {
    message = "The call couldn't be connected. Please try again in a moment.";
  } else if (reason == kCallReasonStaleAccept) {
    message = "That call couldn't be answered because another call was still "
        'open on this phone. Ask them to call again.';
  } else {
    return;
  }
  Future.delayed(const Duration(milliseconds: 600), () {
    final ctx = rootNavigatorKey.currentContext;
    if (ctx == null || !ctx.mounted) return;
    showDialog<void>(
      context: ctx,
      builder: (c) => AlertDialog(
        title: const Text('Call not connected'),
        content: Text(message),
        actions: [
          TextButton(onPressed: () => Navigator.of(c).pop(), child: const Text('OK')),
        ],
      ),
    );
  });
}
