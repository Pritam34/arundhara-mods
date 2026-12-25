package com.arundharamods.detector.checks

import android.app.Service
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger

/**
 * Sandboxed android:isolatedProcess="true" service.
 * Executes mountinfo reads outside the app process to reduce Zygisk/hook tampering risk.
 */
class IsolatedProbeService : Service() {
    companion object {
        const val MSG_SCAN_MOUNTS = 1
        const val MSG_SCAN_MOUNTS_REPLY = 2
        const val KEY_RESULT = "result"
    }

    private val handler = object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(msg: Message) {
            if (msg.what == MSG_SCAN_MOUNTS) {
                val res = if (NativeBridge.isLoaded) {
                    NativeBridge.scanMounts()
                } else {
                    "unreadable"
                }
                val reply = Message.obtain(null, MSG_SCAN_MOUNTS_REPLY).apply {
                    data = Bundle().apply { putString(KEY_RESULT, res) }
                }
                runCatching { msg.replyTo?.send(reply) }
            } else {
                super.handleMessage(msg)
            }
        }
    }

    private val messenger = Messenger(handler)

    override fun onBind(intent: Intent?): IBinder = messenger.binder
}
