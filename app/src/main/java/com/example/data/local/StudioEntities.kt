package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "studio_projects")
data class StudioProjectEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val toolId: String,
    val title: String,
    val inputSummary: String,
    val primaryInput: String,
    val secondaryInput: String,
    val optionA: String,
    val optionB: String,
    val optionC: String,
    val outputContent: String,
    val modelUsed: String,
    val isPinned: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val role: String, // "user" or "model"
    val content: String,
    val persona: String,
    val modelUsed: String = "",
    val createdAt: Long = System.currentTimeMillis()
)
