package com.controlecredito

import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.controlecredito.core.database.AppDatabase
import com.controlecredito.data.local.entity.LoanEntity
import com.controlecredito.data.local.migration.IntegrityCallback
import com.controlecredito.data.repository.LoanRepositoryImpl
import com.controlecredito.data.repository.PaymentRepositoryImpl
import com.controlecredito.data.repository.PersonRepositoryImpl
import com.controlecredito.data.repository.ReportRepositoryImpl
import com.controlecredito.data.repository.RoomLedgerStore
import com.controlecredito.domain.finance.InterestTerms
import com.controlecredito.domain.finance.LoanCreator
import com.controlecredito.domain.finance.LoanValidator
import com.controlecredito.domain.finance.PaymentProcessor
import com.controlecredito.domain.finance.RenegotiationRequest
import com.controlecredito.domain.model.InterestFrequency
import com.controlecredito.domain.model.InterestType
import com.controlecredito.domain.model.LoanStatus
import com.controlecredito.domain.model.NewLoan
import com.controlecredito.domain.model.Person
import com.controlecredito.domain.model.ReceiptMode
import com.controlecredito.domain.model.ReceiptTerms
import com.controlecredito.domain.repository.DeletePersonResult
import com.controlecredito.domain.repository.PERSON_DELETE_BLOCKED_MESSAGE
import com.controlecredito.domain.usecase.CreateLoanUseCase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class PersonRepositoryRoomTest {

    private lateinit var db: AppDatabase
    private lateinit var personRepository: PersonRepositoryImpl
    private lateinit var ledgerStore: RoomLedgerStore
    private lateinit var loanCreator: LoanCreator
    private lateinit var paymentProcessor: PaymentProcessor
    private lateinit var createLoanUseCase: CreateLoanUseCase
    private lateinit var paymentRepository: PaymentRepositoryImpl
    private lateinit var reportRepository: ReportRepositoryImpl

    private val fixedTerms = InterestTerms(InterestType.FIXED, fixedCents = 10_000)

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java
        )
            .addCallback(IntegrityCallback)
            .allowMainThreadQueries()
            .build()

        personRepository = PersonRepositoryImpl(db, db.personDao(), db.auditLogDao())
        ledgerStore = RoomLedgerStore(
            db,
            db.personDao(),
            db.loanDao(),
            db.interestPeriodDao(),
            db.commitmentDao(),
            db.paymentDao(),
            db.renegotiationDao(),
            db.auditLogDao()
        )
        loanCreator = LoanCreator(ledgerStore)
        paymentProcessor = PaymentProcessor(ledgerStore)
        val loanRepository = LoanRepositoryImpl(db.loanDao(), db.commitmentDao(), loanCreator)
        createLoanUseCase = CreateLoanUseCase(loanRepository, personRepository)
        paymentRepository = PaymentRepositoryImpl(db.paymentDao())
        reportRepository = ReportRepositoryImpl(db.reportDao(), db.calendarDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun newLoan(personId: Long) = NewLoan(
        personId = personId,
        principalCents = 100_000,
        terms = fixedTerms,
        startDate = LocalDate.of(2026, 11, 1),
        firstDueDate = LocalDate.of(2026, 12, 1)
    )

    @Test
    fun deletePersonWithoutLoans_deletesOnlyPersonAndPreservesAuditLogsWithNullPersonId() = runBlocking {
        val id = personRepository.save(Person(name = "Marcos", phone = "11999998888", cpf = "12345678901", notes = "Obs"))
        val keepId = personRepository.save(Person(name = "Cliente Mantido"))
        personRepository.save(Person(id = id, name = "Marcos Silva", phone = "11999998888", cpf = "12345678901", notes = "Obs 2"))

        val beforeLogs = db.auditLogDao().getByEntity("PERSON", id)
        assertEquals(2, beforeLogs.size)
        assertTrue(beforeLogs.all { it.personId == id })

        // Gatilho continua bloqueando alteração direta de personId enquanto a pessoa existe
        try {
            db.openHelper.writableDatabase.execSQL("UPDATE audit_logs SET personId = NULL WHERE entityId = $id")
            fail("Deveria bloquear UPDATE direto em audit_logs enquanto a pessoa existe")
        } catch (_: SQLiteConstraintException) {
            // esperado
        }

        val res = personRepository.delete(id)
        assertEquals(DeletePersonResult.Deleted, res)
        assertNull(personRepository.getById(id))
        assertNotNull(personRepository.getById(keepId))

        // Auditoria histórica preservada: CREATE, UPDATE e PERSON_DELETE com personId = null e snapshots intactos
        val afterLogs = db.auditLogDao().getByEntity("PERSON", id)
        assertEquals(3, afterLogs.size)
        assertTrue(afterLogs.all { it.personId == null })

        val preservedById = afterLogs.associateBy { it.id }
        beforeLogs.forEach { oldLog ->
            val current = preservedById.getValue(oldLog.id)
            assertEquals(oldLog.entityType, current.entityType)
            assertEquals(oldLog.entityId, current.entityId)
            assertEquals(oldLog.operation, current.operation)
            assertEquals(oldLog.oldValue, current.oldValue)
            assertEquals(oldLog.newValue, current.newValue)
            assertEquals(oldLog.createdAt, current.createdAt)
        }

        // Gatilho continua impedindo DELETE de audit_logs
        try {
            db.openHelper.writableDatabase.execSQL("DELETE FROM audit_logs WHERE entityId = $id")
            fail("Deveria bloquear DELETE em audit_logs")
        } catch (_: SQLiteConstraintException) {
            // esperado
        }
    }

    @Test
    fun deletePersonWithActiveLoan_isBlockedByRepositoryAndForeignKey() = runBlocking {
        val personId = personRepository.save(Person(name = "Cliente Ativo"))
        createLoanUseCase(newLoan(personId)).getOrThrow()

        val result = personRepository.delete(personId)
        assertTrue(result is DeletePersonResult.BlockedHasLoans)
        assertEquals(PERSON_DELETE_BLOCKED_MESSAGE, (result as DeletePersonResult.BlockedHasLoans).message)
        assertNotNull(personRepository.getById(personId))

        // Chave estrangeira RESTRICT em loans impede exclusão direta no SQLite
        try {
            db.openHelper.writableDatabase.execSQL("DELETE FROM persons WHERE id = $personId")
            fail("FK RESTRICT deveria bloquear exclusão direta de pessoa com empréstimo")
        } catch (_: SQLiteConstraintException) {
            // esperado
        }
    }

    @Test
    fun deletePersonWithPaidLoan_isBlocked() = runBlocking {
        val personId = personRepository.save(Person(name = "Cliente Quitado"))
        val loanId = createLoanUseCase(newLoan(personId)).getOrThrow()
        paymentProcessor.payPrincipal(loanId, 100_000)
        paymentProcessor.payInterest(loanId, 10_000)
        assertEquals(LoanStatus.PAID, db.loanDao().getById(loanId)?.status)

        val result = personRepository.delete(personId)
        assertTrue(result is DeletePersonResult.BlockedHasLoans)
        assertEquals(PERSON_DELETE_BLOCKED_MESSAGE, (result as DeletePersonResult.BlockedHasLoans).message)
        assertNotNull(personRepository.getById(personId))
    }

    @Test
    fun deletePersonWithCanceledLoan_isBlocked() = runBlocking {
        val personId = personRepository.save(Person(name = "Cliente Cancelado"))
        db.loanDao().insert(
            LoanEntity(
                personId = personId,
                originalPrincipalCents = 50_000,
                interestType = InterestType.FIXED,
                fixedInterestCents = 5_000,
                interestRateBps = null,
                frequency = InterestFrequency.MONTHLY,
                customPeriodDays = null,
                startDate = "2026-11-01",
                dueDate = "2026-12-01",
                notes = "Cancelado",
                status = LoanStatus.CANCELED,
                createdAt = 1L
            )
        )

        val result = personRepository.delete(personId)
        assertTrue(result is DeletePersonResult.BlockedHasLoans)
        assertEquals(PERSON_DELETE_BLOCKED_MESSAGE, (result as DeletePersonResult.BlockedHasLoans).message)
        assertNotNull(personRepository.getById(personId))
    }

    @Test
    fun inactivateAndReactivatePerson_preservesFullFinancialHistoryAndBlocksNewLoansWhenInactive() = runBlocking {
        val personId = personRepository.save(
            Person(name = "Fernanda", phone = "11977776666", cpf = "11122233344", notes = "Histórico completo")
        )
        val loanId = createLoanUseCase(newLoan(personId)).getOrThrow()

        // Pagamento recebido, pagamento estornado e renegociação
        paymentProcessor.payInterest(loanId, 10_000)
        paymentProcessor.payPrincipal(loanId, 20_000)
        paymentProcessor.payPrincipal(loanId, 10_000)
        paymentProcessor.reverseLastPayment(loanId)
        paymentProcessor.renegotiate(
            loanId,
            RenegotiationRequest(
                receipt = ReceiptTerms(ReceiptMode.INTEREST_AND_PRINCIPAL, principalInstallmentCents = 20_000),
                newDueDate = LocalDate.of(2027, 1, 15),
                reason = "Ajuste de data"
            )
        )

        assertTrue(personRepository.setActive(personId, false))
        val inactivated = personRepository.getById(personId)!!
        assertFalse(inactivated.isActive)
        assertEquals("Fernanda", inactivated.name)
        assertEquals("11977776666", inactivated.phone)
        assertEquals("11122233344", inactivated.cpf)
        assertEquals("Histórico completo", inactivated.notes)

        // Bloqueia criação de novo empréstimo para cliente inativo
        val blocked = createLoanUseCase(newLoan(personId))
        assertTrue(blocked.isFailure)
        assertEquals(LoanValidator.INACTIVE_PERSON_MESSAGE, blocked.exceptionOrNull()?.message)

        // Preserva pagamentos, estornos, renegociação e acesso ao relatório histórico
        val history = paymentRepository.observeHistory(loanId).first()
        assertEquals(3, history.size)
        assertEquals(1, history.count { it.isReversed })
        assertEquals(2, history.count { !it.isReversed })

        val personReport = reportRepository.observePerson(personId).first()
        assertNotNull(personReport)
        assertEquals(100_000L, personReport!!.loanedCents)
        assertEquals(20_000L, personReport.amortizedCents)
        assertEquals(80_000L, personReport.principalRemainingCents)
        assertEquals(10_000L, personReport.interestReceivedCents)
        assertEquals(1, personReport.renegotiationCount)
        assertTrue(personReport.history.isNotEmpty())

        // Reativa cliente e volta a permitir novos empréstimos
        assertTrue(personRepository.setActive(personId, true))
        assertTrue(personRepository.getById(personId)!!.isActive)
        val createdAfterReactivation = createLoanUseCase(newLoan(personId))
        assertTrue(createdAfterReactivation.isSuccess)
    }

    @Test
    fun personSummariesAndAtomicPayoffWithReversal_preserveFinancialIntegrityInRoom() = runBlocking {
        // Cadastro rápido só com apelido
        val id = personRepository.save(Person(name = "Joãozinho"))
        val loanId = createLoanUseCase(newLoan(id)).getOrThrow()

        val summaries = personRepository.observeSummaries().first()
        val joao = summaries.first { it.person.id == id }
        assertEquals(1, joao.totalLoans)
        assertEquals(1, joao.activeLoans)
        assertEquals("1 empréstimo · 1 em aberto", joao.loanSummaryText)

        // Quitar dívida em 1 transação no Room real (com IntegrityTriggers)
        paymentProcessor.payoff(loanId)
        assertEquals(LoanStatus.PAID, db.loanDao().getById(loanId)?.status)
        val afterPayoff = personRepository.observeSummaries().first().first { it.person.id == id }
        assertEquals("1 empréstimo · Quitado", afterPayoff.loanSummaryText)

        // Estornar quitação restaura o empréstimo para ACTIVE e preserva registro REVERSED
        paymentProcessor.reverseLastPayment(loanId)
        assertEquals(LoanStatus.ACTIVE, db.loanDao().getById(loanId)?.status)
        val payments = paymentRepository.observeHistory(loanId).first()
        assertEquals(1, payments.size)
        assertTrue(payments.first().isReversed)
    }
}
