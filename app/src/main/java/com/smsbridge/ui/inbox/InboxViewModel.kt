package com.smsbridge.ui.inbox

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.asLiveData
import androidx.lifecycle.viewModelScope
import com.smsbridge.SMSBridgeApp
import com.smsbridge.data.repository.SmsRepository
import kotlinx.coroutines.launch

class InboxViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = SmsRepository(
        (app as SMSBridgeApp).database.messageDao(),
        app.database.deliveryLogDao()
    )
    val threads = repo.observeThreads().asLiveData()
    val unreadCount = repo.observeUnreadCount().asLiveData()

    fun deleteConversation(address: String) = viewModelScope.launch {
        repo.deleteConversation(address)
    }

    fun deleteAll() = viewModelScope.launch {
        repo.deleteAllMessages()
    }
}
