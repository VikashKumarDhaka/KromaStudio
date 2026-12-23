package com.example.data

import com.example.model.LookPreset
import com.example.model.PhotoEditState
import com.example.model.ProjectKind
import com.example.model.StudioProject
import com.example.model.VideoProjectState
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class StudioRepository(private val dao: StudioDao) {

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val photoAdapter = moshi.adapter(PhotoEditState::class.java)
    private val videoAdapter = moshi.adapter(VideoProjectState::class.java)

    val projects: Flow<List<StudioProject>> = dao.observeProjects().map { list ->
        list.map { it.toModel() }
    }

    val customPresets: Flow<List<LookPreset>> = dao.observePresets().map { list ->
        list.mapNotNull { entity ->
            val state = decodePhotoState(entity.stateJson) ?: return@mapNotNull null
            LookPreset(
                id = entity.id,
                name = entity.name,
                category = entity.category,
                accentColorHex = 0xFFE8A838,
                photoPatch = state,
                isCustom = true
            )
        }
    }

    val exportLogs: Flow<List<ExportLogEntity>> = dao.observeExportLogs()

    fun encodePhotoState(state: PhotoEditState): String = photoAdapter.toJson(state)

    fun decodePhotoState(json: String): PhotoEditState? {
        if (json.isBlank()) return null
        return try {
            photoAdapter.fromJson(json)
        } catch (_: Throwable) {
            null
        }
    }

    fun encodeVideoState(state: VideoProjectState): String = videoAdapter.toJson(state)

    fun decodeVideoState(json: String): VideoProjectState? {
        if (json.isBlank()) return null
        return try {
            videoAdapter.fromJson(json)
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun saveProject(project: StudioProject) {
        dao.upsertProject(project.toEntity())
    }

    suspend fun getProject(id: String): StudioProject? = dao.getProjectById(id)?.toModel()

    suspend fun deleteProject(id: String) = dao.deleteProjectById(id)

    suspend fun findCrashRecovery(): StudioProject? = dao.findCrashRecoveryProject()?.toModel()

    suspend fun clearRecoveryFlag(id: String) = dao.clearAutosaveDirty(id)

    suspend fun saveCustomPreset(name: String, state: PhotoEditState) {
        val cleanName = name.trim().take(28).ifBlank { "My Look" }
        val id = "custom_${System.currentTimeMillis()}"
        dao.upsertPreset(
            CustomPresetEntity(
                id = id,
                name = cleanName,
                category = "Custom",
                stateJson = encodePhotoState(state),
                createdAtMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteCustomPreset(id: String) = dao.deletePresetById(id)

    suspend fun recordExport(
        projectId: String,
        projectTitle: String,
        formatLabel: String,
        sizeBytes: Long,
        outputPath: String
    ) {
        dao.insertExportLog(
            ExportLogEntity(
                id = "exp_${System.currentTimeMillis()}",
                projectId = projectId,
                projectTitle = projectTitle,
                formatLabel = formatLabel,
                sizeBytes = sizeBytes,
                outputPath = outputPath,
                exportedAtMs = System.currentTimeMillis()
            )
        )
    }

    private fun ProjectEntity.toModel() = StudioProject(
        id = id,
        title = title,
        kind = if (kind == "VIDEO") ProjectKind.VIDEO else ProjectKind.PHOTO,
        sourceUri = sourceUri,
        sampleDrawableName = sampleDrawableName,
        createdAtMs = createdAtMs,
        updatedAtMs = updatedAtMs,
        isAutosaveDirty = isAutosaveDirty,
        stateJson = stateJson,
        formatTag = formatTag
    )

    private fun StudioProject.toEntity() = ProjectEntity(
        id = id,
        title = title,
        kind = kind.name,
        sourceUri = sourceUri,
        sampleDrawableName = sampleDrawableName,
        createdAtMs = createdAtMs,
        updatedAtMs = updatedAtMs,
        isAutosaveDirty = isAutosaveDirty,
        stateJson = stateJson,
        formatTag = formatTag
    )
}
