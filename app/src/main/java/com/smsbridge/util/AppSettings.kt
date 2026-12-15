package com.smsbridge.util

import android.content.Context

/**
 * Global, user-configurable settings backed by SharedPreferences.
 * These replace values that used to be hardcoded across the app:
 *   - HTTP timeout used by [com.smsbridge.service.WebhookDispatcher]
 *   - Delivery-log retention (age, max entries, failed-only) used by the daily cleanup
 *   - Default retry count / delay pre-filled when creating a new webhook
 */
class AppSettings(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var httpTimeoutSec: Int
        get() = prefs.getInt(KEY_HTTP_TIMEOUT, DEFAULT_HTTP_TIMEOUT_SEC).coerceIn(5, 120)
        set(value) = prefs.edit().putInt(KEY_HTTP_TIMEOUT, value.coerceIn(5, 120)).apply()

    var logRetentionDays: Int
        get() = prefs.getInt(KEY_LOG_RETENTION, DEFAULT_LOG_RETENTION_DAYS).coerceIn(1, 365)
        set(value) = prefs.edit().putInt(KEY_LOG_RETENTION, value.coerceIn(1, 365)).apply()

    /** When true, successful deliveries are not logged at all — only failures are kept. */
    var keepOnlyFailedLogs: Boolean
        get() = prefs.getBoolean(KEY_ONLY_FAILED_LOGS, DEFAULT_KEEP_ONLY_FAILED_LOGS)
        set(value) = prefs.edit().putBoolean(KEY_ONLY_FAILED_LOGS, value).apply()

    /** Newest delivery-log entries to keep. 0 = no limit. */
    var maxLogEntries: Int
        get() = prefs.getInt(KEY_MAX_LOG_ENTRIES, DEFAULT_MAX_LOG_ENTRIES).coerceIn(0, 100_000)
        set(value) = prefs.edit().putInt(KEY_MAX_LOG_ENTRIES, value.coerceIn(0, 100_000)).apply()

    /** Days to keep a message after it was forwarded successfully. 0 = never auto-delete. */
    var autoDeleteForwardedDays: Int
        get() = prefs.getInt(KEY_AUTO_DELETE_FORWARDED, DEFAULT_AUTO_DELETE_FORWARDED_DAYS).coerceIn(0, 365)
        set(value) = prefs.edit().putInt(KEY_AUTO_DELETE_FORWARDED, value.coerceIn(0, 365)).apply()

    var defaultRetryCount: Int
        get() = prefs.getInt(KEY_DEFAULT_RETRY_COUNT, DEFAULT_RETRY_COUNT).coerceIn(1, 10)
        set(value) = prefs.edit().putInt(KEY_DEFAULT_RETRY_COUNT, value.coerceIn(1, 10)).apply()

    var defaultRetryDelaySec: Int
        get() = prefs.getInt(KEY_DEFAULT_RETRY_DELAY, DEFAULT_RETRY_DELAY_SEC).coerceIn(1, 60)
        set(value) = prefs.edit().putInt(KEY_DEFAULT_RETRY_DELAY, value.coerceIn(1, 60)).apply()

    companion object {
        private const val PREFS_NAME = "smsbridge_settings"
        private const val KEY_HTTP_TIMEOUT = "http_timeout_sec"
        private const val KEY_LOG_RETENTION = "log_retention_days"
        private const val KEY_ONLY_FAILED_LOGS = "keep_only_failed_logs"
        private const val KEY_MAX_LOG_ENTRIES = "max_log_entries"
        private const val KEY_AUTO_DELETE_FORWARDED = "auto_delete_forwarded_days"
        private const val KEY_DEFAULT_RETRY_COUNT = "default_retry_count"
        private const val KEY_DEFAULT_RETRY_DELAY = "default_retry_delay_sec"

        const val DEFAULT_HTTP_TIMEOUT_SEC = 15
        const val DEFAULT_LOG_RETENTION_DAYS = 30
        const val DEFAULT_KEEP_ONLY_FAILED_LOGS = true
        const val DEFAULT_MAX_LOG_ENTRIES = 1000
        const val DEFAULT_AUTO_DELETE_FORWARDED_DAYS = 0
        const val DEFAULT_RETRY_COUNT = 3
        const val DEFAULT_RETRY_DELAY_SEC = 5
    }
}
