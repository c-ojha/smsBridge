package com.smsbridge.ui.webhook

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.asLiveData
import androidx.lifecycle.viewModelScope
import com.smsbridge.SMSBridgeApp
import com.smsbridge.data.db.entity.WebhookEntity
import com.smsbridge.data.repository.WebhookRepository
import com.smsbridge.util.SecureStorage
import kotlinx.coroutines.launch

class WebhookListViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = WebhookRepository(
        (app as SMSBridgeApp).database.webhookDao(),
        app.database.filterRuleDao(),
        app.database.webhookHeaderDao(),
        SecureStorage(app)
    )

    val webhooks = repo.observeAll().asLiveData()

    /** Emits (webhookName, json) ready to render as a QR; null when build failed. */
    val exportResult = MutableLiveData<ExportPayload?>()

    /** Emits the outcome of an import attempt for the fragment to surface. */
    val importResult = MutableLiveData<ImportOutcome?>()

    data class ExportPayload(val name: String, val json: String)

    sealed class ImportOutcome {
        data class Success(val name: String) : ImportOutcome()
        data class Error(val message: String) : ImportOutcome()
    }

    fun toggleEnabled(webhook: WebhookEntity, enabled: Boolean) = viewModelScope.launch {
        repo.setEnabled(webhook.id, enabled)
    }

    fun delete(webhook: WebhookEntity) = viewModelScope.launch {
        repo.deleteWebhook(webhook)
    }

    fun requestExport(webhook: WebhookEntity) = viewModelScope.launch {
        val json = repo.buildExportJson(webhook.id)
        exportResult.value = json?.let { ExportPayload(webhook.name, it) }
    }

    fun import(json: String) = viewModelScope.launch {
        importResult.value = try {
            val id = repo.importFromJson(json)
            val name = repo.getById(id)?.name ?: "Webhook"
            ImportOutcome.Success(name)
        } catch (e: Exception) {
            ImportOutcome.Error(e.message ?: "Invalid QR")
        }
    }
}
