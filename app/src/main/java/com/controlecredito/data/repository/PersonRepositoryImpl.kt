package com.controlecredito.data.repository

import androidx.room.withTransaction
import com.controlecredito.core.database.AppDatabase
import com.controlecredito.data.local.dao.AuditLogDao
import com.controlecredito.data.local.dao.PersonDao
import com.controlecredito.data.local.entity.AuditLogEntity
import com.controlecredito.data.local.entity.PersonEntity
import com.controlecredito.domain.finance.PersonAudit
import com.controlecredito.domain.model.Person
import com.controlecredito.domain.model.PersonSummary
import com.controlecredito.domain.repository.DeletePersonResult
import com.controlecredito.domain.repository.PersonRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

class PersonRepositoryImpl @Inject constructor(
    private val db: AppDatabase,
    private val dao: PersonDao,
    private val auditDao: AuditLogDao
) : PersonRepository {

    override fun observeAll(): Flow<List<Person>> =
        dao.observeAll().map { list -> list.map { it.toDomain() } }

    override fun observeSummaries(): Flow<List<PersonSummary>> =
        dao.observeSummaries().map { rows ->
            rows.map { r ->
                PersonSummary(
                    person = Person(r.id, r.name, r.phone, r.cpf, r.notes, r.isActive),
                    totalLoans = r.totalLoans,
                    activeLoans = r.activeLoans,
                    lastActivityAt = r.lastActivityAt
                )
            }
        }

    override fun observePersonIdsWithLoans(): Flow<Set<Long>> =
        dao.observePersonIdsWithLoans().map { it.toSet() }

    override suspend fun getById(id: Long): Person? = dao.getById(id)?.toDomain()

    override suspend fun hasLoans(personId: Long): Boolean = dao.countLoans(personId) > 0

    /** Salva e audita (oldValue/newValue) na mesma transação. */
    override suspend fun save(person: Person): Long = db.withTransaction {
        val now = System.currentTimeMillis()
        val clean = person.normalized()
        if (person.id == 0L) {
            val id = dao.insert(clean.toEntity(createdAt = now))
            log(id, "CREATE", null, PersonAudit.snapshot(clean), now)
            id
        } else {
            val existing = dao.getById(person.id)
            val preserved = if (existing != null) clean.copy(isActive = existing.isActive) else clean
            dao.update(preserved.toEntity(createdAt = existing?.createdAt ?: now))
            val old = existing?.toDomain()?.let { PersonAudit.snapshot(it) }
            val new = PersonAudit.snapshot(preserved)
            if (old != new) log(person.id, "UPDATE", old, new, now)
            person.id
        }
    }

    /**
     * Exclui definitivamente apenas quando não há nenhum empréstimo vinculado.
     * Registra a exclusão e preserva toda a auditoria histórica (personId passa a NULL via FK SET NULL).
     */
    override suspend fun delete(personId: Long): DeletePersonResult = db.withTransaction {
        val existing = dao.getById(personId) ?: return@withTransaction DeletePersonResult.NotFound
        if (dao.countLoans(personId) > 0) {
            return@withTransaction DeletePersonResult.BlockedHasLoans()
        }
        val now = System.currentTimeMillis()
        log(personId, "PERSON_DELETE", PersonAudit.snapshot(existing.toDomain()), null, now)
        dao.deleteById(personId)
        DeletePersonResult.Deleted
    }

    /** Inativa ou reativa o cliente na mesma transação, preservando todo o histórico financeiro. */
    override suspend fun setActive(personId: Long, isActive: Boolean): Boolean = db.withTransaction {
        val existing = dao.getById(personId) ?: return@withTransaction false
        if (existing.isActive == isActive) return@withTransaction true
        val now = System.currentTimeMillis()
        dao.setActive(personId, isActive)
        val oldDomain = existing.toDomain()
        val newDomain = oldDomain.copy(isActive = isActive)
        val op = if (isActive) "PERSON_REACTIVATE" else "PERSON_INACTIVATE"
        log(personId, op, PersonAudit.snapshot(oldDomain), PersonAudit.snapshot(newDomain), now)
        true
    }

    private suspend fun log(personId: Long?, op: String, old: String?, new: String?, at: Long, entityId: Long = personId ?: 0L) {
        auditDao.insert(
            AuditLogEntity(
                loanId = null, personId = personId, entityType = "PERSON", entityId = entityId,
                operation = op, oldValue = old, newValue = new, createdAt = at
            )
        )
    }
}

private fun PersonEntity.toDomain() = Person(id, name, phone, cpf, notes, isActive)

private fun Person.normalized() = copy(
    name = name.trim(),
    phone = phone?.trim()?.ifBlank { null },
    cpf = cpf?.trim()?.ifBlank { null },
    notes = notes?.trim()?.ifBlank { null }
)

private fun Person.toEntity(createdAt: Long) = PersonEntity(id, name, phone, cpf, notes, createdAt, isActive)
