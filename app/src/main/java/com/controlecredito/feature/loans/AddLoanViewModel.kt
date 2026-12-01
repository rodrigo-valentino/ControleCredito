package com.controlecredito.feature.loans

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.controlecredito.core.common.InputParser
import com.controlecredito.core.common.formatBrl
import com.controlecredito.data.notification.ReminderScheduler
import com.controlecredito.domain.finance.DesiredInstallmentResult
import com.controlecredito.domain.finance.LoanSimulation
import com.controlecredito.domain.finance.LoanValidator
import com.controlecredito.domain.model.InterestChargeModel
import com.controlecredito.domain.model.InterestFrequency
import com.controlecredito.domain.model.InterestType
import com.controlecredito.domain.model.Person
import com.controlecredito.domain.model.PersonSummary
import com.controlecredito.domain.model.ReceiptMode
import com.controlecredito.domain.usecase.CreateLoanUseCase
import com.controlecredito.domain.usecase.ObservePersonSummariesUseCase
import com.controlecredito.domain.usecase.QuickCreatePersonUseCase
import com.controlecredito.domain.usecase.SimulateLoanUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.LocalDate
import javax.inject.Inject

/**
 * Forma simplificada de empréstimo exibida no topo do cadastro.
 * Mapeia diretamente para os modelos já existentes na camada Domain (InterestChargeModel + ReceiptMode).
 */
enum class LoanCreationMode(val title: String, val description: String) {
    INITIAL_CAPITAL(
        title = "Capital inicial",
        description = "A taxa é cobrada uma única vez sobre todo o crédito e dividida entre as parcelas."
    ),
    PER_INSTALLMENT(
        title = "Cada parcela",
        description = "Cada parcela cobra a taxa sobre todo o crédito; os juros nunca mudam."
    ),
    INTEREST_ONLY_PERIODIC(
        title = "Juros por período",
        description = "Cobra juros a cada vencimento sobre o saldo em aberto, mantendo o principal até ser amortizado."
    ),
    CUSTOM_AGREEMENT(
        title = "Acordo personalizado",
        description = "Para empréstimos somente principal, livre negociação ou amortização manual."
    );

    val usesInstallments: Boolean
        get() = this == INITIAL_CAPITAL || this == PER_INSTALLMENT

    val supportsDesiredInstallment: Boolean
        get() = this == INITIAL_CAPITAL || this == PER_INSTALLMENT
}

data class AddLoanUiState(
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val isQuickCreatingPerson: Boolean = false,
    val loadError: String? = null,
    val personSummaries: List<PersonSummary> = emptyList(),
    // Seletor principal no topo
    val creationMode: LoanCreationMode = LoanCreationMode.INITIAL_CAPITAL,
    // Identificação e busca inteligente
    val personId: Long? = null,
    val clientQuery: String = "",
    val startDate: String = InputParser.formatDate(LocalDate.now()),
    val notes: String = "",
    // Valor e parcelas
    val principal: String = "",
    val installmentCount: String = "5",
    // Juros e parcela bidirecional (Juros ⇄ Parcela)
    val chargeModel: InterestChargeModel = InterestChargeModel.INITIAL_CAPITAL,
    val interestType: InterestType = InterestType.PERCENTAGE,
    val interestValue: String = "",
    val desiredInstallment: String = "",
    val desiredInstallmentNote: String? = null,
    val desiredInstallmentError: String? = null,
    // Pagamento e frequência
    val frequency: InterestFrequency = InterestFrequency.MONTHLY,
    val customDays: String = "",
    val firstDueDate: String = InputParser.formatDate(LocalDate.now().plusMonths(1)),
    val receiptMode: ReceiptMode = ReceiptMode.INTEREST_AND_PRINCIPAL,
    val principalInstallment: String = "",
    val freeAmount: String = "",
    // Validações visuais
    val personError: String? = null,
    val principalError: String? = null,
    val installmentCountError: String? = null,
    val interestValueError: String? = null,
    val customDaysError: String? = null,
    val startDateError: String? = null,
    val firstDueDateError: String? = null,
    val receiptAmountError: String? = null,
    val submitError: String? = null,
    // Simulação automática
    val simulation: LoanSimulation? = null,
    // Diálogo e retorno
    val showConfirmDialog: Boolean = false,
    val createdLoanId: Long? = null
) {
    val persons: List<Person> get() = personSummaries.map { it.person }

    val selectedPersonSummary: PersonSummary?
        get() = personSummaries.firstOrNull { it.person.id == personId }

    val recentClients: List<PersonSummary>
        get() = personSummaries
            .filter { it.person.isActive }
            .sortedWith(compareByDescending<PersonSummary> { it.lastActivityAt }.thenBy { it.person.name.lowercase() })
            .take(5)

    val matchingClients: List<PersonSummary>
        get() {
            val q = clientQuery.trim()
            if (q.isEmpty()) return emptyList()
            return personSummaries
                .filter {
                    it.person.name.contains(q, ignoreCase = true) ||
                        (it.person.phone?.contains(q, ignoreCase = true) == true)
                }
                .sortedWith(
                    compareByDescending<PersonSummary> { it.person.isActive }
                        .thenByDescending { it.person.name.startsWith(q, ignoreCase = true) }
                        .thenByDescending { it.lastActivityAt }
                )
                .take(8)
        }

    val canQuickCreateClient: Boolean
        get() {
            val q = clientQuery.trim()
            if (q.isBlank()) return false
            return personSummaries.none { it.person.name.equals(q, ignoreCase = true) }
        }
}

