package com.arox.jam.player

import android.content.ComponentName
import android.content.Context
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat

/**
 * Does nothing by itself. Android only lets an app read other apps' media sessions (to see what
 * the YouTube app is playing and when a song ends) while it holds notification access, and that
 * access is granted to a NotificationListenerService like this one.
 */
class MediaWatcherService : NotificationListenerService() {
    companion object {
        fun component(context: Context) = ComponentName(context, MediaWatcherService::class.java)

        fun isGranted(context: Context): Boolean =
            NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
    }
}
