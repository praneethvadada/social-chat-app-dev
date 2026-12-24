package com.example.social_chat_app

import android.app.KeyguardManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel

class MainActivity : FlutterActivity() {
    private val CHANNEL = "com.example.social_chat_app/call"
    private val TAG = "[MainActivity]"
    
    // Cache for pending actions if Flutter isn't ready yet
    private var pendingCallAction: Map<String, String>? = null
    private var isFlutterReady = false // Track if Dart side has registered handlers

    // Lock-screen rule: the app may only appear over the lock screen while a
    // call screen is actually showing. Flutter turns this on/off as the call
    // UI appears/disappears (setLockScreenCallMode). If a call notification
    // opened us but no call screen ever shows (caller hung up first), the
    // safety timer below turns it off again.
    private var flutterConfirmedCallUi = false
    private val lockHandler = Handler(Looper.getMainLooper())
    private val releaseIfUnconfirmed = Runnable {
        if (!flutterConfirmedCallUi) {
            DebugLog.print("$TAG 🔐 No call screen appeared — leaving lock screen")
            setCallLockMode(false)
        }
    }

    companion object {
        @JvmStatic
        var methodChannel: MethodChannel? = null

        @JvmStatic
        fun invokeAcceptCall(callerId: String, channelName: String, isVideo: Boolean) {
            DebugLog.print("[MainActivity] 📞 invokeAcceptCall: callerId=$callerId, channel=$channelName, isVideo=$isVideo")
            methodChannel?.invokeMethod("acceptCall", mapOf(
                "callerId" to callerId,
                "channelName" to channelName,
                "isVideo" to isVideo
            )) ?: DebugLog.print("[MainActivity] ⚠️ methodChannel is null, cannot invoke acceptCall")
        }

        @JvmStatic
        fun invokeShowIncomingCall(callerId: String, callerName: String, channelName: String, isVideo: Boolean) {
            methodChannel?.invokeMethod("showIncomingCall", mapOf(
                "callerId" to callerId,
                "callerName" to callerName,
                "channelName" to channelName,
                "isVideo" to isVideo
            ))
        }

        @JvmStatic
        fun invokeDeclineCall(callerId: String, channelName: String) {
            DebugLog.print("[MainActivity] 📵 invokeDeclineCall: callerId=$callerId, channel=$channelName")
            methodChannel?.invokeMethod("declineCall", mapOf(
                "callerId" to callerId,
                "channelName" to channelName
            )) ?: DebugLog.print("[MainActivity] ⚠️ methodChannel is null, cannot invoke declineCall")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        updateLockScreenBehavior(intent)
        
        DebugLog.print("$TAG onCreate called")
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        DebugLog.print("$TAG ✅ onResume called - App is now in foreground")
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        DebugLog.print("$TAG 📞 onNewIntent called - App brought to foreground")
        setIntent(intent)
        updateLockScreenBehavior(intent)
        handleIntent(intent)
    }

    private fun updateLockScreenBehavior(intent: Intent?) {
        val isCallIntent = intent?.getBooleanExtra("callIncoming", false) == true ||
            intent?.getBooleanExtra("acceptCall", false) == true ||
            intent?.getBooleanExtra("declineCall", false) == true

        if (isCallIntent) {
            // Wake the screen and show the ringing/call screen over the lock
            // screen. Flutter confirms once the call screen is up; otherwise
            // we back out after a short wait.
            setCallLockMode(true)
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (!flutterConfirmedCallUi) {
                lockHandler.removeCallbacks(releaseIfUnconfirmed)
                lockHandler.postDelayed(releaseIfUnconfirmed, 20_000)
            }
        } else if (!flutterConfirmedCallUi) {
            setCallLockMode(false)
        }
    }

    /** Show (or stop showing) this activity over the lock screen. When turned
     *  off while the phone is locked, the app moves behind the lock screen so
     *  no other screen (chats, feed...) can be seen without unlocking. */
    private fun setCallLockMode(on: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(on)
            setTurnScreenOn(on)
        }
        val legacy = WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
            WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
            WindowManager.LayoutParams.FLAG_ALLOW_LOCK_WHILE_SCREEN_ON
        if (on) {
            window.addFlags(legacy)
            DebugLog.print("$TAG 🔐 Lock-screen call mode ON")
        } else {
            lockHandler.removeCallbacks(releaseIfUnconfirmed)
            window.clearFlags(legacy or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            val locked = km?.isKeyguardLocked == true
            DebugLog.print("$TAG 🔐 Lock-screen call mode OFF (phone locked=$locked)")
            if (locked) moveTaskToBack(true)
        }
    }

    private fun handleIntent(intent: Intent) {
        if (intent.getBooleanExtra("acceptCall", false)) {
            val callerId = intent.getStringExtra("callerId") ?: "0"
            val channelName = intent.getStringExtra("channelName") ?: ""
            val isVideo = intent.getBooleanExtra("isVideo", false)
            DebugLog.print("$TAG 📞 handleIntent: Found acceptCall extra. callerId=$callerId isVideo=$isVideo")
            
             stopCallNotification()

            if (isFlutterReady && methodChannel != null) {
                // Flutter is ready, invoke directly
                invokeAcceptCall(callerId, channelName, isVideo)
            } else {
                // Flutter not ready, cache it
                DebugLog.print("$TAG ⚠️ Flutter not ready (isFlutterReady=$isFlutterReady), caching acceptCall action")
                pendingCallAction = mapOf(
                    "action" to "acceptCall",
                    "callerId" to callerId,
                    "channelName" to channelName,
                    "isVideo" to isVideo.toString()
                )
            }
            clearCallIntentExtras(intent)
        } else if (intent.getBooleanExtra("declineCall", false)) {
            val callerId = intent.getStringExtra("callerId") ?: "0"
            val channelName = intent.getStringExtra("channelName") ?: ""
            DebugLog.print("$TAG 📵 handleIntent: Found declineCall extra. callerId=$callerId")

            stopCallNotification()

            if (isFlutterReady && methodChannel != null) {
                invokeDeclineCall(callerId, channelName)
                // Minimize app check is handled by Flutter
            } else {
                DebugLog.print("$TAG ⚠️ Flutter not ready (isFlutterReady=$isFlutterReady), caching declineCall action")
                pendingCallAction = mapOf(
                    "action" to "declineCall",
                    "callerId" to callerId,
                    "channelName" to channelName
                )
            }
            clearCallIntentExtras(intent)
        } else if (intent.getBooleanExtra("callIncoming", false)) {
            // Notification body / full-screen tap: open the ringing screen (accept/decline happen there).
            val callerId = intent.getStringExtra("callerId") ?: "0"
            val channelName = intent.getStringExtra("channelName") ?: ""
            val callerName = intent.getStringExtra("callerName") ?: ""
            val isVideo = intent.getBooleanExtra("isVideo", false)
            if (isFlutterReady && methodChannel != null) {
                invokeShowIncomingCall(callerId, callerName, channelName, isVideo)
            } else {
                pendingCallAction = mapOf(
                    "action" to "showIncomingCall",
                    "callerId" to callerId,
                    "callerName" to callerName,
                    "channelName" to channelName,
                    "isVideo" to isVideo.toString()
                )
            }
            clearCallIntentExtras(intent)
        }
    }

    private fun clearCallIntentExtras(intent: Intent) {
        intent.removeExtra("callIncoming")
        intent.removeExtra("acceptCall")
        intent.removeExtra("declineCall")
        intent.removeExtra("callerId")
        intent.removeExtra("channelName")
        intent.removeExtra("isVideo")
        intent.removeExtra("callerName")
    }

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)

