package ru.yourok.torrserve.server.local.services

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Intent
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import ru.yourok.torrserve.BuildConfig
import ru.yourok.torrserve.server.api.Api
import ru.yourok.torrserve.server.local.ServerFile
import ru.yourok.torrserve.server.local.TorrService

@SuppressLint("AccessibilityPolicy")
class GlobalTorrService : AccessibilityService() {
    private val serverFile = ServerFile()
    private val TAG = javaClass.simpleName.take(21)

    override fun onServiceConnected() {
        if (!serverFile.exists() || !TorrService.isLocal()) return
        if (BuildConfig.DEBUG) Log.d(TAG, "onServiceConnected()")
        // Don't block the main thread: do the shutdown/wait/start on a background thread.
        Thread {
            try {
                if (Api.echo().isNotEmpty()) {
                    Api.shutdown()
                    // wait for the old process to release the port and exit
                    val deadline = System.currentTimeMillis() + 3000
                    while (System.currentTimeMillis() < deadline &&
                        (Api.echo().isNotEmpty() || serverFile.isRunning())
                    ) {
                        Thread.sleep(100)
                    }
                }
            } catch (e: Exception) {
                if (BuildConfig.DEBUG) Log.d(TAG, "shutdown() threw (not running?): ${e.message}")
            }
            if (!serverFile.isRunning()) {
                if (BuildConfig.DEBUG) Log.d(TAG, "starting server")
                serverFile.run()
            } else {
                if (BuildConfig.DEBUG) Log.w(TAG, "server still running after shutdown — not starting a second instance")
            }
        }.start()
        NotificationHolder.bind(this)
        NotificationHolder.refresh()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {}

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        NotificationHolder.unbind(this)
        if (BuildConfig.DEBUG) Log.d(TAG, "onUnbind: stopping server")
        // Accessibility is the keep-alive in this mode. If the service unbinds,
        // the user disabled accessibility (or the binding is being torn down) —
        // stop the server symmetrically with onServiceConnected starting it.
        Thread {
            try {
                if (Api.echo().isNotEmpty()) Api.shutdown()
            } catch (_: Exception) {
            }
            if (serverFile.isRunning()) serverFile.stop()
        }.start()
        return false
    }
}