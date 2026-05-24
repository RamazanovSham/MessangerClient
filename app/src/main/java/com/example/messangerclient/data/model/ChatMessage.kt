package com.example.messangerclient.data.model

data class ChatMessage(
    val sender: String,
    val receiver: String,
    val text: String,
    val timestamp: Long,
)
