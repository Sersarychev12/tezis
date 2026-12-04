package com.sersarychev.memoai.data

import java.util.UUID

data class Provider(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "DeepSeek",
    val baseUrl: String = "https://api.deepseek.com/v1",
    val model: String = "deepseek-chat",
    val apiKey: String = ""
)

data class ChatMessage(
    val id: Long = 0L,
    val role: String,
    val content: String,
    val createdAt: Long = System.currentTimeMillis()
)

data class Note(
    val id: Long = 0L,
    val title: String,
    val body: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class Reminder(
    val id: Long = 0L,
    val text: String,
    val triggerAt: Long,
    val done: Boolean = false
)
