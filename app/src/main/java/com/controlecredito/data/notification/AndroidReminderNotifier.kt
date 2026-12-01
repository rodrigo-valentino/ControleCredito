package com.controlecredito.data.notification

import android.Manifest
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
import com.controlecredito.R
import com.controlecredito.domain.calendar.ReminderNotice
import com.controlecredito.domain.calendar.ReminderNotifier
import com.controlecredito.ui.MainActivity
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

class AndroidReminderNotifier @Inject constructor(
    @ApplicationContext private val context: Context
) : ReminderNotifier {

    override fun show(notice: ReminderNotice): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false

        ensureChannel(context)
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_money)
            .setContentTitle(notice.title)
            .setContentText(notice.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(notice.text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        NotificationManagerCompat.from(context).notify(notice.reminderId.toInt(), n)
        return true
    }

    companion object {
        const val CHANNEL_ID = "vencimentos"

        fun ensureChannel(context: Context) {
            val channel = NotificationChannel(CHANNEL_ID, "Vencimentos", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Avisos de vencimentos com 30, 15 e 7 dias de antecedência"
            }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }
}