        // Setup MethodChannel for call notifications
        methodChannel = MethodChannel(flutterEngine.dartExecutor.binaryMessenger, CHANNEL)
        methodChannel?.setMethodCallHandler { call, result ->
                try {
                // ... (omitted handlers for brevity, they are same as before) ...
                    when (call.method) {
                        "flutterReady" -> {
                            DebugLog.print("$TAG 🚀 flutterReady received from Dart")
                            isFlutterReady = true
                            
                            // Execute cached actions now that Flutter is waiting
                            pendingCallAction?.let { action ->
                                DebugLog.print("$TAG 🔄 Executing pending action via flutterReady: ${action["action"]}")
                                if (action["action"] == "acceptCall") {
                                    val isVideo = action["isVideo"]?.toBoolean() ?: false
                                    invokeAcceptCall(action["callerId"]!!, action["channelName"]!!, isVideo)
                                } else if (action["action"] == "declineCall") {
                                    invokeDeclineCall(action["callerId"]!!, action["channelName"]!!)
                                } else if (action["action"] == "showIncomingCall") {
                                    invokeShowIncomingCall(action["callerId"]!!, action["callerName"] ?: "", action["channelName"]!!, action["isVideo"]?.toBoolean() ?: false)
                                }
                                pendingCallAction = null
                            }
                            result.success(null)
                        }
                        "startCallNotification" -> {
                            val callerId = call.argument<String>("callerId")
                            val callerName = call.argument<String>("callerName")
                            val channelName = call.argument<String>("channelName")
                            val isVideo = call.argument<Boolean>("isVideo")

                            startCallNotification(
                                callerId ?: "0",
                                callerName ?: "Incoming Call",
                                channelName ?: "",
                                isVideo ?: false
                            )
                            result.success(null)
                        }
                        "stopCallNotification" -> {
                             stopCallNotification()
                             result.success(null)
                        }
                        "showBackgroundCallNotification" -> {
                            val callerName = call.argument<String>("callerName")
                            val channelName = call.argument<String>("channelName")
                            showBackgroundCallNotification(callerName ?: "", channelName ?: "")
                            result.success(null)
                        }
                        "hideBackgroundCallNotification" -> {
                            hideBackgroundCallNotification()
                            result.success(null)
                        }
                        "setLockScreenCallMode" -> {
                            val on = call.argument<Boolean>("enabled") ?: false
                            flutterConfirmedCallUi = on
                            setCallLockMode(on)
                            result.success(null)
                        }
                        "minimizeApp" -> {
                            DebugLog.print("$TAG 📉 minimizeApp called from Flutter")
                            moveTaskToBack(true)
                            result.success(null)
                        }
                        else -> result.notImplemented()
                    }
                } catch (e: Exception) {
                    DebugLog.print("$TAG ❌ Error in method call: ${e.message}")
                    result.error("ERROR", e.message, null)
                }
            }
            
