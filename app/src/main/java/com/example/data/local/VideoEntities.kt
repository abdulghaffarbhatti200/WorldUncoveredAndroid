package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "video_projects")
data class VideoProjectEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val topicPrompt: String,
    val styleId: String,
    val aspectRatioId: String,
    val backendModelId: String,
    val backendServerMode: String,
    val backendUrl: String,
    val generationMode: String = "t2v",
    val targetDurationSec: Int = 300,
    val sceneDurationSec: Int = 10,
    val fullScript: String = "",
    val voiceoverUri: String = "",
    val musicUri: String = "",
    val musicVolume: Float = 0.22f,
    val subtitlesEnabled: Boolean = true,
    val finalMp4Path: String = "",
    val jobStatus: String = "draft",
    val lastError: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "video_scenes",
    indices = [Index(value = ["projectId"])]
)
data class VideoSceneEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val sceneIndex: Int,
    val startSec: Int,
    val endSec: Int,
    val narrationText: String,
    val subtitleText: String,
    val videoPrompt: String,
    val visualMood: String,
    val generationMode: String = "t2v",
    val clipDurationSec: Int = 0,
    val referenceImagePath: String = "",
    val clipLocalPath: String = "",
    val clipSource: String = "none",
    val status: String = "pending",
    val errorMessage: String = ""
)
