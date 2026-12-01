package com.controlecredito.feature.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.controlecredito.domain.calendar.DueItem
import com.controlecredito.domain.calendar.DueStatus
import com.controlecredito.domain.model.LoanStatus
import com.controlecredito.domain.model.LoanSummary
import com.controlecredito.domain.model.PersonSummary
import com.controlecredito.domain.model.ThemeMode
import com.controlecredito.domain.report.GeneralReport
import com.controlecredito.domain.report.PeriodFilter
import com.controlecredito.domain.report.ReportPeriods
import com.controlecredito.domain.usecase.ObserveGeneralReportUseCase
import com.controlecredito.domain.usecase.ObserveLoansUseCase
import com.controlecredito.domain.usecase.ObserveOpenDueUseCase
import com.controlecredito.domain.usecase.ObservePersonSummariesUseCase
import com.controlecredito.domain.usecase.ObserveThemeModeUseCase
import com.controlecredito.domain.usecase.SetThemeModeUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class DashboardUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val report: GeneralReport? = null,
    val upcomingDues: List<DueItem> = emptyList(),
    val overdueCount: Int = 0,
    val activePersonsCount: Int = 0,
    val totalPersonsCount: Int = 0,
    val activeLoansCount: Int = 0,
    val totalLoansCount: Int = 0,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val searchQuery: String = "",
    val personSummaries: List<PersonSummary> = emptyList(),
    val allLoans: List<LoanSummary> = emptyList()
) {
    val searchMatchingClients: List<PersonSummary>
        get() {
            val q = searchQuery.trim()
            if (q.isEmpty()) return emptyList()
            return personSummaries
                .filter {
                    it.person.name.contains(q, ignoreCase = true) ||
                        (it.person.phone?.contains(q, ignoreCase = true) == true)
                }
                .sortedByDescending { it.lastActivityAt }
                .take(6)
        }

    val searchMatchingLoans: List<LoanSummary>
        get() {
            val q = searchQuery.trim()
            if (q.isEmpty()) return emptyList()
            return allLoans
                .filter { it.personName.contains(q, ignoreCase = true) }
                .take(6)
        }
}

@HiltViewModel
class DashboardViewModel(
    private val observeGeneralReport: ObserveGeneralReportUseCase,
    private val observeOpenDue: ObserveOpenDueUseCase,
    private val observeLoans: ObserveLoansUseCase,
    private val observePersonSummaries: ObservePersonSummariesUseCase,
    private val observeThemeMode: ObserveThemeModeUseCase,
    private val setThemeMode: SetThemeModeUseCase,
    private val todayProvider: () -> LocalDate = { LocalDate.now() }
) : ViewModel() {

    @Inject
    constructor(
        observeGeneralReport: ObserveGeneralReportUseCase,
        observeOpenDue: ObserveOpenDueUseCase,
        observeLoans: ObserveLoansUseCase,
        observePersonSummaries: ObservePersonSummariesUseCase,
        observeThemeMode: ObserveThemeModeUseCase,
        setThemeMode: SetThemeModeUseCase
    ) : this(observeGeneralReport, observeOpenDue, observeLoans, observePersonSummaries, observeThemeMode, setThemeMode, { LocalDate.now() })

    private val _uiState = MutableStateFlow(DashboardUiState())
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun retry() {
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        load()
    }

    fun onSearchQueryChange(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun cycleThemeMode() {
        val next = when (_uiState.value.themeMode) {
            ThemeMode.DARK -> ThemeMode.LIGHT
            ThemeMode.LIGHT -> ThemeMode.SYSTEM
            ThemeMode.SYSTEM -> ThemeMode.DARK
        }
        viewModelScope.launch { setThemeMode(next) }
    }

    private fun load() {
        val today = todayProvider()
        val monthPeriod = ReportPeriods.resolve(PeriodFilter.CURRENT_MONTH, today)!!
        viewModelScope.launch {
            combine(
                observeGeneralReport(monthPeriod, today),
                observeOpenDue(),
                observeLoans(),
                observePersonSummaries(),
                observeThemeMode()
            ) { report, dues, loans, summaries, theme ->
                val sortedDues = dues.sortedBy { it.dueDate }
                DashboardUiState(
                    isLoading = false,
                    errorMessage = null,
                    report = report,
                    upcomingDues = sortedDues.take(5),
                    overdueCount = sortedDues.count { it.status(today) == DueStatus.OVERDUE },
                    activePersonsCount = summaries.count { it.person.isActive },
                    totalPersonsCount = summaries.size,
                    activeLoansCount = loans.count { it.status == LoanStatus.ACTIVE },
                    totalLoansCount = loans.size,
                    themeMode = theme,
                    searchQuery = _uiState.value.searchQuery,
                    personSummaries = summaries,
                    allLoans = loans
                )
            }
                .catch {
                    _uiState.update { s -> s.copy(isLoading = false, errorMessage = "Não foi possível carregar o painel financeiro.") }
                }
                .collect { newState -> _uiState.value = newState }
        }
    }
}
