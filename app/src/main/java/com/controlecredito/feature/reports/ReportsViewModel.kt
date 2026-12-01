package com.controlecredito.feature.reports

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.controlecredito.core.common.InputParser
import com.controlecredito.domain.model.Person
import com.controlecredito.domain.report.GeneralReport
import com.controlecredito.domain.report.PeriodFilter
import com.controlecredito.domain.report.PersonReport
import com.controlecredito.domain.report.ReportPeriod
import com.controlecredito.domain.report.ReportPeriods
import com.controlecredito.domain.usecase.ObserveGeneralReportUseCase
import com.controlecredito.domain.usecase.ObservePersonReportUseCase
import com.controlecredito.domain.usecase.ObservePersonsUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class ReportsUiState(
    val isLoadingGeneral: Boolean = true,
    val generalError: String? = null,
    val filter: PeriodFilter = PeriodFilter.CURRENT_MONTH,
    val customStart: String = "",
    val customEnd: String = "",
    val period: ReportPeriod? = ReportPeriods.resolve(PeriodFilter.CURRENT_MONTH, LocalDate.now()),
    val general: GeneralReport? = null,
    val persons: List<Person> = emptyList(),
    val selectedPersonId: Long? = null,
    val personReport: PersonReport? = null,
    val personError: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ReportsViewModel(
    private val observeGeneral: ObserveGeneralReportUseCase,
    private val observePerson: ObservePersonReportUseCase,
    private val observePersons: ObservePersonsUseCase,
    private val todayProvider: () -> LocalDate = { LocalDate.now() }
) : ViewModel() {

    @Inject
    constructor(
        observeGeneral: ObserveGeneralReportUseCase,
        observePerson: ObservePersonReportUseCase,
        observePersons: ObservePersonsUseCase
    ) : this(observeGeneral, observePerson, observePersons, { LocalDate.now() })

    private val _filter = MutableStateFlow(PeriodFilter.CURRENT_MONTH)
    private val _customStart = MutableStateFlow("")
    private val _customEnd = MutableStateFlow("")
    private val _selectedId = MutableStateFlow<Long?>(null)

    private val _uiState = MutableStateFlow(
        ReportsUiState(period = ReportPeriods.resolve(PeriodFilter.CURRENT_MONTH, todayProvider()))
    )
    val uiState: StateFlow<ReportsUiState> = _uiState.asStateFlow()

    val filter: StateFlow<PeriodFilter> = _filter
    val customStart: StateFlow<String> = _customStart
    val customEnd: StateFlow<String> = _customEnd
    val selected: StateFlow<Long?> = _selectedId
    val period: StateFlow<ReportPeriod?> = _uiState.map { it.period }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReportPeriods.resolve(PeriodFilter.CURRENT_MONTH, todayProvider()))
    val general: StateFlow<GeneralReport?> = _uiState.map { it.general }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val persons: StateFlow<List<Person>> = _uiState.map { it.persons }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val person: StateFlow<PersonReport?> = _uiState.map { it.personReport }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        loadGeneral()
        loadPersons()
        loadSelectedPerson()
    }

    fun setFilter(f: PeriodFilter) {
        _filter.value = f
        _uiState.update { it.copy(filter = f) }
    }

    fun setCustomStart(text: String) {
        _customStart.value = text
        _uiState.update { it.copy(customStart = text) }
    }

    fun setCustomEnd(text: String) {
        _customEnd.value = text
        _uiState.update { it.copy(customEnd = text) }
    }

    fun select(personId: Long) {
        _selectedId.value = personId
        _uiState.update { it.copy(selectedPersonId = personId, personError = null) }
    }

    fun retryGeneral() {
        _uiState.update { it.copy(isLoadingGeneral = true, generalError = null) }
        loadGeneral()
    }

    private fun loadGeneral() {
        viewModelScope.launch {
            combine(_filter, _customStart, _customEnd) { f, s, e ->
                val start = InputParser.parseDate(s)
                val end = InputParser.parseDate(e)
                ReportPeriods.resolve(f, todayProvider(), if (start != null && end != null) ReportPeriod(start, end) else null)
            }
                .flatMapLatest { p ->
                    _uiState.update { it.copy(period = p, isLoadingGeneral = p != null, generalError = null) }
                    if (p == null) flowOf<GeneralReport?>(null)
                    else observeGeneral(p, todayProvider())
                }
                .catch {
                    _uiState.update { it.copy(isLoadingGeneral = false, generalError = "Não foi possível carregar o relatório geral.") }
                }
                .collect { report ->
                    _uiState.update { it.copy(isLoadingGeneral = false, generalError = null, general = report) }
                }
        }
    }

    private fun loadPersons() {
        viewModelScope.launch {
            observePersons()
                .catch {
                    _uiState.update { it.copy(personError = "Não foi possível carregar os clientes.") }
                }
                .collect { list ->
                    _uiState.update { it.copy(persons = list) }
                }
        }
    }

    private fun loadSelectedPerson() {
        viewModelScope.launch {
            _selectedId
                .flatMapLatest { id -> if (id == null) flowOf(null) else observePerson(id) }
                .catch {
                    _uiState.update { it.copy(personError = "Não foi possível carregar o relatório do cliente.") }
                }
                .collect { rep ->
                    _uiState.update { it.copy(personReport = rep, personError = null) }
                }
        }
    }
}
