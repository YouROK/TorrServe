package ru.yourok.torrserve.server.local.services

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
import android.graphics.BitmapFactory
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.graphics.drawable.IconCompat
import ru.yourok.torrserve.BuildConfig
import ru.yourok.torrserve.R
import ru.yourok.torrserve.app.App
import ru.yourok.torrserve.atv.Utils
import ru.yourok.torrserve.server.local.TorrService
import ru.yourok.torrserve.ui.activities.main.MainActivity
import ru.yourok.torrserve.utils.Accessibility

/**
 * Process-wide, refcounted binding to NotificationTS.
 * All clients (TorrService, GlobalTorrService) share one ServiceConnection.
 * NotificationTS is bound while refCount > 0 and unbound when it reaches 0.
 */
object NotificationHolder {
    private const val TAG = "NotificationHolder"

    private var mService: NTS? = null
    private var bound = false
    private var refCount = 0
    private val lock = Any()

    private val mConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val svc = (service as NTS.LocalBinder).service
            val rc = synchronized(lock) {
                mService = svc
                refCount
            }
            if (BuildConfig.DEBUG) Log.d(TAG, "onServiceConnected (refCount=$rc)")
            // Refresh content in case accessibility state changed while disconnected.
            // Called outside the lock so we don't hold it during startForeground IPC.
            svc.refreshNotification()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            synchronized(lock) {
                mService = null
                if (BuildConfig.DEBUG) Log.d(TAG, "onServiceDisconnected (refCount=$refCount)")
                // Do NOT clear `bound` — the binding is still registered; the system
                // will reconnect and call onServiceConnected again if the service restarts.
            }
        }
    }

    fun bind(context: Context) {
        synchronized(lock) {
            refCount++
            if (!bound) {
                bound = context.applicationContext.bindService(
                    Intent(context.applicationContext, NTS::class.java),
                    mConnection,
                    Context.BIND_AUTO_CREATE
                )
                if (BuildConfig.DEBUG) Log.d(TAG, "bindService -> $bound (refCount=$refCount)")
                if (!bound) {
                    // bindService refused — don't leave refCount > 0 with no binding.
                    refCount--
                }
            }
        }
    }

    fun unbind(context: Context) {
        synchronized(lock) {
            if (refCount > 0) refCount--
            if (refCount == 0 && bound) {
                try {
                    context.applicationContext.unbindService(mConnection)
                } catch (e: Exception) {
                    if (BuildConfig.DEBUG) Log.w(TAG, "unbindService threw: ${e.message}")
                }
                bound = false
                mService = null
                if (BuildConfig.DEBUG) Log.d(TAG, "unbindService done (refCount=0)")
            }
        }
    }

    /** Refresh the notification (e.g. after accessibility state changes). */
    fun refresh() {
        val svc = synchronized(lock) { mService }
        svc?.refreshNotification()
    }
}

class NTS : Service() {
    companion object {
        const val NOTIFICATION_ID = 1337
        const val CHANNEL_ID = BuildConfig.APPLICATION_ID
    }

    private lateinit var notificationManager: NotificationManager
    private var builder: NotificationCompat.Builder? = null

    private val mBinder = LocalBinder()

    val notificationId = NOTIFICATION_ID
    val channelId = CHANNEL_ID
    private val channelName = "ru.yourok.torrserve"
    private val lock = Any()

    inner class LocalBinder : Binder() {
        internal val service: NTS
            get() = this@NTS
    }

    override fun onCreate() {
        notificationManager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        createNotification()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent): IBinder {
        return mBinder
    }

    override fun onUnbind(intent: Intent?): Boolean {
        // Bound-only service: when the last client unbinds, stop ourselves.
        // (The system would also destroy us, but stopSelf makes it explicit and
        // removes the foreground notification immediately.)
        stopSelf()
        return super.onUnbind(intent)
    }

    @Suppress("DEPRECATION")
    override fun onDestroy() {
        synchronized(lock) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else
                stopForeground(true)
        }
    }

    /** Rebuild the notification to reflect the current accessibility state. */
    fun refreshNotification() {
        createNotification()
    }

    private var lastAccEnabled: Boolean? = null

    @SuppressLint("InlinedApi")
    private fun createNotification() {
        synchronized(lock) {
            val exitIntent = Intent(this, TorrService::class.java)
            exitIntent.action = TorrService.ACTION_STOP
            exitIntent.putExtra("forceclose", true)
            val exitPendingIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
                PendingIntent.getService(
                    this, 1, exitIntent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            else
                PendingIntent.getService(this, 1, exitIntent, PendingIntent.FLAG_UPDATE_CURRENT)

            val contentIntent = Intent(this, MainActivity::class.java)
            contentIntent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            val contentPendingIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
                PendingIntent.getActivity(this, 0, contentIntent, PendingIntent.FLAG_IMMUTABLE)
            else
                PendingIntent.getActivity(this, 0, contentIntent, 0)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    channelId, channelName, NotificationManager.IMPORTANCE_LOW
                )
                getSystemService(NotificationManager::class.java)!!
                    .createNotificationChannel(channel)
            }

            val accEnabled = Accessibility.isEnabledService(App.context)
            val accessibilityNote = if (accEnabled)
                getText(R.string.accessibility_note)
            else
                getText(R.string.stat_running)

            // Rebuild the builder when accEnabled changes: the action list
            // (Exit button) depends on it, and NotificationCompat.Builder action
            // lists cannot be reliably removed once added.
            if (builder == null || accEnabled != lastAccEnabled) {
                builder = NotificationCompat.Builder(this, channelId)
                    .setContentTitle(getString(R.string.app_name))
                    .setContentText(getString(R.string.stat_running))
                    .setAutoCancel(false)
                    .setOngoing(true)
                    .setContentIntent(contentPendingIntent)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(accessibilityNote))
                if (!accEnabled) {
                    builder?.addAction(
                        android.R.drawable.ic_menu_close_clear_cancel,
                        getText(R.string.exit).toString().uppercase(),
                        exitPendingIntent
                    )
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
                    builder?.setSmallIcon(IconCompat.createWithResource(this, R.drawable.ts_icon))
                else
                    builder?.setSmallIcon(R.drawable.ts_icon_white)
                lastAccEnabled = accEnabled
            } else {
                builder?.setStyle(NotificationCompat.BigTextStyle().bigText(accessibilityNote))
            }
            if (Utils.isAmazonTV)
                builder?.setLargeIcon(
                    BitmapFactory.decodeResource(resources, R.drawable.ic_notification)
                )

            builder?.let {
                ServiceCompat.startForeground(
                    this,
                    notificationId,
                    it.build(),
                    FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            }
        }
    }
}