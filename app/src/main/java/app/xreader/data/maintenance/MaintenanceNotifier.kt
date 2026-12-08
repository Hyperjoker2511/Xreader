package app.xreader.data.maintenance

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.xreader.MainActivity
import app.xreader.data.files.StorageMeter

/**
 * Dec7 update (§A4, Goldfish C-26): the maintenance pass's
 * telling. A plain-words notification after a pass that
 * reclaimed something worth mentioning — and ONLY then; a pass
 * that found nothing stays silent.
 *
 * POST_NOTIFICATIONS: the permission is declared in the
 * manifest. On API 33+ a pass still RUNS without it — the
 * telling simply falls back to the Storage screen's last-pass
 * line, and the Storage screen offers the "Allow notifications"
 * row that fires the system request. Maintenance never nags
 * anywhere else.
 */
class MaintenanceNotifier(private val context: Context) {

    private val manager = NotificationManagerCompat.from(context)

    /** True when a maintenance notification can actually reach
     * the user (below API 33: the manifest declaration is the
     * whole story; above: the runtime grant too). */
    fun canNotify(): Boolean {
        if (!manager.areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ContextCompat.checkSelfPermission(
                context, android.Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        }
        return true
    }

    fun showCleanedUp(bytes: Long, files: Int) {
        if (!canNotify()) return
        ensureChannel()
        val text = if (files > 0) {
            "Cleaned up ${StorageMeter.formatBytes(bytes)} of old " +
                "chapter pictures and cache."
        } else {
            "Cleaned up ${StorageMeter.formatBytes(bytes)} of cache."
        }
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("Xreader maintenance")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        runCatching { manager.notify(NOTIFICATION_ID, notification) }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Maintenance",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description =
                    "Tells you when automatic maintenance cleans up"
            }
            context.getSystemService(NotificationManager::class.java)
                ?.createNotificationChannel(channel)
        }
    }

    companion object {
        private const val CHANNEL_ID = "maintenance"
        private const val NOTIFICATION_ID = 4207

        /** Below this a pass is not worth a notification. */
        const val NOTIFY_THRESHOLD_BYTES: Long = 1024L * 1024L
    }
}
