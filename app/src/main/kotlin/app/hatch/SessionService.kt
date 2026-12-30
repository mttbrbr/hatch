package app.hatch

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.hatch.core.model.Server

/**
 * Keeps the process alive while at least one SSH session is connected,
 * so switching apps or turning off the screen does not drop it.
 */
class SessionService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    /** Refreshes the notification without going through startForegroundService. */
    fun update(servers: List<Server>) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(servers))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val container = (application as HatchApp).container
        if (intent?.action == ACTION_DISCONNECT_ALL) {
            container.sessions.closeAll()
            stopSelf()
            return START_NOT_STICKY
        }
        val servers = container.sessions.connected.value
        if (servers.isEmpty()) {
            stopSelf()
            return START_NOT_STICKY
        }
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, buildNotification(servers),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
        )
        return START_NOT_STICKY
    }

    private fun buildNotification(servers: List<Server>): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Active sessions", NotificationManager.IMPORTANCE_LOW).apply {
                setShowBadge(false)
            }
        )
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val disconnect = PendingIntent.getService(
            this, 1,
            Intent(this, SessionService::class.java).setAction(ACTION_DISCONNECT_ALL),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val title = if (servers.size == 1) "Connected to ${servers[0].displayName}" else "${servers.size} active SSH sessions"
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(servers.joinToString { it.displayName })
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .addAction(0, "Disconnect", disconnect)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    companion object {
        private const val CHANNEL = "sessions"
        private const val NOTIFICATION_ID = 1
        private const val ACTION_DISCONNECT_ALL = "app.hatch.DISCONNECT_ALL"

        @Volatile private var instance: SessionService? = null

        /** Starts/updates the service, or stops it when nothing is connected. */
        fun sync(context: Context, connected: List<Server>) {
            val running = instance
            when {
                connected.isEmpty() -> running?.stopSelf()
                // Already foreground: just refresh (starting again from background is not allowed).
                running != null -> running.update(connected)
                else -> try {
                    ContextCompat.startForegroundService(context, Intent(context, SessionService::class.java))
                } catch (e: IllegalStateException) {
                    // Background start refused (e.g. connected while app hidden): sessions still work
                    // while the process lives; the service starts next time the app is in front.
                }
            }
        }
    }
}
