package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey val id: String,
    val title: String,
    val kind: String, // "PHOTO" | "VIDEO"
    val sourceUri: String,
    val sampleDrawableName: String?,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val isAutosaveDirty: Boolean,
    val stateJson: String,
    val formatTag: String
)

@Entity(tableName = "custom_presets")
data class CustomPresetEntity(
    @PrimaryKey val id: String,
    val name: String,
    val category: String,
    val stateJson: String,
    val createdAtMs: Long
)

@Entity(tableName = "export_logs")
data class ExportLogEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val projectTitle: String,
    val formatLabel: String,
    val sizeBytes: Long,
    val outputPath: String,
    val exportedAtMs: Long
)
