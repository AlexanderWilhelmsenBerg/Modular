package io.github.alexanderwilhelmsenberg.modular.addon.notifications

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import java.time.LocalDateTime

class DigestJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        val prefs = NotificationPreferences(this)
        val now = LocalDateTime.now()
        val today = now.toLocalDate().toString()
        val digest = prefs.digest
        if (!digest.enabled || digest.isQuiet(now.toLocalTime()) || prefs.lastDigest == today ||
            !NotificationAccess.available(this)) return false
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        val manager = getSystemService(NotificationManager::class.java)
        if (!manager.areNotificationsEnabled()) return false
        val items = NotificationAccess.active(this, prefs.allowed)
        if (items.isEmpty()) return false
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Quiet digest", NotificationManager.IMPORTANCE_LOW))
        if (manager.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) return false
        val view = PendingIntent.getActivity(this, 0, Intent(this, NotificationsActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val apps = items.distinctBy(LiveNotification::packageName).size
        manager.notify(DIGEST_ID, Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("Notifications digest")
            .setContentText("${items.size} active across $apps selected apps").setContentIntent(view)
            .setAutoCancel(true).setVisibility(Notification.VISIBILITY_SECRET).build())
        prefs.lastDigest = today
        return false
    }

    override fun onStopJob(params: JobParameters): Boolean = false

    companion object {
        private const val DIGEST_ID = 57
        private const val CHANNEL = "quiet_digest"
        internal fun schedule(context: Context) {
            val scheduler = context.getSystemService(JobScheduler::class.java)
            if (!NotificationPreferences(context).digest.enabled) {
                scheduler.cancel(DIGEST_ID)
                context.getSystemService(NotificationManager::class.java).cancel(DIGEST_ID)
            } else if (scheduler.getPendingJob(DIGEST_ID) == null) {
                scheduler.schedule(JobInfo.Builder(DIGEST_ID, ComponentName(context, DigestJob::class.java))
                    .setPeriodic(60L * 60 * 1_000).setPersisted(true).build())
            }
        }
    }
}
