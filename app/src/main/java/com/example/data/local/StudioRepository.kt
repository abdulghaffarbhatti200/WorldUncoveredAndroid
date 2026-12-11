package com.example.data.local

import kotlinx.coroutines.flow.Flow

class StudioRepository(
    private val projectDao: StudioProjectDao,
    private val chatDao: ChatMessageDao,
    private val videoDao: VideoProjectDao
) {
    val allProjects: Flow<List<StudioProjectEntity>> = projectDao.getAllProjects()
    val recentProjects: Flow<List<StudioProjectEntity>> = projectDao.getRecentProjects(12)
    val chatMessages: Flow<List<ChatMessageEntity>> = chatDao.getAllMessages()
    val allVideoProjects: Flow<List<VideoProjectEntity>> = videoDao.getAllVideoProjects()

    fun projectsForTool(toolId: String): Flow<List<StudioProjectEntity>> =
        projectDao.getProjectsForTool(toolId)

    suspend fun saveProject(project: StudioProjectEntity): Long =
        projectDao.insertProject(project)

    suspend fun togglePin(id: Long, currentlyPinned: Boolean) =
        projectDao.setPinned(id, !currentlyPinned)

    suspend fun deleteProject(id: Long) =
        projectDao.deleteProjectById(id)

    suspend fun clearAllProjects() =
        projectDao.deleteAllProjects()

    suspend fun appendChatMessage(message: ChatMessageEntity): Long =
        chatDao.insertMessage(message)

    suspend fun clearChat() =
        chatDao.clearAllMessages()

    // Video Production Persistence
    fun observeVideoProject(id: Long): Flow<VideoProjectEntity?> =
        videoDao.observeVideoProject(id)

    suspend fun getVideoProject(id: Long): VideoProjectEntity? =
        videoDao.getVideoProject(id)

    fun observeScenes(projectId: Long): Flow<List<VideoSceneEntity>> =
        videoDao.observeScenesForProject(projectId)

    suspend fun getScenes(projectId: Long): List<VideoSceneEntity> =
        videoDao.getScenesForProject(projectId)

    suspend fun saveVideoProject(project: VideoProjectEntity): Long =
        videoDao.insertVideoProject(project)

    suspend fun updateVideoProject(project: VideoProjectEntity) =
        videoDao.updateVideoProject(project.copy(updatedAt = System.currentTimeMillis()))

    suspend fun replaceScenes(projectId: Long, scenes: List<VideoSceneEntity>) {
        videoDao.deleteScenesForProject(projectId)
        videoDao.insertScenes(scenes)
    }

    suspend fun updateScene(scene: VideoSceneEntity) =
        videoDao.updateScene(scene)

    suspend fun deleteVideoProject(projectId: Long) {
        videoDao.deleteScenesForProject(projectId)
        videoDao.deleteVideoProject(projectId)
    }
}
