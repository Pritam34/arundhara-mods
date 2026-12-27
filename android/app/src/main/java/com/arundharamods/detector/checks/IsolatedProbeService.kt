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
 * Executes mountinfo, maps, smaps, and fd-leak probes outside the main app process
 * to catch Zygisk/hook/mount tampering that skips isolated sandboxes.
 */
class IsolatedProbeService : Service() {
    companion object {
        const val MSG_SCAN_MOUNTS = 1
        const val MSG_SCAN_MOUNTS_REPLY = 2
        const val KEY_RESULT = "result"
        const val KEY_MAPS = "maps"
        const val KEY_RUNTIME = "runtime"
    }

    private val handler = object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(msg: Message) {
            if (msg.what == MSG_SCAN_MOUNTS) {
                val loaded = NativeBridge.isLoaded
                val mounts = if (loaded) NativeBridge.scanMounts() else "unreadable"
                val maps = if (loaded) NativeBridge.scanMaps() else "unreadable"
                val runtime = if (loaded) NativeBridge.probeRuntimeIntegrity() else ""
                val reply = Message.obtain(null, MSG_SCAN_MOUNTS_REPLY).apply {
                    data = Bundle().apply {
                        putString(KEY_RESULT, mounts)
                        putString(KEY_MAPS, maps)
                        putString(KEY_RUNTIME, runtime)
                    }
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
