package com.smsbridge.util

import com.smsbridge.data.db.entity.FilterRuleEntity
import com.smsbridge.data.db.entity.WebhookEntity
import org.json.JSONArray
import org.json.JSONObject

/**
 * Serializes a webhook (with its filters and headers) to / from a compact JSON string
 * that is embedded in a QR code for sharing between devices.
 *
 * Header values are carried in PLAINTEXT inside the payload (the user opted to include
 * secrets), so the resulting QR should only be shared with trusted parties.
 */
object WebhookShareCodec {

    private const val TYPE = "smsbridge.webhook"
    private const val VERSION = 1

    /** A header as it travels in the payload — value is the raw (decrypted) secret. */
    data class Header(val key: String, val value: String, val isSecret: Boolean)

    /** Result of decoding: entities ready to be inserted (id = 0, enabled = true). */
    data class Parsed(
        val webhook: WebhookEntity,
        val filters: List<FilterRuleEntity>,
        val headers: List<Header>
    )

    fun encode(
        webhook: WebhookEntity,
        filters: List<FilterRuleEntity>,
        headers: List<Header>
    ): String {
        val root = JSONObject()
        root.put("type", TYPE)
        root.put("v", VERSION)
        root.put("name", webhook.name)
        root.put("url", webhook.url)
        root.put("filterOperator", webhook.filterOperator)
        root.put("retryCount", webhook.retryCount)
        root.put("retryDelayMs", webhook.retryDelayMs)

        val filterArr = JSONArray()
        filters.forEach { f ->
            filterArr.put(JSONObject().apply {
                put("field", f.field)
                put("matchType", f.matchType)
                put("value", f.value)
                put("negate", f.negate)
            })
        }
        root.put("filters", filterArr)

        val headerArr = JSONArray()
        headers.forEach { h ->
            headerArr.put(JSONObject().apply {
                put("key", h.key)
                put("value", h.value)
                put("isSecret", h.isSecret)
            })
        }
        root.put("headers", headerArr)

        return root.toString()
    }

    /** @throws IllegalArgumentException if the payload is not a valid SMSBridge webhook QR. */
    fun decode(json: String): Parsed {
        val root = try {
            JSONObject(json)
        } catch (e: Exception) {
            throw IllegalArgumentException("Not a valid QR payload")
        }
        if (root.optString("type") != TYPE) {
            throw IllegalArgumentException("Not an SMSBridge webhook QR")
        }

        val name = root.optString("name").ifBlank { "Imported webhook" }
        val url = root.optString("url")
        if (url.isBlank()) throw IllegalArgumentException("QR is missing the webhook URL")

        val webhook = WebhookEntity(
            id = 0,
            name = name,
            url = url,
            enabled = true,
            filterOperator = if (root.optString("filterOperator") == "OR") "OR" else "AND",
            retryCount = root.optInt("retryCount", AppSettings.DEFAULT_RETRY_COUNT).coerceIn(1, 10),
            retryDelayMs = root.optLong("retryDelayMs", 5000L).coerceIn(1000L, 60_000L)
        )

        val filters = mutableListOf<FilterRuleEntity>()
        root.optJSONArray("filters")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                filters.add(
                    FilterRuleEntity(
                        webhookId = 0,
                        field = o.optString("field", "SENDER"),
                        matchType = o.optString("matchType", "CONTAINS"),
                        value = o.optString("value"),
                        negate = o.optBoolean("negate", false)
                    )
                )
            }
        }

        val headers = mutableListOf<Header>()
        root.optJSONArray("headers")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val key = o.optString("key")
                if (key.isNotBlank()) {
                    headers.add(Header(key, o.optString("value"), o.optBoolean("isSecret", false)))
                }
            }
        }

        return Parsed(webhook, filters, headers)
    }
}
