package com.smsbridge.service

import android.content.Context
import android.util.Log
import com.smsbridge.SMSBridgeApp
import com.smsbridge.data.db.entity.DeliveryLogEntity
import com.smsbridge.data.db.entity.DeliveryStatus
import com.smsbridge.data.repository.SmsRepository
import com.smsbridge.data.repository.WebhookRepository
import com.smsbridge.util.FilterMatcher
import com.smsbridge.util.NotificationHelper
import kotlinx.coroutines.delay
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Core forwarding engine. Called from SmsForegroundService on each incoming SMS.
 * For every enabled webhook whose filters match, it:
 *   1. Creates a delivery log entry (in failed-only mode, only if the delivery fails)
 *   2. Attempts HTTP POST with configured headers
 *   3. On failure, retries up to webhook.retryCount more times (1 initial send +
 *      retryCount retries) with exponential back-off
 *   4. Updates log status (SUCCESS / FAILED) and shows a notification on final failure
 */
class WebhookDispatcher(private val context: Context) {

    private val app = context.applicationContext as SMSBridgeApp
    private val db = app.database
    private val webhookRepo = WebhookRepository(
        db.webhookDao(), db.filterRuleDao(), db.webhookHeaderDao(),
        com.smsbridge.util.SecureStorage(context)
    )
    private val smsRepo = SmsRepository(db.messageDao(), db.deliveryLogDao())
    private val settings = com.smsbridge.util.AppSettings(context)

    // Timeout is read from user settings each time the dispatcher is created
    // (a fresh instance is created per incoming SMS), so changes take effect immediately.
    private val client = run {
        val timeout = settings.httpTimeoutSec.toLong()
        OkHttpClient.Builder()
            .connectTimeout(timeout, TimeUnit.SECONDS)
            .readTimeout(timeout, TimeUnit.SECONDS)
            .writeTimeout(timeout, TimeUnit.SECONDS)
            .build()
    }

    /**
     * @return true when at least one webhook matched and every matching webhook accepted the
     * message — i.e. it is fully forwarded and safe to auto-delete later.
     */
    suspend fun dispatch(sender: String, body: String): Boolean {
        val webhooks = webhookRepo.getEnabledWebhooks()
        var matched = false
        var allDelivered = true
        val onlyFailedLogs = settings.keepOnlyFailedLogs
        for (webhook in webhooks) {
            val rules = webhookRepo.getFilters(webhook.id)
            if (!FilterMatcher.matches(webhook, rules, sender, body)) continue
            matched = true

            // In failed-only mode nothing is written unless the delivery ultimately fails, so a
            // successful forward costs zero log writes (was: 1 insert + 2 or more updates).
            var log = DeliveryLogEntity(
                webhookId = webhook.id,
                webhookName = webhook.name,
                sender = sender,
                bodyPreview = body.take(120)
            )
            if (!onlyFailedLogs) log = log.copy(id = smsRepo.insertLog(log))

            var success = false
            var lastCode = 0
            var lastError: String? = null

            // Headers and payload are identical across retries, so resolve them once
            // (DB read + per-header AES-GCM decrypt) instead of on every attempt.
            val resolvedHeaders = webhookRepo.getHeaders(webhook.id).mapNotNull { header ->
                val value = webhookRepo.decryptHeaderValue(header.encryptedValue)
                if (header.key.isNotBlank() && value.isNotBlank()) header.key to value else null
            }
            val payloadBody = buildPayload(sender, body).toString()
                .toRequestBody("application/json".toMediaType())

            // One initial send plus up to retryCount retries (matches the "Max Retries" label).
            val totalAttempts = webhook.retryCount + 1
            repeat(totalAttempts) { attempt ->
                if (success) return@repeat
                val attemptNum = attempt + 1

                log = log.copy(status = DeliveryStatus.RETRYING, attempts = attemptNum, lastAttemptAt = System.currentTimeMillis())
                if (!onlyFailedLogs) smsRepo.updateLog(log)

                try {
                    val requestBuilder = Request.Builder().url(webhook.url).post(payloadBody)
                    resolvedHeaders.forEach { (key, value) -> requestBuilder.addHeader(key, value) }

                    client.newCall(requestBuilder.build()).execute().use { response ->
                        lastCode = response.code
                        if (response.isSuccessful) {
                            success = true
                        } else {
                            lastError = "HTTP ${response.code}"
                        }
                    }
                } catch (e: Exception) {
                    lastError = e.message ?: "Unknown error"
                    Log.w("WebhookDispatcher", "Attempt $attemptNum failed for ${webhook.name}: $lastError")
                }

                if (!success && attempt < totalAttempts - 1) {
                    delay(webhook.retryDelayMs * (attempt + 1))
                }
            }

            val finalStatus = if (success) DeliveryStatus.SUCCESS else DeliveryStatus.FAILED
            val finalLog = log.copy(status = finalStatus, responseCode = lastCode, errorMessage = lastError)
            when {
                !onlyFailedLogs -> smsRepo.updateLog(finalLog)
                !success -> smsRepo.insertLog(finalLog)
            }

            if (!success) {
                allDelivered = false
                NotificationHelper.showForwardFailure(
                    context, webhook.name, sender,
                    NotificationHelper.NOTIF_FAILURE_BASE_ID + webhook.id.toInt()
                )
            }
        }
        // Enforce the cap as logs are written — the daily job alone can't hold it on busy phones.
        if (matched) settings.maxLogEntries.takeIf { it > 0 }?.let { smsRepo.trimLogs(it) }
        return matched && allDelivered
    }

    private fun buildPayload(sender: String, body: String): JSONObject = JSONObject().apply {
        put("sender", sender)
        // "body" is the canonical field (matches the BODY filter name); "message" kept for
        // backward compatibility with existing receivers. Both carry the same SMS text.
        put("body", body)
        put("message", body)
        put("timestamp", System.currentTimeMillis())
        put("device_id", android.provider.Settings.Secure.getString(
            context.contentResolver, android.provider.Settings.Secure.ANDROID_ID
        ))
    }
}
