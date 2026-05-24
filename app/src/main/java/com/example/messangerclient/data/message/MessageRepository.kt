package com.example.messangerclient.data.message

import com.example.messangerclient.data.model.ChatMessage

interface MessageRepository {
    suspend fun conversation(firstLogin: String, secondLogin: String): List<ChatMessage>
    suspend fun send(sender: String, receiver: String, text: String): ChatMessage
}
