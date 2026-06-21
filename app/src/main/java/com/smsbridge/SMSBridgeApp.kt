package com.smsbridge

import android.app.Application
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
