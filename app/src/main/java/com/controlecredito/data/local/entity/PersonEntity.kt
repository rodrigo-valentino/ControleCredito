package com.controlecredito.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "persons")
data class PersonEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val phone: String?,
    val cpf: String?,
    val notes: String?,
    val createdAt: Long,
    @ColumnInfo(defaultValue = "1") val isActive: Boolean = true
)
