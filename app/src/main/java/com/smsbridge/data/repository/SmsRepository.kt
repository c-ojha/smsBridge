package com.smsbridge.data.repository

import com.smsbridge.data.db.dao.DeliveryLogDao
import com.smsbridge.data.db.dao.MessageDao
import com.smsbridge.data.db.entity.DeliveryLogEntity
import com.smsbridge.data.db.entity.MessageEntity
import kotlinx.coroutines.flow.Flow

class SmsRepository(
    private val messageDao: MessageDao,
    private val deliveryLogDao: DeliveryLogDao
) {
    fun observeThreads(): Flow<List<MessageEntity>> = messageDao.observeThreads()

    fun observeConversation(address: String): Flow<List<MessageEntity>> =
        messageDao.observeConversation(address)

    fun observeUnreadCount(): Flow<Int> = messageDao.observeUnreadCount()

    fun observeDeliveryLogs(): Flow<List<DeliveryLogEntity>> = deliveryLogDao.observeRecent()

    fun observeLogsByWebhook(webhookId: Long): Flow<List<DeliveryLogEntity>> =
        deliveryLogDao.observeByWebhook(webhookId)

    suspend fun insertMessage(message: MessageEntity): Long = messageDao.insert(message)

    suspend fun markRead(address: String) = messageDao.markConversationRead(address)

    suspend fun deleteConversation(address: String) = messageDao.deleteConversation(address)

    suspend fun deleteMessage(id: Long) = messageDao.deleteById(id)

    suspend fun deleteAllMessages() = messageDao.deleteAll()

    suspend fun insertLog(log: DeliveryLogEntity): Long = deliveryLogDao.insert(log)

    suspend fun updateLog(log: DeliveryLogEntity) = deliveryLogDao.update(log)

    suspend fun getPendingLogs(): List<DeliveryLogEntity> = deliveryLogDao.getPending()

    /** Messages saved before [before] whose webhook dispatch never finished. */
    suspend fun getInterruptedDispatches(before: Long): List<MessageEntity> =
        messageDao.getDispatchPending(before)

    suspend fun clearDispatchPending(messageId: Long) = messageDao.clearDispatchPending(messageId)

    suspend fun markForwarded(messageId: Long) =
        messageDao.markForwarded(messageId, System.currentTimeMillis())

    /** Deletes messages that were successfully forwarded more than [keepDays] days ago. */
    suspend fun pruneForwardedMessages(keepDays: Int): Int {
        val cutoff = System.currentTimeMillis() - (keepDays * 24 * 60 * 60 * 1000L)
        return messageDao.deleteForwardedOlderThan(cutoff)
    }

    suspend fun deleteLog(id: Long) = deliveryLogDao.deleteById(id)

    suspend fun deleteAllLogs() = deliveryLogDao.deleteAll()

    suspend fun deleteSuccessfulLogs() = deliveryLogDao.deleteSuccessful()

    suspend fun trimLogs(keep: Int) = deliveryLogDao.trimToNewest(keep)

    suspend fun pruneOldLogs(keepDays: Int = 30) {
        val cutoff = System.currentTimeMillis() - (keepDays * 24 * 60 * 60 * 1000L)
        deliveryLogDao.pruneOlderThan(cutoff)
    }
}
