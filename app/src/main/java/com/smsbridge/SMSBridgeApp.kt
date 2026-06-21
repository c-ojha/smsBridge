package com.smsbridge

import android.app.Application
import com.google.android.material.color.DynamicColors
import com.smsbridge.data.repository.SmsRepository
import com.smsbridge.data.db.AppDatabase
import com.smsbridge.util.AppSettings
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
        pruneOldLogs()
    }

    /** Drop delivery logs older than the user-configured retention window. */
    private fun pruneOldLogs() {
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching {
                val keepDays = AppSettings(this@SMSBridgeApp).logRetentionDays
                SmsRepository(database.messageDao(), database.deliveryLogDao())
                    .pruneOldLogs(keepDays)
            }
        }
    }
}
