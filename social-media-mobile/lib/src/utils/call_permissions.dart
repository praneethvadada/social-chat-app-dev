import 'dart:async';

import 'package:flutter/material.dart';
import 'package:permission_handler/permission_handler.dart';

import '../navigation/root_navigator_key.dart';

/// Reasons sent to the other person when a call can't go ahead
/// (carried as `reason` in CALL_REJECT / CALL_END).
const String kCallReasonNoPermission = 'no_permission';
const String kCallReasonFailed = 'call_failed';

/// Local only: Accept tapped on a call this phone had already turned down as busy.
const String kCallReasonStaleAccept = 'stale_accept';

/// Makes sure the microphone (and camera for video) is allowed before a call
/// starts or is answered — the WhatsApp way:
///   1. Already allowed → returns true straight away, nothing is shown.
///   2. Not yet allowed → RChat's own screen first ("allow RChat access to
///      your microphone"), then Android's permission pop-up on Continue.
///   3. Blocked earlier ("Don't allow") → the screen offers Open Settings,
///      and the call carries on by itself if it's turned on there.
/// Returns false when the call must not go ahead.
Future<bool> ensureCallPermissions({required bool isVideo, bool answering = false}) async {
  final needed = isVideo ? [Permission.microphone, Permission.camera] : [Permission.microphone];
  final missing = <Permission>[];
  for (final p in needed) {
    if (!(await p.status).isGranted) missing.add(p);
  }
  if (missing.isEmpty) return true;

  final ctx = rootNavigatorKey.currentContext;
  if (ctx == null || !ctx.mounted) {
    // No screen to explain on (very early start-up): ask Android directly.
    final results = await missing.request();
    return results.values.every((s) => s.isGranted);
  }

  var blocked = false;
  for (final p in missing) {
    if (await p.isPermanentlyDenied) blocked = true;
  }

  final go = await _showPermissionExplainer(ctx, missing, answering: answering, blocked: blocked);
  if (go != true) return false;

  if (!blocked) {
    final asked = DateTime.now();
    final results = await missing.request();
    if (results.values.every((s) => s.isGranted)) return true;
    final instant = DateTime.now().difference(asked) < const Duration(milliseconds: 400);
    final nowBlocked = results.values.any((s) => s.isPermanentlyDenied);
    // If Android answered "blocked" instantly, its pop-up never appeared
    // (refused earlier) — offer Settings. If the person tapped "Don't allow"
    // just now, respect it and stop here.
    if (!(nowBlocked && instant)) return false;
    final ctx2 = rootNavigatorKey.currentContext;
    if (ctx2 == null || !ctx2.mounted) return false;
    final again = await _showPermissionExplainer(ctx2, missing, answering: answering, blocked: true);
    if (again != true) return false;
  }
  return _openSettingsAndWait(needed);
}

/// Opens the app's settings page and, when the person comes back, re-checks.
Future<bool> _openSettingsAndWait(List<Permission> needed) async {
  final back = Completer<void>();
  final listener = AppLifecycleListener(onResume: () {
    if (!back.isCompleted) back.complete();
  });
  try {
    if (!await openAppSettings()) return false;
    await back.future.timeout(const Duration(minutes: 3), onTimeout: () {});
  } finally {
    listener.dispose();
  }
  for (final p in needed) {
    if (!(await p.status).isGranted) return false;
  }
  return true;
}

Future<bool?> _showPermissionExplainer(BuildContext ctx, List<Permission> missing,
    {required bool answering, required bool blocked}) {
  final needsMic = missing.contains(Permission.microphone);
  final needsCam = missing.contains(Permission.camera);
  final what = needsMic && needsCam
      ? 'microphone and camera'
      : (needsCam ? 'camera' : 'microphone');
  final action = answering ? 'answer this call' : 'make calls';
  final why = needsMic && needsCam
      ? 'so the other person can hear and see you'
      : (needsCam ? 'so the other person can see you' : 'so the other person can hear you');
  final settingsNames = [if (needsMic) 'Microphone', if (needsCam) 'Camera'].join(' and ');
  final body = blocked
      ? 'To $action, RChat needs your $what. Tap Open Settings › Permissions, '
          'and turn $settingsNames on.'
      : 'To $action, allow RChat access to your $what $why.';

  return showDialog<bool>(
    context: ctx,
    barrierDismissible: true,
    builder: (c) {
      final theme = Theme.of(c);
      final primary = theme.colorScheme.primary;
      Widget icon(IconData d) => Container(
            width: 56,
            height: 56,
            decoration: BoxDecoration(color: primary.withValues(alpha: 0.12), shape: BoxShape.circle),
            child: Icon(d, color: primary, size: 28),
          );
      return Dialog(
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(24)),
        child: Padding(
          padding: const EdgeInsets.fromLTRB(24, 28, 24, 12),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              Row(
                mainAxisAlignment: MainAxisAlignment.center,
                children: [
                  if (needsMic) icon(Icons.mic_rounded),
                  if (needsMic && needsCam) ...[
                    const SizedBox(width: 10),
                    Icon(Icons.add, color: primary.withValues(alpha: 0.6), size: 18),
                    const SizedBox(width: 10),
                  ],
                  if (needsCam) icon(Icons.videocam_rounded),
                ],
              ),
              const SizedBox(height: 20),
              Text(
                body,
                textAlign: TextAlign.center,
                style: TextStyle(fontSize: 15.5, height: 1.4, color: theme.textTheme.bodyLarge?.color),
              ),
              const SizedBox(height: 20),
              Row(
                mainAxisAlignment: MainAxisAlignment.end,
                children: [
                  TextButton(
                    onPressed: () => Navigator.of(c).pop(false),
                    child: const Text('Not now'),
                  ),
                  const SizedBox(width: 4),
                  TextButton(
                    onPressed: () => Navigator.of(c).pop(true),
                    child: Text(blocked ? 'Open Settings' : 'Continue',
                        style: const TextStyle(fontWeight: FontWeight.w700)),
                  ),
                ],
              ),
            ],
          ),
        ),
      );
    },
  );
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
