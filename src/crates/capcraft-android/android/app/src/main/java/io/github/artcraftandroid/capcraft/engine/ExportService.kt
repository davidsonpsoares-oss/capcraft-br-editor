package io.github.artcraftandroid.capcraft.engine

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.artcraftandroid.capcraft.R

/**
 * Keeps the app alive while a video exports with the app in the background, as a foreground
 * service whose notification shows how far the export has got. It does no work of its own: the
 * engine exports on its own thread, and this is started with the export and stopped as it ends.
 */
class ExportService : Service() {
    // Android 15 limits data-sync services to six hours a day (CapCraft Forge 0.0.9). Past it the
    // export is stopped cleanly, as a Cancel would, rather than left running with no service.
    override fun onTimeout(startId: Int, fgsType: Int) {
        runCatching { io.github.artcraftandroid.capcraft.core.cancelExport() }
        stopSelf()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = running(this, 0f)
        // refused (the app went to the background just then), the export goes on without the service
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(ID, notification)
            }
        }
        foreground = true
        // the export was over before the system got here
        if (!wanted) stopSelf()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        foreground = false
        super.onDestroy()
    }

    companion object {
        private const val ID = 41
        private const val DONE_ID = 42
        private const val CHANNEL = "export"

        /** Whether an export wants the service, and whether the service is in the foreground yet. */
        @Volatile private var wanted = false
        @Volatile private var foreground = false

        /** The last share shown, so the notification is redrawn every few percent rather than every frame. */
        @Volatile private var shown = -1

        private fun channel(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL) == null) {
                manager.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.exports_channel), NotificationManager.IMPORTANCE_LOW))
            }
        }

        /** Opens the app where it was, from a notification. */
        private fun opening(context: Context): PendingIntent? {
            val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
            launch.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
            return PendingIntent.getActivity(context, 0, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }

        private fun running(context: Context, fraction: Float) = NotificationCompat.Builder(context, CHANNEL.also { channel(context) })
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle(context.getString(R.string.exporting_video))
            .setContentText("${(fraction * 100).toInt()}%")
            .setProgress(100, (fraction * 100).toInt(), false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(opening(context))
            .build()

        /** Starts keeping the app alive for an export. */
        fun start(context: Context) {
            shown = -1
            wanted = true
            runCatching { ContextCompat.startForegroundService(context, Intent(context, ExportService::class.java)) }
        }

        /** Shows how far the export has got, every few percent. */
        fun progress(context: Context, fraction: Float) {
            val percent = (fraction * 100).toInt()
            if (percent < shown + 2 && percent < 100) return
            shown = percent
            runCatching { NotificationManagerCompat.from(context).notify(ID, running(context, fraction)) }
        }

        /** Stops keeping the app alive; with [message], leaves a notification saying how it ended. */
        fun finish(context: Context, message: String?) {
            // Stopped before it reached the foreground, Android ends the whole app: an export that
            // fails or is cancelled at once leaves the service to stop itself when it gets there.
            wanted = false
            if (foreground) runCatching { context.stopService(Intent(context, ExportService::class.java)) }
            if (message == null) return
            runCatching {
                channel(context)
                val done = NotificationCompat.Builder(context, CHANNEL)
                    .setSmallIcon(android.R.drawable.stat_sys_upload_done)
                    .setContentTitle(message)
                    .setAutoCancel(true)
                    .setContentIntent(opening(context))
                    .build()
                NotificationManagerCompat.from(context).notify(DONE_ID, done)
            }
        }
    }
}
