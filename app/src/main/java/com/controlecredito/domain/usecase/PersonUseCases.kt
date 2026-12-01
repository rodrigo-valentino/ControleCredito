package com.controlecredito.domain.usecase

import com.controlecredito.domain.model.Person
import com.controlecredito.domain.repository.DeletePersonResult
import com.controlecredito.domain.repository.PersonRepository
import javax.inject.Inject

class ObservePersonsUseCase @Inject constructor(private val repo: PersonRepository) {
    operator fun invoke() = repo.observeAll()
}

class ObservePersonSummariesUseCase @Inject constructor(private val repo: PersonRepository) {
    operator fun invoke() = repo.observeSummaries()
}

class ObservePersonsWithLoansUseCase @Inject constructor(private val repo: PersonRepository) {
    operator fun invoke() = repo.observePersonIdsWithLoans()
}

class QuickCreatePersonUseCase @Inject constructor(private val repo: PersonRepository) {
    /** Cadastro rápido exigindo apenas nome ou apelido. Retorna o ID criado ou falha se vazio. */
    suspend operator fun invoke(nameOrNickname: String): Result<Long> {
        val clean = nameOrNickname.trim()
        if (clean.isBlank()) return Result.failure(IllegalArgumentException("Informe um nome ou apelido."))
        return Result.success(repo.save(Person(name = clean)))
    }
}

class SavePersonUseCase @Inject constructor(private val repo: PersonRepository) {
    /** Retorna false se o nome for inválido. */
    suspend operator fun invoke(person: Person): Boolean {
        if (person.name.isBlank()) return false
        repo.save(person)
        return true
    }
}

class DeletePersonUseCase @Inject constructor(private val repo: PersonRepository) {
    suspend operator fun invoke(personId: Long): DeletePersonResult = repo.delete(personId)
}

class SetPersonActiveUseCase @Inject constructor(private val repo: PersonRepository) {
    suspend operator fun invoke(personId: Long, isActive: Boolean): Boolean = repo.setActive(personId, isActive)
}