        // Check for pending actions
        pendingCallAction?.let { action ->
            DebugLog.print("$TAG 🔄 Executing pending action: ${action["action"]}")
            if (action["action"] == "acceptCall") {
                val isVideo = action["isVideo"]?.toBoolean() ?: false
                invokeAcceptCall(action["callerId"]!!, action["channelName"]!!, isVideo)
            } else if (action["action"] == "declineCall") {
                invokeDeclineCall(action["callerId"]!!, action["channelName"]!!)
            } else if (action["action"] == "showIncomingCall") {
                invokeShowIncomingCall(action["callerId"]!!, action["callerName"] ?: "", action["channelName"]!!, action["isVideo"]?.toBoolean() ?: false)
            }
            pendingCallAction = null
        }
    }

    private fun startCallNotification(
        callerId: String,
        callerName: String,
        channelName: String,
        isVideo: Boolean
    ) {
        DebugLog.print("$TAG 📞 startCallNotification called")

        val intent = Intent(this, CallNotificationService::class.java).apply {
            action = "START_CALL"
            putExtra("callerId", callerId)
            putExtra("callerName", callerName)
            putExtra("channelName", channelName)
            putExtra("isVideo", isVideo)
            putExtra("playRingtone", true) // Enabled to ensure sound plays in background
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                try {
                    startForegroundService(intent)
                    DebugLog.print("$TAG ✅ startForegroundService succeeded")
                } catch (e: Exception) {
                    // This can happen if app is in background and restricted.
                    // But we likely was triggered by FCM which gives us temp whitelist.
                    DebugLog.print("$TAG ⚠️ startForegroundService failed (${e.message}), falling back to startService")
                    startService(intent)
                }
            } else {
                startService(intent)
            }
            DebugLog.print("$TAG ✅ startCallNotification sent to service")
        } catch (e: Exception) {
            DebugLog.print("$TAG ❌ Error starting service: ${e.message}")
            DebugLog.print(e)
        }
    }

    private fun stopCallNotification() {
        DebugLog.print("$TAG 📵 stopCallNotification called")

        val intent = Intent(this, CallNotificationService::class.java).apply {
            action = "STOP_CALL"
        }

        try {
            stopService(intent)
            DebugLog.print("$TAG ✅ stopCallNotification sent to service")
        } catch (e: Exception) {
            DebugLog.print("$TAG ❌ Error stopping service: ${e.message}")
            DebugLog.print(e)
        }
    }

    private fun showBackgroundCallNotification(callerName: String, channelName: String) {
        DebugLog.print("$TAG 📱 showBackgroundCallNotification: $callerName")
        
        try {
            val intent = Intent(this, CallNotificationService::class.java).apply {
                action = "SHOW_BACKGROUND_NOTIFICATION"
                putExtra("callerName", callerName)
                putExtra("channelName", channelName)
            }
            startService(intent) // Background notifications don't strictly need startForeground IF we are already running? No, stick to pattern.
            // Actually, if we are in call, we are likely foreground.
            DebugLog.print("$TAG ✅ Background notification service called")
        } catch (e: Exception) {
            DebugLog.print("$TAG ❌ Error showing background notification: ${e.message}")
        }
    }

    private fun hideBackgroundCallNotification() {
        DebugLog.print("$TAG 📵 hideBackgroundCallNotification")
        try {
            val intent = Intent(this, CallNotificationService::class.java).apply {
                action = "HIDE_BACKGROUND_NOTIFICATION"
            }
            startService(intent)
            DebugLog.print("$TAG ✅ Background notification hidden")
        } catch (e: Exception) {
            DebugLog.print("$TAG ❌ Error hiding background notification: ${e.message}")
        }
    }
}
