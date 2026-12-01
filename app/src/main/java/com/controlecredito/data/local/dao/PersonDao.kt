package com.controlecredito.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.controlecredito.data.local.entity.PersonEntity
import kotlinx.coroutines.flow.Flow

data class PersonSummaryRow(
    val id: Long,
    val name: String,
    val phone: String?,
    val cpf: String?,
    val notes: String?,
    val isActive: Boolean,
    val totalLoans: Int,
    val activeLoans: Int,
    val lastActivityAt: Long
)

@Dao
interface PersonDao {
    @Query("SELECT * FROM persons ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<PersonEntity>>

    @Query(
        """
        SELECT p.id AS id, p.name AS name, p.phone AS phone, p.cpf AS cpf, p.notes AS notes,
               p.isActive AS isActive,
               (SELECT COUNT(*) FROM loans l WHERE l.personId = p.id) AS totalLoans,
               (SELECT COUNT(*) FROM loans l WHERE l.personId = p.id AND l.status = 'ACTIVE') AS activeLoans,
               COALESCE((SELECT MAX(l.createdAt) FROM loans l WHERE l.personId = p.id), p.createdAt) AS lastActivityAt
        FROM persons p
        ORDER BY p.name COLLATE NOCASE
        """
    )
    fun observeSummaries(): Flow<List<PersonSummaryRow>>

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
