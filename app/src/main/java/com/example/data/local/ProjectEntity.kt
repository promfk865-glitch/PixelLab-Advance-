package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey val id: String,
    val title: String,
    val aspectRatioId: String,
    val previewPath: String?,
    val projectJson: String,
    val updatedAt: Long
)
