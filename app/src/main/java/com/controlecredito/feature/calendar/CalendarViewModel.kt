package com.controlecredito.feature.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.controlecredito.domain.calendar.CalendarMode
import com.controlecredito.domain.calendar.DueItem
import com.controlecredito.domain.usecase.ObserveOpenDueUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class CalendarUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val items: List<DueItem> = emptyList(),
    val mode: CalendarMode = CalendarMode.MONTH,
    val anchor: LocalDate = LocalDate.now()
)

@HiltViewModel
class CalendarViewModel(
    private val observeDue: ObserveOpenDueUseCase,
    private val todayProvider: () -> LocalDate = { LocalDate.now() }
) : ViewModel() {

    @Inject
    constructor(observeDue: ObserveOpenDueUseCase) : this(observeDue, { LocalDate.now() })

    private val _uiState = MutableStateFlow(CalendarUiState(anchor = todayProvider()))
    val uiState: StateFlow<CalendarUiState> = _uiState.asStateFlow()

    val items: StateFlow<List<DueItem>> = _uiState
        .map { it.items }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val mode: StateFlow<CalendarMode> = _uiState
        .map { it.mode }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CalendarMode.MONTH)

    val anchor: StateFlow<LocalDate> = _uiState
        .map { it.anchor }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), todayProvider())

    init {
        load()
    }

    fun retry() {
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        load()
    }

    private fun load() {
        viewModelScope.launch {
            observeDue()
                .catch {
                    _uiState.update { it.copy(isLoading = false, errorMessage = "Não foi possível carregar o calendário.") }
                }
                .collect { dues ->
                    _uiState.update { it.copy(isLoading = false, errorMessage = null, items = dues) }
                }
        }
    }

    fun setMode(m: CalendarMode) {
        _uiState.update { it.copy(mode = m) }
    }

    fun openDay(day: LocalDate) {
        _uiState.update { it.copy(anchor = day, mode = CalendarMode.DAY) }
    }

    fun goToday() {
        _uiState.update { it.copy(anchor = todayProvider()) }
    }

    fun step(direction: Int) {
        _uiState.update { s ->
            val next = when (s.mode) {
                CalendarMode.DAY -> s.anchor.plusDays(direction.toLong())
                CalendarMode.WEEK -> s.anchor.plusWeeks(direction.toLong())
                CalendarMode.MONTH -> s.anchor.plusMonths(direction.toLong())
                CalendarMode.LIST -> s.anchor
            }
            s.copy(anchor = next)
        }
    }
}