@HiltViewModel
class AddLoanViewModel(
    private val observePersonSummaries: ObservePersonSummariesUseCase,
    private val quickCreatePerson: QuickCreatePersonUseCase,
    private val createLoan: CreateLoanUseCase,
    private val simulateLoan: SimulateLoanUseCase,
    private val onReminderSync: () -> Unit,
    initialToday: LocalDate = LocalDate.now()
) : ViewModel() {

    @Inject
    constructor(
        observePersonSummaries: ObservePersonSummariesUseCase,
        quickCreatePerson: QuickCreatePersonUseCase,
        createLoan: CreateLoanUseCase,
        simulateLoan: SimulateLoanUseCase,
        @ApplicationContext appContext: Context
    ) : this(observePersonSummaries, quickCreatePerson, createLoan, simulateLoan, { ReminderScheduler.syncNow(appContext) })

    private val _uiState = MutableStateFlow(
        AddLoanUiState(
            startDate = InputParser.formatDate(initialToday),
            firstDueDate = InputParser.formatDate(initialToday.plusMonths(1))
        )
    )
    val uiState: StateFlow<AddLoanUiState> = _uiState.asStateFlow()

    init {
        loadPersons()
    }

    fun retryLoad() {
        _uiState.update { it.copy(isLoading = true, loadError = null) }
        loadPersons()
    }

    private fun loadPersons() {
        viewModelScope.launch {
            observePersonSummaries()
                .catch {
                    _uiState.update { s -> s.copy(isLoading = false, loadError = "Não foi possível carregar os clientes.") }
                }
                .collect { list ->
                    _uiState.update { s ->
                        recalculate(s.copy(isLoading = false, loadError = null, personSummaries = list), syncInstallmentField = false)
                    }
                }
        }
    }

    fun selectCreationMode(mode: LoanCreationMode) {
        _uiState.update { s ->
            val next = when (mode) {
                LoanCreationMode.INITIAL_CAPITAL -> s.copy(
                    creationMode = mode,
                    chargeModel = InterestChargeModel.INITIAL_CAPITAL,
                    receiptMode = ReceiptMode.INTEREST_AND_PRINCIPAL,
                    installmentCount = s.installmentCount.ifBlank { "5" },
                    principalInstallment = ""
                )
                LoanCreationMode.PER_INSTALLMENT -> s.copy(
                    creationMode = mode,
                    chargeModel = InterestChargeModel.PER_INSTALLMENT,
                    receiptMode = ReceiptMode.INTEREST_AND_PRINCIPAL,
                    installmentCount = s.installmentCount.ifBlank { "5" },
                    principalInstallment = ""
                )
                LoanCreationMode.INTEREST_ONLY_PERIODIC -> s.copy(
                    creationMode = mode,
                    chargeModel = InterestChargeModel.PER_PERIOD,
                    receiptMode = ReceiptMode.INTEREST_ONLY,
                    installmentCount = "",
                    desiredInstallment = "",
                    principalInstallment = "",
                    freeAmount = ""
                )
                LoanCreationMode.CUSTOM_AGREEMENT -> s.copy(
                    creationMode = mode,
                    chargeModel = InterestChargeModel.PER_PERIOD,
                    receiptMode = if (s.receiptMode == ReceiptMode.INTEREST_ONLY) ReceiptMode.FREE else s.receiptMode,
                    installmentCount = "",
                    desiredInstallment = ""
                )
            }.copy(
                desiredInstallmentNote = null,
                desiredInstallmentError = null,
                installmentCountError = null,
                receiptAmountError = null,
                submitError = null
            )
            recalculate(next, syncInstallmentField = mode.supportsDesiredInstallment)
        }
    }

    fun selectChargeModel(model: InterestChargeModel) {
        val mapped = when (model) {
            InterestChargeModel.INITIAL_CAPITAL -> LoanCreationMode.INITIAL_CAPITAL
            InterestChargeModel.PER_INSTALLMENT -> LoanCreationMode.PER_INSTALLMENT
            InterestChargeModel.PER_PERIOD -> LoanCreationMode.INTEREST_ONLY_PERIODIC
        }
        selectCreationMode(mapped)
    }

    fun selectPerson(personId: Long) = updateForm(syncInstallmentField = false) {
        it.copy(personId = personId, clientQuery = "", personError = null, submitError = null)
    }

    fun clearSelectedPerson() = updateForm(syncInstallmentField = false) {
        it.copy(personId = null, personError = null, submitError = null)
    }

    fun onClientQueryChange(value: String) {
        _uiState.update { it.copy(clientQuery = value, personError = null, submitError = null) }
    }

    /** Cadastra rapidamente um novo cliente apenas com nome ou apelido e já o seleciona. */
    fun quickCreateSelectedClient() {
        val raw = _uiState.value.clientQuery.trim()
        if (raw.isBlank() || _uiState.value.isQuickCreatingPerson) return
        viewModelScope.launch {
            _uiState.update { it.copy(isQuickCreatingPerson = true, personError = null) }
            val result = quickCreatePerson(raw)
            if (result.isSuccess) {
                val newId = result.getOrThrow()
                _uiState.update { s ->
                    recalculate(
                        s.copy(
                            isQuickCreatingPerson = false,
                            personId = newId,
                            clientQuery = "",
                            personError = null
                        ),
                        syncInstallmentField = false
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        isQuickCreatingPerson = false,
                        personError = result.exceptionOrNull()?.message ?: "Não foi possível cadastrar o cliente."
                    )
                }
            }
        }
    }

    fun onStartDateChange(value: String) = updateForm(syncInstallmentField = false) {
        it.copy(startDate = value, startDateError = null, submitError = null)
    }

    fun onNotesChange(value: String) = updateForm(syncInstallmentField = false) {
        it.copy(notes = value)
    }

    fun onPrincipalChange(value: String) = updateForm(syncInstallmentField = true) {
        it.copy(
            principal = value,
            principalError = null,
            desiredInstallmentNote = null,
            desiredInstallmentError = null,
            submitError = null
        )
    }

    fun onInstallmentCountChange(value: String) = updateForm(syncInstallmentField = true) {
        it.copy(
            installmentCount = value.filter { ch -> ch.isDigit() },
            installmentCountError = null,
            desiredInstallmentNote = null,
            desiredInstallmentError = null,
            submitError = null
        )
    }

    fun toggleInterestType() {
        val next = if (_uiState.value.interestType == InterestType.PERCENTAGE) {
            InterestType.FIXED
        } else {
            InterestType.PERCENTAGE
        }
        selectInterestType(next)
    }

    fun selectInterestType(type: InterestType) = updateForm(syncInstallmentField = true) {
        it.copy(
            interestType = type,
            interestValueError = null,
            desiredInstallmentNote = null,
            desiredInstallmentError = null
        )
    }

    fun onInterestValueChange(value: String) = updateForm(syncInstallmentField = true) {
        it.copy(
            interestValue = value,
            interestValueError = null,
            desiredInstallmentNote = null,
            desiredInstallmentError = null,
            submitError = null
        )
    }

    fun selectFrequency(frequency: InterestFrequency) = updateForm(syncInstallmentField = false) {
        it.copy(frequency = frequency, customDaysError = null, submitError = null)
    }

    fun onCustomDaysChange(value: String) = updateForm(syncInstallmentField = false) {
        it.copy(customDays = value.filter { ch -> ch.isDigit() }, customDaysError = null, submitError = null)
    }

    fun onFirstDueDateChange(value: String) = updateForm(syncInstallmentField = false) {
        it.copy(firstDueDate = value, firstDueDateError = null, submitError = null)
    }

    fun selectReceiptMode(mode: ReceiptMode) = updateForm(syncInstallmentField = false) {
        val nextInterest = if (mode == ReceiptMode.PRINCIPAL_ONLY && it.interestValue.isBlank()) "0" else it.interestValue
        it.copy(
            receiptMode = mode,
            interestValue = nextInterest,
            receiptAmountError = null,
            interestValueError = null,
            desiredInstallmentNote = null,
            desiredInstallmentError = null,
            submitError = null
        )
    }

    fun onPrincipalInstallmentChange(value: String) = updateForm(syncInstallmentField = false) {
        it.copy(principalInstallment = value, receiptAmountError = null, submitError = null)
    }

    fun onFreeAmountChange(value: String) = updateForm(syncInstallmentField = false) {
        it.copy(freeAmount = value, receiptAmountError = null, submitError = null)
    }

    /**
     * Campo bidirecional (Juros ⇄ Parcela): ao digitar a parcela desejada, calcula automaticamente
     * os juros compatíveis via camada Domain, mantendo o texto digitado intacto para edição fluida.
     */
    fun onDesiredInstallmentChange(value: String) {
        _uiState.update { current ->
            val updated = current.copy(
                desiredInstallment = value,
                desiredInstallmentError = null,
                desiredInstallmentNote = null,
                submitError = null
            )
            if (value.isBlank()) {
                recalculate(updated, syncInstallmentField = false)
            } else {
                solveFromDesiredInstallment(updated, silentIfIncomplete = true)
            }
        }
    }

    fun applyDesiredInstallment() {
        _uiState.update { current -> solveFromDesiredInstallment(current, silentIfIncomplete = false) }
    }

    private fun solveFromDesiredInstallment(s: AddLoanUiState, silentIfIncomplete: Boolean): AddLoanUiState {
        val principalCents = InputParser.parseMoneyToCents(s.principal)
        val desiredCents = InputParser.parseMoneyToCents(s.desiredInstallment)
        val count = s.installmentCount.trim().toIntOrNull()

        if (silentIfIncomplete && (principalCents == null || principalCents <= 0 || desiredCents == null || desiredCents <= 0 || count == null || count <= 0)) {
            return s
        }

        return when (
            val result = simulateLoan.solveDesiredInstallment(
                principalCents = principalCents ?: 0L,
                desiredInstallmentCents = desiredCents ?: 0L,
                installmentCount = count,
                chargeModel = s.chargeModel,
                interestType = s.interestType,
                receiptMode = s.receiptMode
            )
        ) {
            is DesiredInstallmentResult.Unsupported -> s.copy(
                desiredInstallmentError = result.reason,
                desiredInstallmentNote = null
            )
            is DesiredInstallmentResult.Solved -> {
                val formattedInterest = when {
                    result.rateBps != null -> formatDecimalPtBr(BigDecimal.valueOf(result.rateBps.toLong(), 2))
                    result.fixedInterestCents != null -> formatDecimalPtBr(BigDecimal.valueOf(result.fixedInterestCents, 2))
                    else -> s.interestValue
                }
                val candidate = s.copy(
                    interestValue = formattedInterest,
                    interestValueError = null,
                    desiredInstallmentError = null,
                    receiptAmountError = null
                )
                val simulated = recalculate(candidate, syncInstallmentField = false)
                val exactCents = simulated.simulation?.estimatedInstallmentCents
                val note = if (exactCents != null && desiredCents != null && exactCents != desiredCents) {
                    "Taxa ajustada para 2 casas decimais (parcela exata: ${exactCents.formatBrl()})."
                } else {
                    null
                }
                simulated.copy(desiredInstallmentNote = note)
            }
        }
    }

    fun requestConfirm() {
        val validated = validateFields(_uiState.value)
        _uiState.value = validated
        if (hasFieldErrors(validated)) return

        val parsed = LoanFormParser.parse(validated.toLoanForm())
        if (parsed is ParseResult.Error) {
            _uiState.update { it.copy(submitError = parsed.message) }
            return
        }
        val loan = (parsed as ParseResult.Ok).loan
        val person = validated.persons.firstOrNull { it.id == loan.personId }
        val domainError = LoanValidator.validate(loan, person)
        if (domainError != null) {
            _uiState.update { it.copy(submitError = domainError) }
            return
        }
        _uiState.update { it.copy(submitError = null, showConfirmDialog = true) }
    }

    fun dismissConfirm() {
        _uiState.update { it.copy(showConfirmDialog = false) }
    }

    fun confirmCreate() {
        val state = _uiState.value
        val parsed = LoanFormParser.parse(state.toLoanForm())
        if (parsed is ParseResult.Error) {
            _uiState.update { it.copy(showConfirmDialog = false, submitError = parsed.message) }
            return
        }
        val loan = (parsed as ParseResult.Ok).loan
        viewModelScope.launch {
            _uiState.update { it.copy(showConfirmDialog = false, isSaving = true, submitError = null) }
            val result = createLoan(loan)
            if (result.isSuccess) {
                onReminderSync()
                _uiState.update { it.copy(isSaving = false, createdLoanId = result.getOrNull()) }
            } else {
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        submitError = result.exceptionOrNull()?.message ?: "Não foi possível salvar o empréstimo."
                    )
                }
            }
        }
    }

    fun consumeCreated() {
        _uiState.update { it.copy(createdLoanId = null) }
    }

    private fun updateForm(syncInstallmentField: Boolean, transform: (AddLoanUiState) -> AddLoanUiState) {
        _uiState.update { current -> recalculate(transform(current), syncInstallmentField = syncInstallmentField) }
    }

    private fun recalculate(state: AddLoanUiState, syncInstallmentField: Boolean): AddLoanUiState {
        val formForSim = state.toLoanForm().copy(personId = state.personId ?: 1L)
        val sim = when (val parsed = LoanFormParser.parse(formForSim)) {
            is ParseResult.Ok -> {
                if (LoanValidator.validate(parsed.loan) == null) simulateLoan(parsed.loan) else null
            }
            is ParseResult.Error -> null
        }
        val syncedInstallment = if (syncInstallmentField && state.creationMode.supportsDesiredInstallment) {
            sim?.estimatedInstallmentCents?.let { formatMoneyInput(it) } ?: ""
        } else {
            state.desiredInstallment
        }
        return state.copy(simulation = sim, desiredInstallment = syncedInstallment)
    }

    private fun validateFields(s: AddLoanUiState): AddLoanUiState {
        val selectedPerson = s.persons.firstOrNull { it.id == s.personId }
        val personErr = when {
            s.personId == null -> "Selecione um cliente."
            selectedPerson != null && !selectedPerson.isActive -> LoanValidator.INACTIVE_PERSON_MESSAGE
            else -> null
        }
        val principalCents = InputParser.parseMoneyToCents(s.principal)
        val principalErr = when {
            s.principal.isBlank() -> "Informe o valor do crédito."
            principalCents == null || principalCents <= 0 -> "Valor emprestado inválido."
            principalCents > LoanValidator.MAX_CENTS -> "O valor emprestado excede o limite permitido."
            else -> null
        }
        val countInt = s.installmentCount.trim().toIntOrNull()
        val countErr = when {
            s.creationMode.usesInstallments && s.installmentCount.isBlank() -> "Informe a quantidade de parcelas."
            s.installmentCount.isNotBlank() && (countInt == null || countInt !in 1..LoanValidator.MAX_INSTALLMENTS) ->
                "Informe entre 1 e ${LoanValidator.MAX_INSTALLMENTS} parcelas."
            else -> null
        }
        val interestRequired = s.receiptMode != ReceiptMode.PRINCIPAL_ONLY
        val interestErr = if (!interestRequired) null else when (s.interestType) {
            InterestType.FIXED -> when {
                s.interestValue.isBlank() -> "Informe os juros (ou 0)."
                InputParser.parseMoneyToCents(s.interestValue) == null -> "Valor dos juros inválido."
                else -> null
            }
            InterestType.PERCENTAGE -> when {
                s.interestValue.isBlank() -> "Informe a taxa (ou 0)."
                InputParser.parsePercentToBps(s.interestValue) == null -> "Taxa percentual inválida."
                else -> null
            }
        }
        val customDaysErr = if (s.frequency == InterestFrequency.CUSTOM) {
            val d = s.customDays.trim().toIntOrNull()
            if (d == null || d <= 0) "Informe o intervalo em dias." else null
        } else null

        val start = InputParser.parseDate(s.startDate)
        val due = InputParser.parseDate(s.firstDueDate)
        val startErr = if (start == null) "Data inválida." else null
        val dueErr = when {
            due == null -> "Data inválida."
            start != null && due.isBefore(start) -> "Anterior à data do crédito."
            else -> null
        }
        val receiptErr = when (s.receiptMode) {
            ReceiptMode.INTEREST_ONLY -> null
            ReceiptMode.PRINCIPAL_ONLY, ReceiptMode.INTEREST_AND_PRINCIPAL -> {
                if (s.creationMode.usesInstallments && countInt != null && countInt > 0) null
                else {
                    val v = InputParser.parseMoneyToCents(s.principalInstallment)
                    if (v == null || v <= 0) "Informe o principal por vencimento." else null
                }
            }
            ReceiptMode.FREE -> {
                val v = InputParser.parseMoneyToCents(s.freeAmount)
                if (v == null || v <= 0) "Informe o valor combinado por vencimento." else null
            }
        }

        return s.copy(
            personError = personErr,
            principalError = principalErr,
            installmentCountError = countErr,
            interestValueError = interestErr,
            customDaysError = customDaysErr,
            startDateError = startErr,
            firstDueDateError = dueErr,
            receiptAmountError = receiptErr
        )
    }

    private fun hasFieldErrors(s: AddLoanUiState): Boolean = listOf(
        s.personError, s.principalError, s.installmentCountError, s.interestValueError,
        s.customDaysError, s.startDateError, s.firstDueDateError, s.receiptAmountError
    ).any { it != null }

    private fun AddLoanUiState.toLoanForm() = LoanForm(
        personId = personId,
        principal = principal,
        type = interestType,
        interestValue = if (receiptMode == ReceiptMode.PRINCIPAL_ONLY && interestValue.isBlank()) "0" else interestValue,
        frequency = frequency,
        customDays = customDays,
        startDate = startDate,
        firstDueDate = firstDueDate,
        notes = notes,
        mode = receiptMode,
        installment = if (creationMode.usesInstallments) "" else principalInstallment,
        freeAmount = freeAmount,
        chargeModel = chargeModel,
        installmentCount = if (creationMode.usesInstallments) installmentCount else ""
    )

    private fun formatMoneyInput(cents: Long): String =
        BigDecimal.valueOf(cents, 2).toPlainString().replace('.', ',')

    private fun formatDecimalPtBr(value: BigDecimal): String =
        value.stripTrailingZeros().let { v ->
            val plain = if (v.scale() <= 0) v.setScale(0).toPlainString() else v.toPlainString()
            plain.replace('.', ',')
        }
}
