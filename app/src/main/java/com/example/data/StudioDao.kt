package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface StudioDao {
    @Query("SELECT * FROM projects ORDER BY updatedAtMs DESC")
    fun observeProjects(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE id = :id LIMIT 1")
    suspend fun getProjectById(id: String): ProjectEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProject(project: ProjectEntity)

    @Query("DELETE FROM projects WHERE id = :id")
    suspend fun deleteProjectById(id: String)

    @Query("SELECT * FROM projects WHERE isAutosaveDirty = 1 ORDER BY updatedAtMs DESC LIMIT 1")
    suspend fun findCrashRecoveryProject(): ProjectEntity?

    @Query("UPDATE projects SET isAutosaveDirty = 0 WHERE id = :id")
    suspend fun clearAutosaveDirty(id: String)

    @Query("SELECT * FROM custom_presets ORDER BY createdAtMs DESC")
    fun observePresets(): Flow<List<CustomPresetEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPreset(preset: CustomPresetEntity)

    @Query("DELETE FROM custom_presets WHERE id = :id")
    suspend fun deletePresetById(id: String)

    @Query("SELECT * FROM export_logs ORDER BY exportedAtMs DESC LIMIT 40")
    fun observeExportLogs(): Flow<List<ExportLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExportLog(log: ExportLogEntity)
}
