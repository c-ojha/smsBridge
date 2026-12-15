package com.smsbridge

import android.app.Application
import com.google.android.material.color.DynamicColors
import com.smsbridge.data.db.AppDatabase
import com.smsbridge.service.CleanupWorker
import com.smsbridge.util.NotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class SMSBridgeApp : Application() {

    val database by lazy { AppDatabase.getInstance(this) }

    override fun onCreate() {
        super.onCreate()
        // Material You: recolor every activity from the device wallpaper on Android 12+.
        // No-op on older versions, which fall back to the static theme palette.
        DynamicColors.applyToActivitiesIfAvailable(this)
        NotificationHelper.createChannels(this)
        CleanupWorker.schedule(this)
        // Also clean once at startup, in case the daily job has been deferred by the OS.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching { CleanupWorker.cleanNow(this@SMSBridgeApp) }
        }
    }
}
