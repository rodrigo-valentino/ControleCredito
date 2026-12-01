package com.controlecredito.domain.repository

import com.controlecredito.domain.model.Person
import com.controlecredito.domain.model.PersonSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

const val PERSON_DELETE_BLOCKED_MESSAGE =
    "Este cliente possui histórico financeiro vinculado e não pode ser excluído. " +
        "Você pode inativá-lo para impedir novos empréstimos, mantendo todo o histórico preservado."

sealed interface DeletePersonResult {
    data object Deleted : DeletePersonResult
    data class BlockedHasLoans(val message: String = PERSON_DELETE_BLOCKED_MESSAGE) : DeletePersonResult
    data object NotFound : DeletePersonResult
}

interface PersonRepository {
    fun observeAll(): Flow<List<Person>>
    fun observeSummaries(): Flow<List<PersonSummary>> =
        observeAll().map { list -> list.map { PersonSummary(it) } }
    fun observePersonIdsWithLoans(): Flow<Set<Long>>
    suspend fun getById(id: Long): Person?
    suspend fun hasLoans(personId: Long): Boolean
    suspend fun save(person: Person): Long
    suspend fun delete(personId: Long): DeletePersonResult
    suspend fun setActive(personId: Long, isActive: Boolean): Boolean
}
