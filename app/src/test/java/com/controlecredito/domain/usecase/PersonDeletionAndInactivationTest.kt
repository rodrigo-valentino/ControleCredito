package com.controlecredito.domain.usecase

import com.controlecredito.domain.audit.AuditCategory
import com.controlecredito.domain.audit.AuditHistory
import com.controlecredito.domain.audit.AuditRaw
import com.controlecredito.domain.finance.FakeLedgerStore
import com.controlecredito.domain.finance.InterestTerms
import com.controlecredito.domain.finance.LoanCreator
import com.controlecredito.domain.finance.LoanValidator
import com.controlecredito.domain.finance.PaymentProcessor
import com.controlecredito.domain.finance.PersonAudit
import com.controlecredito.domain.model.InterestType
import com.controlecredito.domain.model.LoanDueItem
import com.controlecredito.domain.model.LoanStatus
import com.controlecredito.domain.model.LoanSummary
import com.controlecredito.domain.model.NewLoan
import com.controlecredito.domain.model.PaymentStatus
import com.controlecredito.domain.model.Person
import com.controlecredito.domain.repository.DeletePersonResult
import com.controlecredito.domain.repository.LoanRepository
import com.controlecredito.domain.repository.PERSON_DELETE_BLOCKED_MESSAGE
import com.controlecredito.domain.repository.PersonRepository
import com.controlecredito.feature.persons.PersonsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

/**
 * Repositório em memória que espelha fielmente as regras de integridade do banco:
 *  - FK RESTRICT em loans(personId)
 *  - FK ON DELETE SET NULL em audit_logs(personId) preservando IDs, operações e snapshots.
 */
private class FakePersonAndLoanEnv {
    data class StoredLoan(val id: Long, val personId: Long, val principalCents: Long, var status: String)
    data class StoredAudit(
        val id: Long,
        val loanId: Long?,
        var personId: Long?,
        val entityType: String,
        val entityId: Long,
        val operation: String,
        val oldValue: String?,
        val newValue: String?,
        val createdAt: Long
    )

    private var personSeq = 0L
    private var loanSeq = 0L
    private var auditSeq = 0L
    private var clock = 100L

    private val personsState = MutableStateFlow<List<Person>>(emptyList())
    private val loansState = MutableStateFlow<List<StoredLoan>>(emptyList())
    val audits = mutableListOf<StoredAudit>()
    val ledger = FakeLedgerStore()

    val personRepository = object : PersonRepository {
        override fun observeAll(): Flow<List<Person>> = personsState

        override fun observePersonIdsWithLoans(): Flow<Set<Long>> =
            loansState.map { list -> list.map { it.personId }.toSet() }

        override suspend fun getById(id: Long): Person? = personsState.value.firstOrNull { it.id == id }

        override suspend fun hasLoans(personId: Long): Boolean = loansState.value.any { it.personId == personId }

        override suspend fun save(person: Person): Long {
            val now = ++clock
            return if (person.id == 0L) {
                val created = person.copy(id = ++personSeq, name = person.name.trim())
                personsState.value = personsState.value + created
                audits += StoredAudit(++auditSeq, null, created.id, "PERSON", created.id, "CREATE", null, PersonAudit.snapshot(created), now)
                created.id
            } else {
                val existing = getById(person.id)!!
                val updated = person.copy(name = person.name.trim(), isActive = existing.isActive)
                personsState.value = personsState.value.map { if (it.id == person.id) updated else it }
                val oldSnap = PersonAudit.snapshot(existing)
                val newSnap = PersonAudit.snapshot(updated)
                if (oldSnap != newSnap) {
                    audits += StoredAudit(++auditSeq, null, person.id, "PERSON", person.id, "UPDATE", oldSnap, newSnap, now)
                }
                person.id
            }
        }

        override suspend fun delete(personId: Long): DeletePersonResult {
            val existing = getById(personId) ?: return DeletePersonResult.NotFound
            if (hasLoans(personId)) {
                return DeletePersonResult.BlockedHasLoans()
            }
            val now = ++clock
            audits += StoredAudit(++auditSeq, null, personId, "PERSON", personId, "PERSON_DELETE", PersonAudit.snapshot(existing), null, now)
            // FK ON DELETE SET NULL em audit_logs(personId): desvincula personId mantendo registros intactos
            audits.filter { it.personId == personId }.forEach { it.personId = null }
            personsState.value = personsState.value.filterNot { it.id == personId }
            return DeletePersonResult.Deleted
        }

        override suspend fun setActive(personId: Long, isActive: Boolean): Boolean {
            val existing = getById(personId) ?: return false
            if (existing.isActive == isActive) return true
            val updated = existing.copy(isActive = isActive)
            personsState.value = personsState.value.map { if (it.id == personId) updated else it }
            if (isActive) ledger.inactivePersons.remove(personId) else ledger.inactivePersons.add(personId)
            val op = if (isActive) "PERSON_REACTIVATE" else "PERSON_INACTIVATE"
            audits += StoredAudit(++auditSeq, null, personId, "PERSON", personId, op, PersonAudit.snapshot(existing), PersonAudit.snapshot(updated), ++clock)
            return true
        }
    }

