package com.controlecredito

import android.app.Application
import com.controlecredito.data.notification.AndroidReminderNotifier
import com.controlecredito.data.notification.ReminderScheduler
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class ControleCreditoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AndroidReminderNotifier.ensureChannel(this)
        ReminderScheduler.schedule(this)
    }
}
