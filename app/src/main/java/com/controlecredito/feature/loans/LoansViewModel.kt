package com.controlecredito.feature.loans

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.controlecredito.core.common.InputParser
import com.controlecredito.core.common.formatBrl
import com.controlecredito.data.notification.ReminderScheduler
import com.controlecredito.domain.model.LoanDueItem
import com.controlecredito.domain.model.LoanStatus
import com.controlecredito.domain.model.LoanSummary
import com.controlecredito.domain.model.PaymentRecord
import com.controlecredito.domain.model.Person
import com.controlecredito.domain.usecase.CreateLoanUseCase
import com.controlecredito.domain.usecase.ObserveLoanDueScheduleUseCase
import com.controlecredito.domain.usecase.ObserveLoansUseCase
import com.controlecredito.domain.usecase.ObservePaymentsUseCase
import com.controlecredito.domain.usecase.ObservePersonsUseCase
import com.controlecredito.domain.usecase.PayInterestUseCase
import com.controlecredito.domain.usecase.PayPrincipalUseCase
import com.controlecredito.domain.usecase.PayoffLoanUseCase
import com.controlecredito.domain.usecase.ReceiveCommitmentUseCase
import com.controlecredito.domain.usecase.RenegotiateUseCase
import com.controlecredito.domain.usecase.ReverseLastPaymentUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class LoanListFilter(val label: String) {
    ALL("Todos"),
    ACTIVE("Ativos"),
    PAID("Quitados")
}

enum class QuickPaymentKind(val title: String) {
    INSTALLMENT("Receber parcela"),
    INTEREST_ONLY("Somente juros"),
    PAYOFF("Quitar dívida")
}

data class QuickPaymentPrompt(
    val loanId: Long,
    val personName: String,
    val kind: QuickPaymentKind,
    val amountCents: Long,
    val detail: String
)

data class LoansUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val allLoans: List<LoanSummary> = emptyList(),
    val persons: List<Person> = emptyList(),
    val filter: LoanListFilter = LoanListFilter.ALL,
    val searchQuery: String = "",
    val selectedLoanId: Long? = null,
    val pendingQuickPayment: QuickPaymentPrompt? = null,
    val isProcessingQuickPayment: Boolean = false,
    val feedbackMessage: String? = null,
    val actionErrorMessage: String? = null
) {
    val visibleLoans: List<LoanSummary>
        get() {
            val q = searchQuery.trim()
            return allLoans.filter { loan ->
                val matchesFilter = when (filter) {
                    LoanListFilter.ALL -> true
                    LoanListFilter.ACTIVE -> loan.status != LoanStatus.PAID && loan.status != LoanStatus.CANCELED
                    LoanListFilter.PAID -> loan.status == LoanStatus.PAID
                }
                val matchesQuery = q.isEmpty() || loan.personName.contains(q, ignoreCase = true)
                matchesFilter && matchesQuery
            }
        }
}

