package com.gprayer.app.notify

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.gprayer.app.R
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.UpdateLinks

/**
 * SPEC: the settings switch «تحديث التطبيق متاح» had nothing behind it.
 *
 * This is the notice: a newer build exists, so say so once, and tapping it opens the release
 * page in the browser. The app still downloads and installs nothing by itself.
 */
object UpdateNotice {

    private const val ID = 3400

    fun post(context: Context, versionCode: Int, versionName: String) {
        if (!Prefs.notifyUpdate) return
        // إشعار واحد لكل إصدار: الفحص بيمشي مرة في اليوم، والإشعار كان بيترمي كل مرة
        // الإصدار الجديد لسه موجود — يعني إشعار يومي بنفس الخبر. بقى مرة واحدة لكل رقم إصدار.
        if (Prefs.updateNotifiedCode >= versionCode) return
        Prefs.updateNotifiedCode = versionCode
        if (!NotificationHelper.canNotify(context)) return
        val open = Intent(Intent.ACTION_VIEW, Uri.parse(UpdateLinks.RELEASES_URL)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        var flags = PendingIntent.FLAG_UPDATE_CURRENT
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
            flags = flags or PendingIntent.FLAG_IMMUTABLE
        }
        val pending = PendingIntent.getActivity(context, ID, open, flags)
        val notification = NotificationCompat.Builder(context, NotificationHelper.CHANNEL_REMINDER)
            .setSmallIcon(R.drawable.ic_stat_gprayer)
            .setLargeIcon(NotificationHelper.largeIcon(context))
            .setContentTitle(context.getString(R.string.update_available_title))
            .setContentText(context.getString(R.string.update_available_body, versionName))
            .setStyle(NotificationCompat.BigTextStyle().bigText(context.getString(R.string.update_available_body, versionName)))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(ID, notification)
        } catch (e: SecurityException) {
            // The permission was taken away between the check and the post.
        }
    }
}
