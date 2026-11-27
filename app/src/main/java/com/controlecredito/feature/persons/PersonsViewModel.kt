package com.controlecredito.feature.persons

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.controlecredito.domain.model.Person
import com.controlecredito.domain.repository.DeletePersonResult
import com.controlecredito.domain.repository.PERSON_DELETE_BLOCKED_MESSAGE
import com.controlecredito.domain.usecase.DeletePersonUseCase
import com.controlecredito.domain.usecase.ObservePersonsUseCase
import com.controlecredito.domain.usecase.ObservePersonsWithLoansUseCase
import com.controlecredito.domain.usecase.SavePersonUseCase
import com.controlecredito.domain.usecase.SetPersonActiveUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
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

enum class PersonFilter(val label: String) {
    ALL("Todos"),
    ACTIVE("Ativos"),
    INACTIVE("Inativos")
}

data class PersonItemUi(
    val person: Person,
    val statusLabel: String,
    val canDelete: Boolean,
    val canInactivate: Boolean,
    val canReactivate: Boolean,
    val deleteBlockedReason: String?
)

data class PersonsUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val allItems: List<PersonItemUi> = emptyList(),
    val query: String = "",
    val filter: PersonFilter = PersonFilter.ALL
) {
    val visibleItems: List<PersonItemUi>
        get() = allItems.filter { item ->
            val matchesFilter = when (filter) {
                PersonFilter.ALL -> true
                PersonFilter.ACTIVE -> item.person.isActive
                PersonFilter.INACTIVE -> !item.person.isActive
            }
            val q = query.trim()
            val matchesQuery = q.isEmpty() ||
                item.person.name.contains(q, ignoreCase = true) ||
                (item.person.phone?.contains(q, ignoreCase = true) == true)
            matchesFilter && matchesQuery
        }
}

@HiltViewModel
class PersonsViewModel @Inject constructor(
    private val observePersons: ObservePersonsUseCase,
    private val observePersonsWithLoans: ObservePersonsWithLoansUseCase,
    private val savePerson: SavePersonUseCase,
    private val deletePerson: DeletePersonUseCase,
    private val setPersonActive: SetPersonActiveUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(PersonsUiState())
    val uiState: StateFlow<PersonsUiState> = _uiState.asStateFlow()

    val items: StateFlow<List<PersonItemUi>> = _uiState
        .map { it.allItems }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        load()
    }

    fun retry() {
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        load()
    }

    fun onQueryChange(value: String) {
        _uiState.update { it.copy(query = value) }
    }

    fun onFilterChange(filter: PersonFilter) {
        _uiState.update { it.copy(filter = filter) }
    }

    private fun load() {
        viewModelScope.launch {
            combine(observePersons(), observePersonsWithLoans()) { list, idsWithLoans ->
                list.map { p ->
                    val hasLoans = p.id in idsWithLoans
                    PersonItemUi(
                        person = p,
                        statusLabel = if (p.isActive) "Ativo" else "Inativo",
                        canDelete = !hasLoans,
                        canInactivate = hasLoans && p.isActive,
                        canReactivate = !p.isActive,
                        deleteBlockedReason = if (hasLoans) PERSON_DELETE_BLOCKED_MESSAGE else null
                    )
                }
            }
                .catch {
                    _uiState.update { it.copy(isLoading = false, errorMessage = "Não foi possível carregar os clientes.") }
                }
                .collect { mapped ->
                    _uiState.update { it.copy(isLoading = false, errorMessage = null, allItems = mapped) }
                }
        }
    }

    fun save(person: Person, onDone: (Boolean) -> Unit) {
        viewModelScope.launch { onDone(savePerson(person)) }
    }

    fun delete(personId: Long, onResult: (DeletePersonResult) -> Unit) {
        viewModelScope.launch { onResult(deletePerson(personId)) }
    }

    fun inactivate(personId: Long, onDone: (Boolean) -> Unit) {
        viewModelScope.launch { onDone(setPersonActive(personId, false)) }
    }

    fun reactivate(personId: Long, onDone: (Boolean) -> Unit) {
        viewModelScope.launch { onDone(setPersonActive(personId, true)) }
    }
}