    val loanRepository = object : LoanRepository {
        override fun observeSummaries(): Flow<List<LoanSummary>> = MutableStateFlow(emptyList())
        override fun observeDueSchedule(loanId: Long): Flow<List<LoanDueItem>> = MutableStateFlow(emptyList())
        override suspend fun create(loan: NewLoan): Long {
            val id = LoanCreator(ledger) { ++clock }.create(loan)
            val stored = StoredLoan(++loanSeq, loan.personId, loan.principalCents, LoanStatus.ACTIVE)
            loansState.value = loansState.value + stored
            return id
        }
    }

    fun addLoanWithStatus(personId: Long, status: String, principalCents: Long = 100_000L): Long {
        val stored = StoredLoan(++loanSeq, personId, principalCents, status)
        loansState.value = loansState.value + stored
        return stored.id
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class PersonDeletionAndInactivationTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val fixedTerms = InterestTerms(InterestType.FIXED, fixedCents = 10_000)

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun sampleLoan(personId: Long) = NewLoan(
        personId = personId,
        principalCents = 100_000,
        terms = fixedTerms,
        startDate = LocalDate.of(2026, 11, 1),
        firstDueDate = LocalDate.of(2026, 12, 1)
    )

    @Test
    fun `exclusao de cliente sem emprestimos remove apenas o cliente e preserva auditoria com personId nulo`() = runTest {
        val env = FakePersonAndLoanEnv()
        val save = SavePersonUseCase(env.personRepository)
        val delete = DeletePersonUseCase(env.personRepository)

        assertTrue(save(Person(name = "Cliente Sem Empréstimo", phone = "11999990000", cpf = "12345678901")))
        val outroId = env.personRepository.save(Person(name = "Outro Cliente"))
        val cliente = env.personRepository.observeAll().first().first { it.name == "Cliente Sem Empréstimo" }
        assertTrue(save(cliente.copy(phone = "11988887777")))

        val auditsAntes = env.audits.filter { it.entityId == cliente.id }.map { Triple(it.id, it.operation, it.newValue) }
        assertEquals(2, auditsAntes.size)

        val result = delete(cliente.id)
        assertEquals(DeletePersonResult.Deleted, result)
        assertNull(env.personRepository.getById(cliente.id))
        assertEquals("Outro Cliente", env.personRepository.getById(outroId)?.name)

        val auditsDepois = env.audits.filter { it.entityId == cliente.id }
        // Registros CREATE e UPDATE preservados integralmente (IDs, operações e snapshots) com personId = null
        assertEquals(auditsAntes, auditsDepois.take(2).map { Triple(it.id, it.operation, it.newValue) })
        assertTrue(auditsDepois.all { it.personId == null })
        assertEquals("PERSON_DELETE", auditsDepois.last().operation)
    }

    @Test
    fun `bloqueia exclusao de cliente com emprestimo ativo`() = runTest {
        val env = FakePersonAndLoanEnv()
        val personId = env.personRepository.save(Person(name = "Ana Ativo"))
        env.addLoanWithStatus(personId, LoanStatus.ACTIVE)

        val result = DeletePersonUseCase(env.personRepository).invoke(personId)
        assertTrue(result is DeletePersonResult.BlockedHasLoans)
        assertEquals(PERSON_DELETE_BLOCKED_MESSAGE, (result as DeletePersonResult.BlockedHasLoans).message)
        assertEquals("Ana Ativo", env.personRepository.getById(personId)?.name)
    }

    @Test
    fun `bloqueia exclusao de cliente com emprestimo quitado`() = runTest {
        val env = FakePersonAndLoanEnv()
        val personId = env.personRepository.save(Person(name = "Bruno Quitado"))
        env.addLoanWithStatus(personId, LoanStatus.PAID)

        val result = DeletePersonUseCase(env.personRepository).invoke(personId)
        assertTrue(result is DeletePersonResult.BlockedHasLoans)
        assertEquals(PERSON_DELETE_BLOCKED_MESSAGE, (result as DeletePersonResult.BlockedHasLoans).message)
        assertEquals("Bruno Quitado", env.personRepository.getById(personId)?.name)
    }

    @Test
    fun `bloqueia exclusao de cliente com emprestimo cancelado`() = runTest {
        val env = FakePersonAndLoanEnv()
        val personId = env.personRepository.save(Person(name = "Carla Cancelado"))
        env.addLoanWithStatus(personId, LoanStatus.CANCELED)

        val result = DeletePersonUseCase(env.personRepository).invoke(personId)
        assertTrue(result is DeletePersonResult.BlockedHasLoans)
        assertEquals(PERSON_DELETE_BLOCKED_MESSAGE, (result as DeletePersonResult.BlockedHasLoans).message)
        assertEquals("Carla Cancelado", env.personRepository.getById(personId)?.name)
    }

    @Test
    fun `inativacao preserva dados pagamentos e estornos bloqueia novos emprestimos e permite reativacao`() = runTest {
        val env = FakePersonAndLoanEnv()
        val createLoan = CreateLoanUseCase(env.loanRepository, env.personRepository)
        val setActive = SetPersonActiveUseCase(env.personRepository)
        val processor = PaymentProcessor(env.ledger) { 1_000L }

        val personId = env.personRepository.save(
            Person(name = "Daniela", phone = "11911112222", cpf = "98765432100", notes = "Cliente antiga")
        )
        val loanId = createLoan(sampleLoan(personId)).getOrThrow()

        // Registra pagamento de juros, pagamento de principal e um estorno
        processor.payInterest(loanId, 10_000)
        processor.payPrincipal(loanId, 25_000)
        processor.payPrincipal(loanId, 15_000)
        processor.reverseLastPayment(loanId)

        assertEquals(3, env.ledger.payments.size)
        assertEquals(2, env.ledger.payments.count { it.status == PaymentStatus.RECEIVED })
        assertEquals(1, env.ledger.payments.count { it.status == PaymentStatus.REVERSED })

        // Inativa cliente
        assertTrue(setActive(personId, false))
        val inativa = env.personRepository.getById(personId)!!
        assertFalse(inativa.isActive)
        assertEquals("Daniela", inativa.name)
        assertEquals("11911112222", inativa.phone)
        assertEquals("98765432100", inativa.cpf)
        assertEquals("Cliente antiga", inativa.notes)

        // Pagamentos, estornos e saldo de principal permanecem intactos
        assertEquals(3, env.ledger.payments.size)
        assertEquals(2, env.ledger.payments.count { it.status == PaymentStatus.RECEIVED })
        assertEquals(1, env.ledger.payments.count { it.status == PaymentStatus.REVERSED })
        assertEquals(75_000L, env.ledger.principalRemaining())

        // Impede criação de novos empréstimos para cliente inativo (UseCase e LoanCreator)
        val blockedResult = createLoan(sampleLoan(personId))
        assertTrue(blockedResult.isFailure)
        assertEquals(LoanValidator.INACTIVE_PERSON_MESSAGE, blockedResult.exceptionOrNull()?.message)

        val creatorBlocked = runCatching { LoanCreator(env.ledger) { 2_000L }.create(sampleLoan(personId)) }
        assertTrue(creatorBlocked.isFailure)
        assertEquals(LoanValidator.INACTIVE_PERSON_MESSAGE, creatorBlocked.exceptionOrNull()?.message)

        // Reativa cliente e permite criar novo empréstimo
        assertTrue(setActive(personId, true))
        assertTrue(env.personRepository.getById(personId)!!.isActive)

        val env2 = FakePersonAndLoanEnv()
        val reactivatedId = env2.personRepository.save(Person(name = "Daniela Reativada"))
        SetPersonActiveUseCase(env2.personRepository).invoke(reactivatedId, false)
        SetPersonActiveUseCase(env2.personRepository).invoke(reactivatedId, true)
        val newLoanResult = CreateLoanUseCase(env2.loanRepository, env2.personRepository).invoke(sampleLoan(reactivatedId))
        assertTrue(newLoanResult.isSuccess)
    }

    @Test
    fun `PersonsViewModel expoe situacao e permissoes corretas para a interface`() = runTest {
        val env = FakePersonAndLoanEnv()
        val semVinculoId = env.personRepository.save(Person(name = "Sem Vínculo"))
        val comVinculoId = env.personRepository.save(Person(name = "Com Vínculo"))
        env.addLoanWithStatus(comVinculoId, LoanStatus.PAID)

        val vm = PersonsViewModel(
            ObservePersonsUseCase(env.personRepository),
            ObservePersonsWithLoansUseCase(env.personRepository),
            SavePersonUseCase(env.personRepository),
            DeletePersonUseCase(env.personRepository),
            SetPersonActiveUseCase(env.personRepository)
        )
        val collectJob = backgroundScope.launch(dispatcher) { vm.items.collect {} }

        val inicial = vm.items.value.associateBy { it.person.id }
        val uiSemVinculo = inicial.getValue(semVinculoId)
        assertEquals("Ativo", uiSemVinculo.statusLabel)
        assertTrue(uiSemVinculo.canDelete)
        assertFalse(uiSemVinculo.canInactivate)
        assertFalse(uiSemVinculo.canReactivate)
        assertNull(uiSemVinculo.deleteBlockedReason)

        val uiComVinculo = inicial.getValue(comVinculoId)
        assertEquals("Ativo", uiComVinculo.statusLabel)
        assertFalse(uiComVinculo.canDelete)
        assertTrue(uiComVinculo.canInactivate)
        assertFalse(uiComVinculo.canReactivate)
        assertEquals(PERSON_DELETE_BLOCKED_MESSAGE, uiComVinculo.deleteBlockedReason)

        var inativou = false
        vm.inactivate(comVinculoId) { inativou = it }
        assertTrue(inativou)

        val uiInativo = vm.items.value.first { it.person.id == comVinculoId }
        assertEquals("Inativo", uiInativo.statusLabel)
        assertFalse(uiInativo.canDelete)
        assertFalse(uiInativo.canInactivate)
        assertTrue(uiInativo.canReactivate)

        collectJob.cancel()
    }

    @Test
    fun `AuditHistory classifica operacoes de inativacao reativacao e exclusao em Cadastro`() {
        val inact = AuditHistory.entry(AuditRaw(1, null, "PERSON", 1, "PERSON_INACTIVATE", """{"name":"Ana","isActive":true}""", """{"name":"Ana","isActive":false}""", 10))
        val react = AuditHistory.entry(AuditRaw(2, null, "PERSON", 1, "PERSON_REACTIVATE", """{"name":"Ana","isActive":false}""", """{"name":"Ana","isActive":true}""", 20))
        val del = AuditHistory.entry(AuditRaw(3, null, "PERSON", 1, "PERSON_DELETE", """{"name":"Ana","isActive":true}""", null, 30))

        assertEquals(AuditCategory.REGISTRATION, inact.category)
        assertEquals("Cliente inativado", inact.title)
        assertEquals(AuditCategory.REGISTRATION, react.category)
        assertEquals("Cliente reativado", react.title)
        assertEquals(AuditCategory.REGISTRATION, del.category)
        assertEquals("Cliente excluído", del.title)
    }
}
