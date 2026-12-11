package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface VideoProjectDao {
    @Query("SELECT * FROM video_projects ORDER BY updatedAt DESC")
    fun getAllVideoProjects(): Flow<List<VideoProjectEntity>>

    @Query("SELECT * FROM video_projects WHERE id = :id LIMIT 1")
    fun observeVideoProject(id: Long): Flow<VideoProjectEntity?>

    @Query("SELECT * FROM video_projects WHERE id = :id LIMIT 1")
    suspend fun getVideoProject(id: Long): VideoProjectEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVideoProject(project: VideoProjectEntity): Long

    @Update
    suspend fun updateVideoProject(project: VideoProjectEntity)

    @Query("DELETE FROM video_projects WHERE id = :id")
    suspend fun deleteVideoProject(id: Long)

    @Query("SELECT * FROM video_scenes WHERE projectId = :projectId ORDER BY sceneIndex ASC")
    fun observeScenesForProject(projectId: Long): Flow<List<VideoSceneEntity>>

    @Query("SELECT * FROM video_scenes WHERE projectId = :projectId ORDER BY sceneIndex ASC")
    suspend fun getScenesForProject(projectId: Long): List<VideoSceneEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertScenes(scenes: List<VideoSceneEntity>)

    @Update
    suspend fun updateScene(scene: VideoSceneEntity)

    @Query("DELETE FROM video_scenes WHERE projectId = :projectId")
    suspend fun deleteScenesForProject(projectId: Long)
}
