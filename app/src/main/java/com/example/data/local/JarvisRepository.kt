package com.example.data.local

import kotlinx.coroutines.flow.Flow

class JarvisRepository(
    private val chatDao: ChatMessageDao,
    private val reminderDao: ReminderDao
) {
    val messages: Flow<List<ChatMessageEntity>> = chatDao.observeAll()
    val reminders: Flow<List<ReminderEntity>> = reminderDao.observeAll()

    suspend fun addMessage(role: String, text: String, commandBadge: String? = null): Long {
        return chatDao.insert(
            ChatMessageEntity(
                role = role,
                text = text.trim(),
                commandBadge = commandBadge
            )
        )
    }

    suspend fun getRecentMessages(limit: Int = 16): List<ChatMessageEntity> {
        return chatDao.getRecent(limit).reversed()
    }

    suspend fun clearHistory() {
        chatDao.clearAll()
    }

    suspend fun addReminder(title: String, note: String = "", triggerAtMillis: Long? = null): Long {
        return reminderDao.insert(
            ReminderEntity(
                title = title.trim(),
                note = note.trim(),
                triggerAtMillis = triggerAtMillis
            )
        )
    }

    suspend fun toggleReminder(reminder: ReminderEntity) {
        reminderDao.update(reminder.copy(isCompleted = !reminder.isCompleted))
    }

    suspend fun deleteReminder(id: Long) {
        reminderDao.deleteById(id)
    }
}
