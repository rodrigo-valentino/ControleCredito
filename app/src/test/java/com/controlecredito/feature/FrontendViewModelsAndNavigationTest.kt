package com.controlecredito.feature

import com.controlecredito.core.navigation.AppRoutes
import com.controlecredito.core.navigation.Destination
import com.controlecredito.domain.calendar.CalendarMode
import com.controlecredito.domain.calendar.DueItem
import com.controlecredito.domain.finance.FakeLedgerStore
import com.controlecredito.domain.finance.InterestTerms
import com.controlecredito.domain.finance.LoanCreator
import com.controlecredito.domain.finance.LoanValidator
import com.controlecredito.domain.finance.PaymentProcessor
import com.controlecredito.domain.model.InterestChargeModel
import com.controlecredito.domain.model.InterestType
import com.controlecredito.domain.model.LoanDueItem
import com.controlecredito.domain.model.LoanStatus
import com.controlecredito.domain.model.LoanSummary
import com.controlecredito.domain.model.NewLoan
import com.controlecredito.domain.model.PaymentRecord
import com.controlecredito.domain.model.PeriodStatus
import com.controlecredito.domain.model.Person
import com.controlecredito.domain.model.PersonSummary
import com.controlecredito.domain.model.ReceiptMode
import com.controlecredito.domain.model.ThemeMode
import com.controlecredito.domain.report.GeneralReport
import com.controlecredito.domain.report.PeriodFilter
import com.controlecredito.domain.report.PersonReport
import com.controlecredito.domain.report.ReportPeriod
import com.controlecredito.domain.repository.CalendarRepository
import com.controlecredito.domain.repository.DeletePersonResult
import com.controlecredito.domain.repository.LoanRepository
import com.controlecredito.domain.repository.PaymentRepository
import com.controlecredito.domain.repository.PersonRepository
import com.controlecredito.domain.repository.ReportRepository
import com.controlecredito.domain.repository.SettingsRepository
import com.controlecredito.domain.usecase.CreateLoanUseCase
import com.controlecredito.domain.usecase.DeletePersonUseCase
import com.controlecredito.domain.usecase.ObserveGeneralReportUseCase
import com.controlecredito.domain.usecase.ObserveLoanDueScheduleUseCase
import com.controlecredito.domain.usecase.ObserveLoansUseCase
import com.controlecredito.domain.usecase.ObserveOpenDueUseCase
import com.controlecredito.domain.usecase.ObservePaymentsUseCase
import com.controlecredito.domain.usecase.ObservePersonReportUseCase
import com.controlecredito.domain.usecase.ObservePersonSummariesUseCase
import com.controlecredito.domain.usecase.ObservePersonsUseCase
import com.controlecredito.domain.usecase.ObservePersonsWithLoansUseCase
import com.controlecredito.domain.usecase.ObserveThemeModeUseCase
import com.controlecredito.domain.usecase.PayInterestUseCase
import com.controlecredito.domain.usecase.PayPrincipalUseCase
import com.controlecredito.domain.usecase.PayoffLoanUseCase
import com.controlecredito.domain.usecase.QuickCreatePersonUseCase
import com.controlecredito.domain.usecase.ReceiveCommitmentUseCase
import com.controlecredito.domain.usecase.RenegotiateUseCase
import com.controlecredito.domain.usecase.ReverseLastPaymentUseCase
import com.controlecredito.domain.usecase.SavePersonUseCase
import com.controlecredito.domain.usecase.SetPersonActiveUseCase
import com.controlecredito.domain.usecase.SetThemeModeUseCase
import com.controlecredito.domain.usecase.SimulateLoanUseCase
import com.controlecredito.feature.calendar.CalendarViewModel
import com.controlecredito.feature.dashboard.DashboardViewModel
import com.controlecredito.feature.loans.AddLoanViewModel
import com.controlecredito.feature.loans.LoanCreationMode
import com.controlecredito.feature.loans.LoanListFilter
import com.controlecredito.feature.loans.LoansViewModel
import com.controlecredito.feature.loans.QuickPaymentKind
import com.controlecredito.feature.persons.PersonFilter
import com.controlecredito.feature.persons.PersonsViewModel
import com.controlecredito.feature.reports.ReportsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class FrontendViewModelsAndNavigationTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val today = LocalDate.of(2026, 11, 15)

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakePersonRepo(
        initial: List<Person> = emptyList(),
        private val failObserve: Boolean = false
    ) : PersonRepository {
        val persons = MutableStateFlow(initial)
        val withLoans = MutableStateFlow<Set<Long>>(emptySet())
        private var seq = (initial.maxOfOrNull { it.id } ?: 0L)

        override fun observeAll(): Flow<List<Person>> =
            if (failObserve) flow { throw IllegalStateException("erro") } else persons

        override fun observePersonIdsWithLoans(): Flow<Set<Long>> = withLoans
        override suspend fun getById(id: Long): Person? = persons.value.firstOrNull { it.id == id }
        override suspend fun hasLoans(personId: Long): Boolean = personId in withLoans.value
        override suspend fun save(person: Person): Long {
            return if (person.id == 0L) {
                val created = person.copy(id = ++seq, name = person.name.trim())
                persons.value = persons.value + created
                created.id
            } else {
                persons.value = persons.value.map { if (it.id == person.id) person else it }
                person.id
            }
        }
        override suspend fun delete(personId: Long): DeletePersonResult =
            if (personId in withLoans.value) DeletePersonResult.BlockedHasLoans()
            else {
                persons.value = persons.value.filterNot { it.id == personId }
                DeletePersonResult.Deleted
            }
        override suspend fun setActive(personId: Long, isActive: Boolean): Boolean {
            persons.value = persons.value.map { if (it.id == personId) it.copy(isActive = isActive) else it }
            return true
        }
    }

    private class FakeLoanRepo(
        initial: List<LoanSummary> = emptyList(),
        private val ledger: FakeLedgerStore = FakeLedgerStore(),
        private val failObserve: Boolean = false
    ) : LoanRepository {
        val summaries = MutableStateFlow(initial)
        val createdLoans = mutableListOf<NewLoan>()
        override fun observeSummaries(): Flow<List<LoanSummary>> =
            if (failObserve) flow { throw IllegalStateException("erro") } else summaries
        override fun observeDueSchedule(loanId: Long): Flow<List<LoanDueItem>> = MutableStateFlow(emptyList())
        override suspend fun create(loan: NewLoan): Long {
            createdLoans += loan
            return LoanCreator(ledger) { 100L }.create(loan)
        }
    }

    private class FakeSettingsRepo(initial: ThemeMode = ThemeMode.DARK) : SettingsRepository {
        val mode = MutableStateFlow(initial)
        override fun observeThemeMode(): Flow<ThemeMode> = mode
        override suspend fun setThemeMode(mode: ThemeMode) { this.mode.value = mode }
    }

    private fun emptyReport(period: ReportPeriod) = GeneralReport(
        period = period, totalLoanedCents = 0, principalReceivedCents = 0, interestReceivedCents = 0,
        totalReceivedCents = 0, plannedCents = 0, plannedCount = 0, loanCountInPeriod = 0,
        principalOpenCents = 0, interestPendingCents = 0, overdueCents = 0, overdueCount = 0,
        activeLoanCount = 0, totalLoanCount = 0, monthly = emptyList()
    )

    @Test
    fun `DashboardViewModel carrega dados reais alterna tema e trata erro de consulta`() = runTest {
        val personRepo = FakePersonRepo(listOf(Person(1, "Ana"), Person(2, "Bruno", isActive = false)))
        val loanRepo = FakeLoanRepo(
            listOf(LoanSummary(1, 1, "Ana", 100_000, 0, 10_000, 0, "2026-12-01", LoanStatus.ACTIVE))
        )
        val calRepo = object : CalendarRepository {
            override fun observeOpenDue(): Flow<List<DueItem>> = MutableStateFlow(
                listOf(DueItem(1, 1, 1, "Ana", ReceiptMode.INTEREST_ONLY, 10_000, 0, LocalDate.of(2026, 11, 10)))
            )
        }
        val repRepo = object : ReportRepository {
            override fun observeGeneral(period: ReportPeriod, today: LocalDate): Flow<GeneralReport> =
                MutableStateFlow(emptyReport(period).copy(principalOpenCents = 100_000, activeLoanCount = 1, totalLoanCount = 1))
            override fun observePerson(personId: Long): Flow<PersonReport?> = MutableStateFlow(null)
        }
        val settingsRepo = FakeSettingsRepo(ThemeMode.DARK)

        val vm = DashboardViewModel(
            ObserveGeneralReportUseCase(repRepo),
            ObserveOpenDueUseCase(calRepo),
            ObserveLoansUseCase(loanRepo),
            ObservePersonSummariesUseCase(personRepo),
            ObserveThemeModeUseCase(settingsRepo),
            SetThemeModeUseCase(settingsRepo),
            todayProvider = { today }
        )

        val state = vm.uiState.value
        assertFalse(state.isLoading)
        assertNull(state.errorMessage)
        assertEquals(1, state.activePersonsCount)
        assertEquals(2, state.totalPersonsCount)
        assertEquals(1, state.activeLoansCount)
        assertEquals(1, state.overdueCount)
        assertEquals(ThemeMode.DARK, state.themeMode)

        // Busca global encontra cliente e empréstimo pelo nome
        vm.onSearchQueryChange("ana")
        assertEquals(listOf("Ana"), vm.uiState.value.searchMatchingClients.map { it.person.name })
        assertEquals(1, vm.uiState.value.searchMatchingLoans.size)

        vm.cycleThemeMode()
        assertEquals(ThemeMode.LIGHT, vm.uiState.value.themeMode)
        vm.cycleThemeMode()
        assertEquals(ThemeMode.SYSTEM, vm.uiState.value.themeMode)
        vm.cycleThemeMode()
        assertEquals(ThemeMode.DARK, vm.uiState.value.themeMode)

        // Erro de consulta
        val failingVm = DashboardViewModel(
            ObserveGeneralReportUseCase(object : ReportRepository {
                override fun observeGeneral(period: ReportPeriod, today: LocalDate): Flow<GeneralReport> =
                    flow { throw RuntimeException("db error") }
                override fun observePerson(personId: Long): Flow<PersonReport?> = MutableStateFlow(null)
            }),
            ObserveOpenDueUseCase(calRepo),
            ObserveLoansUseCase(loanRepo),
            ObservePersonSummariesUseCase(personRepo),
            ObserveThemeModeUseCase(settingsRepo),
            SetThemeModeUseCase(settingsRepo),
            todayProvider = { today }
        )
        assertFalse(failingVm.uiState.value.isLoading)
        assertNotNull(failingVm.uiState.value.errorMessage)
    }

    @Test
    fun `PersonsViewModel suporta lista vazia cadastro filtro busca e erro`() = runTest {
        val repo = FakePersonRepo()
        val vm = PersonsViewModel(
            ObservePersonsUseCase(repo),
            ObservePersonsWithLoansUseCase(repo),
            SavePersonUseCase(repo),
            DeletePersonUseCase(repo),
            SetPersonActiveUseCase(repo)
        )
        assertFalse(vm.uiState.value.isLoading)
        assertTrue(vm.uiState.value.visibleItems.isEmpty())

        var savedInvalid = true
        vm.save(Person(name = "   ")) { savedInvalid = it }
        assertFalse(savedInvalid)

        var savedOk = false
        vm.save(Person(name = "Ana Paula", phone = "11999990000")) { savedOk = it }
        assertTrue(savedOk)
        vm.save(Person(name = "Carlos", isActive = false)) {}

        vm.onFilterChange(PersonFilter.ACTIVE)
        assertEquals(listOf("Ana Paula"), vm.uiState.value.visibleItems.map { it.person.name })

        vm.onFilterChange(PersonFilter.ALL)
        vm.onQueryChange("carl")
        assertEquals(listOf("Carlos"), vm.uiState.value.visibleItems.map { it.person.name })

        val errorVm = PersonsViewModel(
            ObservePersonsUseCase(FakePersonRepo(failObserve = true)),
            ObservePersonsWithLoansUseCase(repo),
            SavePersonUseCase(repo),
            DeletePersonUseCase(repo),
            SetPersonActiveUseCase(repo)
        )
        assertNotNull(errorVm.uiState.value.errorMessage)
    }

    @Test
    fun `AddLoanViewModel valida formulario atualiza simulacao aplica parcela desejada e cria credito`() = runTest {
        val personRepo = FakePersonRepo(listOf(Person(1, "Ana"), Person(2, "Inativo", isActive = false)))
        val loanRepo = FakeLoanRepo()
        var synced = false
        val vm = AddLoanViewModel(
            ObservePersonSummariesUseCase(personRepo),
            QuickCreatePersonUseCase(personRepo),
            CreateLoanUseCase(loanRepo, personRepo),
            SimulateLoanUseCase(),
            onReminderSync = { synced = true },
            initialToday = today
        )

        assertFalse(vm.uiState.value.isLoading)
        assertNull(vm.uiState.value.simulation)
        assertEquals(listOf("Ana"), vm.uiState.value.recentClients.map { it.person.name })

        // Busca inteligente e cadastro rápido por apelido sem sair da tela
        vm.onClientQueryChange("Joãozinho")
        assertTrue(vm.uiState.value.matchingClients.isEmpty())
        assertTrue(vm.uiState.value.canQuickCreateClient)
        vm.quickCreateSelectedClient()
        assertEquals("Joãozinho", vm.uiState.value.selectedPersonSummary?.person?.name)
        vm.clearSelectedPerson()

        // Submeter vazio gera validações visuais
        vm.requestConfirm()
        assertNotNull(vm.uiState.value.personError)
        assertNotNull(vm.uiState.value.principalError)
        assertNotNull(vm.uiState.value.interestValueError)
        assertFalse(vm.uiState.value.showConfirmDialog)

        // Cliente inativo é bloqueado visualmente
        vm.selectPerson(2)
        vm.requestConfirm()
        assertEquals(LoanValidator.INACTIVE_PERSON_MESSAGE, vm.uiState.value.personError)

        // Preenchimento progressivo com Capital Inicial e campo bidirecional Parcela → Juros automático
        vm.selectPerson(1)
        vm.selectCreationMode(LoanCreationMode.INITIAL_CAPITAL)
        vm.onPrincipalChange("1.000,00")
        vm.onInstallmentCountChange("5")
        vm.onDesiredInstallmentChange("220,00")

        // Taxa (10%) e simulação atualizadas automaticamente sem precisar de botão extra
        assertEquals("10", vm.uiState.value.interestValue)
        val sim = vm.uiState.value.simulation
        assertNotNull(sim)
        assertEquals(100_000L, sim!!.principalCents)
        assertEquals(10_000L, sim.totalInterestCents)
        assertEquals(110_000L, sim.totalExpectedCents)
        assertEquals(5, sim.installmentCount)
        assertEquals(22_000L, sim.estimatedInstallmentCents)

        // Direção inversa: alterar juros atualiza automaticamente o campo Parcela
        vm.onInterestValueChange("20")
        assertEquals("240,00", vm.uiState.value.desiredInstallment)
        assertEquals(120_000L, vm.uiState.value.simulation!!.totalExpectedCents)

        // Alternar para Juros por período limpa parcelas e muda modalidade
        vm.selectCreationMode(LoanCreationMode.INTEREST_ONLY_PERIODIC)
        assertEquals(ReceiptMode.INTEREST_ONLY, vm.uiState.value.receiptMode)
        assertEquals(InterestChargeModel.PER_PERIOD, vm.uiState.value.chargeModel)
        assertEquals("", vm.uiState.value.installmentCount)

        // Volta para Capital inicial para criar o crédito
        vm.selectCreationMode(LoanCreationMode.INITIAL_CAPITAL)
        vm.onInstallmentCountChange("5")
        vm.onInterestValueChange("10")
        vm.requestConfirm()
        assertTrue(vm.uiState.value.showConfirmDialog)
        vm.confirmCreate()

        assertNotNull(vm.uiState.value.createdLoanId)
        assertTrue(synced)
        assertEquals(1, loanRepo.createdLoans.size)
        assertEquals(InterestChargeModel.INITIAL_CAPITAL, loanRepo.createdLoans.first().chargeModel)
        assertEquals(5, loanRepo.createdLoans.first().installmentCount)
    }

    @Test
    fun `LoansViewModel registra pagamento de juros e principal filtra lista e trata erro`() = runTest {
        val store = FakeLedgerStore()
        store.seed(100_000, InterestTerms(InterestType.FIXED, fixedCents = 10_000), LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 1))
        val processor = PaymentProcessor(store) { 500L }
        val personRepo = FakePersonRepo(listOf(Person(1, "Ana")))
        val loan1 = LoanSummary(
            1, 1, "Ana", 100_000, 0, 10_000, 0, "2026-12-01", LoanStatus.ACTIVE,
            receiptMode = ReceiptMode.INTEREST_ONLY, nextInterestCents = 10_000, nextPrincipalCents = 0
        )
        val loan2 = LoanSummary(2, 1, "Bruno", 50_000, 50_000, 0, 5_000, "2026-10-01", LoanStatus.PAID)
        val loanRepo = FakeLoanRepo(initial = listOf(loan1, loan2), ledger = store)
        val payRepo = object : PaymentRepository {
            override fun observeHistory(loanId: Long): Flow<List<PaymentRecord>> = MutableStateFlow(emptyList())
        }

        var syncCalls = 0
        val vm = LoansViewModel(
            ObserveLoansUseCase(loanRepo),
            ObservePersonsUseCase(personRepo),
            ObservePaymentsUseCase(payRepo),
            ObserveLoanDueScheduleUseCase(loanRepo),
            CreateLoanUseCase(loanRepo, personRepo),
            PayInterestUseCase(processor),
            PayPrincipalUseCase(processor),
            ReverseLastPaymentUseCase(processor),
            ReceiveCommitmentUseCase(processor),
            PayoffLoanUseCase(processor),
            RenegotiateUseCase(processor),
            onReminderSync = { syncCalls++ }
        )

        assertEquals(2, vm.uiState.value.visibleLoans.size)
        vm.onSearchQueryChange("ana")
        assertEquals(listOf("Ana"), vm.uiState.value.visibleLoans.map { it.personName })
        vm.onSearchQueryChange("")
        vm.setFilter(LoanListFilter.ACTIVE)
        assertEquals(1, vm.uiState.value.visibleLoans.size)
        vm.setFilter(LoanListFilter.PAID)
        assertEquals(1, vm.uiState.value.visibleLoans.size)
        vm.setFilter(LoanListFilter.ALL)

        // Valor inválido rejeitado sem chamar sync
        var errMsg: String? = null
        vm.payInterest(1, "abc") { errMsg = it }
        assertNotNull(errMsg)
        assertEquals(0, syncCalls)

        // Atalho de 1 clique: Somente juros (preenche automaticamente R$ 100,00 e pede confirmação)
        vm.requestPayInterestOnly(loan1)
        assertEquals(QuickPaymentKind.INTEREST_ONLY, vm.uiState.value.pendingQuickPayment?.kind)
        assertEquals(10_000L, vm.uiState.value.pendingQuickPayment?.amountCents)
        vm.confirmQuickPayment()
        assertNull(vm.uiState.value.pendingQuickPayment)
        assertNotNull(vm.uiState.value.feedbackMessage)
        assertEquals(1, syncCalls)

        // Pagamento de principal personalizado válido
        var payPrincipalErr: String? = "init"
        vm.payPrincipal(1, "300,00") { payPrincipalErr = it }
        assertNull(payPrincipalErr)
        assertEquals(2, syncCalls)
        assertEquals(70_000L, store.principalRemaining())

        // Atalho de 1 clique: Quitar dívida (quita o saldo restante + juros pendentes numa transação)
        val remainingLoan1 = loan1.copy(principalPaidCents = 30_000, pendingInterestCents = 10_000)
        vm.requestPayoffDebt(remainingLoan1)
        assertEquals(QuickPaymentKind.PAYOFF, vm.uiState.value.pendingQuickPayment?.kind)
        assertEquals(80_000L, vm.uiState.value.pendingQuickPayment?.amountCents)
        vm.confirmQuickPayment()
        assertEquals(LoanStatus.PAID, store.loan!!.status)
        assertEquals(0L, store.principalRemaining())
        assertEquals(3, syncCalls)
    }

    @Test
    fun `CalendarViewModel e ReportsViewModel expoem estados iniciais carregamento e erros`() = runTest {
        val calVm = CalendarViewModel(
            ObserveOpenDueUseCase(object : CalendarRepository {
                override fun observeOpenDue(): Flow<List<DueItem>> = MutableStateFlow(emptyList())
            }),
            todayProvider = { today }
        )
        assertFalse(calVm.uiState.value.isLoading)
        assertTrue(calVm.uiState.value.items.isEmpty())
        assertEquals(CalendarMode.LIST, calVm.uiState.value.mode)
        calVm.openDay(LocalDate.of(2026, 12, 5))
        assertEquals(CalendarMode.DAY, calVm.uiState.value.mode)
        assertEquals(LocalDate.of(2026, 12, 5), calVm.uiState.value.anchor)

        val calErrorVm = CalendarViewModel(
            ObserveOpenDueUseCase(object : CalendarRepository {
                override fun observeOpenDue(): Flow<List<DueItem>> = flow { throw RuntimeException("err") }
            }),
            todayProvider = { today }
        )
        assertNotNull(calErrorVm.uiState.value.errorMessage)

        val repVm = ReportsViewModel(
            ObserveGeneralReportUseCase(object : ReportRepository {
                override fun observeGeneral(period: ReportPeriod, today: LocalDate): Flow<GeneralReport> =
                    MutableStateFlow(emptyReport(period))
                override fun observePerson(personId: Long): Flow<PersonReport?> = MutableStateFlow(null)
            }),
            ObservePersonReportUseCase(object : ReportRepository {
                override fun observeGeneral(period: ReportPeriod, today: LocalDate): Flow<GeneralReport> =
                    MutableStateFlow(emptyReport(period))
                override fun observePerson(personId: Long): Flow<PersonReport?> = MutableStateFlow(null)
            }),
            ObservePersonsUseCase(FakePersonRepo(listOf(Person(1, "Ana")))),
            todayProvider = { today }
        )
        assertFalse(repVm.uiState.value.isLoadingGeneral)
        assertEquals(PeriodFilter.CURRENT_MONTH, repVm.uiState.value.filter)
        repVm.select(1)
        assertEquals(1L, repVm.uiState.value.selectedPersonId)
    }

    @Test
    fun `navegacao mantem as 5 abas principais e rota dedicada para adicionar credito`() {
        assertEquals(
            listOf("dashboard", "persons", "loans", "calendar", "reports"),
            Destination.entries.map { it.route }
        )
        assertEquals("Clientes", Destination.Persons.label)
        assertTrue(Destination.isTopLevel(Destination.Dashboard.route))
        assertTrue(Destination.isTopLevel(Destination.Loans.route))
        assertFalse(Destination.isTopLevel(AppRoutes.ADD_LOAN))
    }
}
