package com.rajatsolankii.vortex.features.updater

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.rajatsolankii.vortex.features.player.PlayerSettingsStorage

private const val UPDATE_CHANNEL_ID = "app_updates"
private const val UPDATE_NOTIFICATION_ID = 7201

@android.annotation.SuppressLint("MissingPermission") // checked via areNotificationsEnabled()
internal actual fun postUpdateAvailableNotification(tag: String, title: String) {
    val context = PlayerSettingsStorage.applicationContext() ?: return
    val manager = NotificationManagerCompat.from(context)
    if (!manager.areNotificationsEnabled()) return

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val system = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        if (system?.getNotificationChannel(UPDATE_CHANNEL_ID) == null) {
            system?.createNotificationChannel(
                NotificationChannel(UPDATE_CHANNEL_ID, "App updates", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Tells you when a new version of Vortex is available"
                },
            )
        }
    }

    // Opening the app shows the in-app update dialog.
    val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
        ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        ?: return
    val pending = PendingIntent.getActivity(
        context,
        UPDATE_NOTIFICATION_ID,
        launch,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val version = tag.removePrefix("v")
    val notification = NotificationCompat.Builder(context, UPDATE_CHANNEL_ID)
        .setSmallIcon(com.rajatsolankii.vortex.R.drawable.ic_notification_small)
        .setContentTitle("Vortex $version is available")
        .setContentText("Tap to download and install the update.")
        .setStyle(NotificationCompat.BigTextStyle().bigText("$title is ready. Tap to download and install it in the app."))
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
        .setAutoCancel(true)
        .setContentIntent(pending)
        .build()
    runCatching { manager.notify(UPDATE_NOTIFICATION_ID, notification) }
}
