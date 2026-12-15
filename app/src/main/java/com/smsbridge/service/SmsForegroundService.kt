package com.smsbridge.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import com.smsbridge.SMSBridgeApp
import com.smsbridge.data.db.entity.MessageEntity
import com.smsbridge.data.db.entity.MessageType
import com.smsbridge.data.repository.SmsRepository
import com.smsbridge.util.NotificationHelper
import kotlinx.coroutines.*

/**
 * Foreground service that:
 *  - Keeps the process alive (foreground priority, same as visible UI)
 *  - Processes incoming SMS: saves to local DB, dispatches to webhooks
 *
 * Crash safety: each incoming message is saved with dispatchPending = true and the flag is
 * cleared once its dispatch finishes. If the process dies mid-flight, the next service start
 * re-dispatches only those unfinished messages.
 *
 * This deliberately does NOT use START_REDELIVER_INTENT. Android keeps every delivered intent
 * until stopSelf(startId) is called for it, and this service never stops — so after a process
 * death it re-delivered every SMS received since the service started, re-forwarding hundreds
 * of old messages in one burst.
 */
class SmsForegroundService : Service() {

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private lateinit var dispatcher: WebhookDispatcher
    private lateinit var smsRepo: SmsRepository

    override fun onCreate() {
        super.onCreate()
        val app = applicationContext as SMSBridgeApp
        dispatcher = WebhookDispatcher(this)
        smsRepo = SmsRepository(app.database.messageDao(), app.database.deliveryLogDao())
        startForeground(
            NotificationHelper.NOTIF_FOREGROUND_ID,
            NotificationHelper.buildForegroundNotification(this)
        )
        // Only rows older than this instance can be leftovers; anything newer is being
        // handled by onStartCommand below.
        val startedAt = System.currentTimeMillis()
        scope.launch { runCatching { resumeInterruptedDispatches(startedAt) } }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val sender = intent?.getStringExtra(EXTRA_SENDER)
        val body = intent?.getStringExtra(EXTRA_BODY)

        if (sender != null && body != null) {
            scope.launch {
                // Save to local inbox first
                val messageId = smsRepo.insertMessage(
                    MessageEntity(
                        address = sender,
                        body = body,
                        type = MessageType.INBOX,
                        read = false,
                        dispatchPending = true
                    )
                )
                // Show incoming notification
                NotificationHelper.showIncomingMessage(
                    this@SmsForegroundService, sender, body,
                    NotificationHelper.NOTIF_INCOMING_BASE_ID + sender.hashCode()
                )
                // Forward to matching webhooks
                val forwarded = dispatcher.dispatch(sender, body)
                if (messageId > 0) {
                    smsRepo.clearDispatchPending(messageId)
                    if (forwarded) smsRepo.markForwarded(messageId)
                }
            }
        }

        // Restart after process death with a null intent — nothing is re-delivered.
        return START_STICKY
    }

    /**
     * Finishes dispatches cut short by process death. The flag is cleared before retrying, so
     * a message is dispatched at most twice and one that crashes the app cannot loop forever.
     */
    private suspend fun resumeInterruptedDispatches(startedAt: Long) {
        for (message in smsRepo.getInterruptedDispatches(before = startedAt)) {
            smsRepo.clearDispatchPending(message.id)
            if (dispatcher.dispatch(message.address, message.body)) {
                smsRepo.markForwarded(message.id)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_SENDER = "sender"
        private const val EXTRA_BODY = "body"
        private const val ACTION_ENQUEUE = "com.smsbridge.action.ENQUEUE_SMS"
        private const val ACTION_START = "com.smsbridge.action.START_PERSISTENT"

        fun enqueueSms(context: Context, sender: String, body: String) {
            val intent = Intent(context, SmsForegroundService::class.java).apply {
                action = ACTION_ENQUEUE
                putExtra(EXTRA_SENDER, sender)
                putExtra(EXTRA_BODY, body)
            }
            context.startForegroundService(intent)
        }

        fun startPersistent(context: Context) {
            val intent = Intent(context, SmsForegroundService::class.java).apply {
                action = ACTION_START
            }
            context.startForegroundService(intent)
        }
    }
}
