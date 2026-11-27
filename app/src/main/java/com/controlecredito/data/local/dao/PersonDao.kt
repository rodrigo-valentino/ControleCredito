package com.controlecredito.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.controlecredito.data.local.entity.PersonEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PersonDao {
    @Query("SELECT * FROM persons ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<PersonEntity>>

    @Query("SELECT * FROM persons WHERE id = :id")
    suspend fun getById(id: Long): PersonEntity?

    @Query("SELECT COUNT(*) FROM loans WHERE personId = :personId")
    suspend fun countLoans(personId: Long): Int

    @Query("SELECT DISTINCT personId FROM loans")
    fun observePersonIdsWithLoans(): Flow<List<Long>>

    @Query("UPDATE persons SET isActive = :isActive WHERE id = :id")
    suspend fun setActive(id: Long, isActive: Boolean)

    @Query("DELETE FROM persons WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Insert
    suspend fun insert(person: PersonEntity): Long

    @Update
    suspend fun update(person: PersonEntity)
}
