package com.smsbridge.data.repository

import com.smsbridge.data.db.dao.*
import com.smsbridge.data.db.entity.*
import com.smsbridge.util.SecureStorage
import com.smsbridge.util.WebhookShareCodec
import kotlinx.coroutines.flow.Flow

class WebhookRepository(
    private val webhookDao: WebhookDao,
    private val filterRuleDao: FilterRuleDao,
    private val headerDao: WebhookHeaderDao,
    private val secureStorage: SecureStorage
) {
    fun observeAll(): Flow<List<WebhookEntity>> = webhookDao.observeAll()

    suspend fun getById(id: Long): WebhookEntity? = webhookDao.getById(id)

    suspend fun getEnabledWebhooks(): List<WebhookEntity> = webhookDao.getEnabledWebhooks()

    fun observeFilters(webhookId: Long): Flow<List<FilterRuleEntity>> =
        filterRuleDao.observeByWebhook(webhookId)

    suspend fun getFilters(webhookId: Long): List<FilterRuleEntity> =
        filterRuleDao.getByWebhook(webhookId)

    fun observeHeaders(webhookId: Long): Flow<List<WebhookHeaderEntity>> =
        headerDao.observeByWebhook(webhookId)

    suspend fun getHeaders(webhookId: Long): List<WebhookHeaderEntity> =
        headerDao.getByWebhook(webhookId)

    /** Returns decrypted header value for use in HTTP requests */
    fun decryptHeaderValue(encryptedValue: String): String =
        secureStorage.decrypt(encryptedValue)

    suspend fun saveWebhook(webhook: WebhookEntity): Long =
        webhookDao.insert(webhook)

    suspend fun updateWebhook(webhook: WebhookEntity) =
        webhookDao.update(webhook)

    suspend fun deleteWebhook(webhook: WebhookEntity) =
        webhookDao.delete(webhook)

    suspend fun setEnabled(id: Long, enabled: Boolean) =
        webhookDao.setEnabled(id, enabled)

    suspend fun saveFilter(rule: FilterRuleEntity): Long =
        filterRuleDao.insert(rule)

    suspend fun deleteFilter(rule: FilterRuleEntity) =
        filterRuleDao.delete(rule)

    suspend fun deleteAllFilters(webhookId: Long) =
        filterRuleDao.deleteByWebhook(webhookId)

    suspend fun saveHeader(header: WebhookHeaderEntity): Long =
        headerDao.insert(header)

    suspend fun deleteHeader(header: WebhookHeaderEntity) =
        headerDao.delete(header)

    suspend fun deleteAllHeaders(webhookId: Long) =
        headerDao.deleteByWebhook(webhookId)

    /**
     * Builds a shareable JSON payload (for a QR code) containing the webhook, its filters,
     * and its headers with values decrypted to plaintext. Returns null if the webhook is gone.
     */
    suspend fun buildExportJson(webhookId: Long): String? {
        val webhook = webhookDao.getById(webhookId) ?: return null
        val filters = filterRuleDao.getByWebhook(webhookId)
        val headers = headerDao.getByWebhook(webhookId).map {
            WebhookShareCodec.Header(it.key, secureStorage.decrypt(it.encryptedValue), it.isSecret)
        }
        return WebhookShareCodec.encode(webhook, filters, headers)
    }

    /**
     * Parses a shared JSON payload and inserts it as a brand-new webhook (with filters and
     * re-encrypted headers). Returns the new webhook id.
     * @throws IllegalArgumentException if the payload is invalid.
     */
    suspend fun importFromJson(json: String): Long {
        val parsed = WebhookShareCodec.decode(json)
        val newId = webhookDao.insert(parsed.webhook.copy(id = 0))
        parsed.filters.forEach { filterRuleDao.insert(it.copy(id = 0, webhookId = newId)) }
        parsed.headers.forEach { h ->
            headerDao.insert(
                WebhookHeaderEntity(
                    webhookId = newId,
                    key = h.key,
                    encryptedValue = secureStorage.encrypt(h.value),
                    isSecret = h.isSecret
                )
            )
        }
        return newId
    }

    /** Encrypts and saves a header. Returns the saved entity with encrypted value. */
    suspend fun saveHeaderWithEncryption(
        webhookId: Long,
        key: String,
        rawValue: String,
        isSecret: Boolean
    ): Long {
        val encrypted = secureStorage.encrypt(rawValue)
        return headerDao.insert(WebhookHeaderEntity(webhookId = webhookId, key = key, encryptedValue = encrypted, isSecret = isSecret))
    }
}