@HiltViewModel
class LoansViewModel(
    private val observeLoans: ObserveLoansUseCase,
    private val observePersons: ObservePersonsUseCase,
    private val observePayments: ObservePaymentsUseCase,
    private val observeDueSchedule: ObserveLoanDueScheduleUseCase,
    private val createLoan: CreateLoanUseCase,
    private val payInterest: PayInterestUseCase,
    private val payPrincipal: PayPrincipalUseCase,
    private val reverseLast: ReverseLastPaymentUseCase,
    private val receiveCommitment: ReceiveCommitmentUseCase,
    private val payoffLoan: PayoffLoanUseCase,
    private val renegotiate: RenegotiateUseCase,
    private val onReminderSync: () -> Unit
) : ViewModel() {

    @Inject
    constructor(
        observeLoans: ObserveLoansUseCase,
        observePersons: ObservePersonsUseCase,
        observePayments: ObservePaymentsUseCase,
        observeDueSchedule: ObserveLoanDueScheduleUseCase,
        createLoan: CreateLoanUseCase,
        payInterest: PayInterestUseCase,
        payPrincipal: PayPrincipalUseCase,
        reverseLast: ReverseLastPaymentUseCase,
        receiveCommitment: ReceiveCommitmentUseCase,
        payoffLoan: PayoffLoanUseCase,
        renegotiate: RenegotiateUseCase,
        @ApplicationContext appContext: Context
    ) : this(
        observeLoans, observePersons, observePayments, observeDueSchedule, createLoan,
        payInterest, payPrincipal, reverseLast, receiveCommitment, payoffLoan, renegotiate,
        { ReminderScheduler.syncNow(appContext) }
    )

    private val _uiState = MutableStateFlow(LoansUiState())
    val uiState: StateFlow<LoansUiState> = _uiState.asStateFlow()

    val loans: StateFlow<List<LoanSummary>> = _uiState
        .map { it.allLoans }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val persons: StateFlow<List<Person>> = _uiState
        .map { it.persons }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        load()
    }

    fun retry() {
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        load()
    }

    fun setFilter(filter: LoanListFilter) {
        _uiState.update { it.copy(filter = filter) }
    }

    fun onSearchQueryChange(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun selectLoan(loanId: Long?) {
        _uiState.update { it.copy(selectedLoanId = loanId) }
    }

    fun clearFeedback() {
        _uiState.update { it.copy(feedbackMessage = null, actionErrorMessage = null) }
    }

    // ---- Atalhos de recebimento em 1 clique com confirmação rápida ----

    fun requestReceiveInstallment(loan: LoanSummary) {
        val amount = loan.nextReceiptCents
        if (amount <= 0) return
        val breakdown = buildList {
            if (loan.nextInterestCents > 0) add("Juros ${loan.nextInterestCents.formatBrl()}")
            if (loan.nextPrincipalCents > 0) add("Principal ${loan.nextPrincipalCents.formatBrl()}")
        }.joinToString(" + ")
        val detail = "Registrar recebimento da parcela prevista para ${loan.personName}?\n\n" +
            "Valor: ${amount.formatBrl()}" + if (breakdown.isNotEmpty()) "\n($breakdown)" else ""
        _uiState.update {
            it.copy(
                pendingQuickPayment = QuickPaymentPrompt(loan.id, loan.personName, QuickPaymentKind.INSTALLMENT, amount, detail),
                feedbackMessage = null,
                actionErrorMessage = null
            )
        }
    }

    fun requestPayInterestOnly(loan: LoanSummary) {
        val amount = loan.nextInterestCents
        if (amount <= 0) return
        val detail = "Registrar pagamento somente dos juros para ${loan.personName}?\n\n" +
            "Valor: ${amount.formatBrl()}\nO principal em aberto (${loan.principalRemainingCents.formatBrl()}) será mantido."
        _uiState.update {
            it.copy(
                pendingQuickPayment = QuickPaymentPrompt(loan.id, loan.personName, QuickPaymentKind.INTEREST_ONLY, amount, detail),
                feedbackMessage = null,
                actionErrorMessage = null
            )
        }
    }

    fun requestPayoffDebt(loan: LoanSummary) {
        val total = loan.totalDebtCents
        if (total <= 0) return
        val detail = "Registrar quitação integral da dívida de ${loan.personName}?\n\n" +
            "Total para quitação: ${total.formatBrl()}\n" +
            "(Principal ${loan.principalRemainingCents.formatBrl()} + Juros ${loan.pendingInterestCents.formatBrl()})"
        _uiState.update {
            it.copy(
                pendingQuickPayment = QuickPaymentPrompt(loan.id, loan.personName, QuickPaymentKind.PAYOFF, total, detail),
                feedbackMessage = null,
                actionErrorMessage = null
            )
        }
    }

    fun dismissQuickPayment() {
        _uiState.update { it.copy(pendingQuickPayment = null) }
    }

    fun confirmQuickPayment() {
        val prompt = _uiState.value.pendingQuickPayment ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(pendingQuickPayment = null, isProcessingQuickPayment = true, feedbackMessage = null, actionErrorMessage = null) }
            val result = when (prompt.kind) {
                QuickPaymentKind.INSTALLMENT -> receiveCommitment(prompt.loanId, prompt.amountCents)
                QuickPaymentKind.INTEREST_ONLY -> payInterest(prompt.loanId, prompt.amountCents)
                QuickPaymentKind.PAYOFF -> payoffLoan(prompt.loanId)
            }
            val err = synced(result.exceptionOrNull()?.message)
            _uiState.update {
                if (err == null) {
                    it.copy(
                        isProcessingQuickPayment = false,
                        feedbackMessage = "${prompt.kind.title}: ${prompt.amountCents.formatBrl()} registrado para ${prompt.personName}."
                    )
                } else {
                    it.copy(
                        isProcessingQuickPayment = false,
                        actionErrorMessage = err
                    )
                }
            }
        }
    }

    private fun load() {
        viewModelScope.launch {
            combine(observeLoans(), observePersons()) { loanList, personList -> loanList to personList }
                .catch {
                    _uiState.update { it.copy(isLoading = false, errorMessage = "Não foi possível carregar os empréstimos.") }
                }
                .collect { (loanList, personList) ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = null,
                            allLoans = loanList,
                            persons = personList
                        )
                    }
                }
        }
    }

    fun payments(loanId: Long): Flow<List<PaymentRecord>> = observePayments(loanId)

    fun dueSchedule(loanId: Long): Flow<List<LoanDueItem>> = observeDueSchedule(loanId)

    /** [onResult] recebe null em caso de sucesso, ou a mensagem de erro. */
    fun create(form: LoanForm, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            when (val parsed = LoanFormParser.parse(form)) {
                is ParseResult.Error -> onResult(parsed.message)
                is ParseResult.Ok -> onResult(synced(createLoan(parsed.loan).exceptionOrNull()?.message))
            }
        }
    }

    fun payInterest(loanId: Long, amountText: String, onResult: (String?) -> Unit) = pay(amountText, onResult) {
        payInterest(loanId, it).exceptionOrNull()?.message
    }

    fun payPrincipal(loanId: Long, amountText: String, onResult: (String?) -> Unit) = pay(amountText, onResult) {
        payPrincipal(loanId, it).exceptionOrNull()?.message
    }

    fun receive(loanId: Long, amountText: String, onResult: (String?) -> Unit) = pay(amountText, onResult) {
        receiveCommitment(loanId, it).exceptionOrNull()?.message
    }

    fun renegotiate(loanId: Long, form: RenegotiationForm, onResult: (String?) -> Unit) {
        when (val parsed = RenegotiationFormParser.parse(form)) {
            is RenegotiationParse.Error -> onResult(parsed.message)
            is RenegotiationParse.Ok -> viewModelScope.launch {
                onResult(synced(renegotiate(loanId, parsed.request).exceptionOrNull()?.message))
            }
        }
    }

    fun reverseLastPayment(loanId: Long, onResult: (String?) -> Unit) {
        viewModelScope.launch { onResult(synced(reverseLast(loanId).exceptionOrNull()?.message)) }
    }

    /** Após uma operação bem-sucedida, recalcula os lembretes (30/15/7 dias). */
    private fun synced(error: String?): String? {
        if (error == null) onReminderSync()
        return error
    }

    private fun pay(text: String, onResult: (String?) -> Unit, block: suspend (Long) -> String?) {
        val cents = InputParser.parseMoneyToCents(text)
        if (cents == null || cents <= 0) { onResult("Informe um valor válido."); return }
        viewModelScope.launch { onResult(synced(block(cents))) }
    }
}
