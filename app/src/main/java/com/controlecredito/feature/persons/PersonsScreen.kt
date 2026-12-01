package com.controlecredito.feature.persons

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.controlecredito.domain.model.Person
import com.controlecredito.domain.model.ThemeMode
import com.controlecredito.domain.repository.DeletePersonResult
import com.controlecredito.ui.components.BadgeTone
import com.controlecredito.ui.components.ConfirmDialog
import com.controlecredito.ui.components.EmptyContent
import com.controlecredito.ui.components.ErrorContent
import com.controlecredito.ui.components.LoadingContent
import com.controlecredito.ui.components.StatusBadge
import com.controlecredito.ui.theme.ControleCreditoTheme

private const val NEW_PERSON = -1L

@Composable
fun PersonsScreen(
    contentPadding: PaddingValues,
    viewModel: PersonsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    PersonsContent(
        state = state,
        contentPadding = contentPadding,
        onQueryChange = viewModel::onQueryChange,
        onFilterChange = viewModel::onFilterChange,
        onRetry = viewModel::retry,
        onSave = viewModel::save,
        onDelete = viewModel::delete,
        onInactivate = viewModel::inactivate,
        onReactivate = viewModel::reactivate
    )
}

@Composable
fun PersonsContent(
    state: PersonsUiState,
    contentPadding: PaddingValues,
    onQueryChange: (String) -> Unit,
    onFilterChange: (PersonFilter) -> Unit,
    onRetry: () -> Unit,
    onSave: (Person, (Boolean) -> Unit) -> Unit,
    onDelete: (Long, (DeletePersonResult) -> Unit) -> Unit,
    onInactivate: (Long, (Boolean) -> Unit) -> Unit,
    onReactivate: (Long, (Boolean) -> Unit) -> Unit
) {
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    val targetItem = when (editing) {
        null -> null
        NEW_PERSON -> PersonItemUi(
            person = Person(name = ""),
            statusLabel = "Ativo",
            canDelete = false,
            canInactivate = false,
            canReactivate = false,
            deleteBlockedReason = null
        )
        else -> state.allItems.firstOrNull { it.person.id == editing }
    }

    Box(Modifier.fillMaxSize().padding(contentPadding)) {
        when {
            state.isLoading -> LoadingContent(message = "Carregando clientes...")
            state.errorMessage != null -> ErrorContent(state.errorMessage, onRetry = onRetry)
            else -> {
                Column(Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Clientes", style = MaterialTheme.typography.headlineSmall)
                        OutlinedTextField(
                            value = state.query,
                            onValueChange = onQueryChange,
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            placeholder = { Text("Buscar por nome ou telefone") },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) }
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PersonFilter.entries.forEach { f ->
                                FilterChip(
                                    selected = state.filter == f,
                                    onClick = { onFilterChange(f) },
                                    label = { Text(f.label) }
                                )
                            }
                        }
                    }

                    val visible = state.visibleItems
                    if (visible.isEmpty()) {
                        EmptyContent(
                            title = if (state.allItems.isEmpty()) "Nenhum cliente cadastrado" else "Nenhum cliente encontrado",
                            description = if (state.allItems.isEmpty()) {
                                "Cadastre clientes para registrar empréstimos e acompanhar o histórico."
                            } else {
                                "Tente ajustar o filtro ou o termo de busca."
                            },
                            actionLabel = if (state.allItems.isEmpty()) "Novo cliente" else null,
                            onAction = if (state.allItems.isEmpty()) { { editing = NEW_PERSON } } else null
                        )
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 88.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(visible, key = { it.person.id }) { item ->
                                val p = item.person
                                Card(
                                    modifier = Modifier.fillMaxWidth().clickable { editing = p.id },
                                    shape = RoundedCornerShape(16.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(p.name, style = MaterialTheme.typography.titleMedium)
                                            p.phone?.let {
                                                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            p.notes?.let {
                                                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                            }
                                        }
                                        StatusBadge(
                                            text = item.statusLabel,
                                            tone = if (p.isActive) BadgeTone.POSITIVE else BadgeTone.DANGER
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { editing = NEW_PERSON },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)
        ) { Icon(Icons.Default.Add, contentDescription = "Novo cliente") }
    }

    targetItem?.let { item ->
        PersonDialog(
            item = item,
            onDismiss = { editing = null },
            onSave = { onSave(it) { ok -> if (ok) editing = null } },
            onDelete = { cb ->
                onDelete(item.person.id) { res ->
                    if (res is DeletePersonResult.Deleted) editing = null
                    cb(res)
                }
            },
            onInactivate = { onInactivate(item.person.id) { ok -> if (ok) editing = null } },
            onReactivate = { onReactivate(item.person.id) { ok -> if (ok) editing = null } }
        )
    }
}

@Composable
private fun PersonDialog(
    item: PersonItemUi,
    onDismiss: () -> Unit,
    onSave: (Person) -> Unit,
    onDelete: ((DeletePersonResult) -> Unit) -> Unit,
    onInactivate: () -> Unit,
    onReactivate: () -> Unit
) {
    val initial = item.person
    var name by rememberSaveable(initial.id) { mutableStateOf(initial.name) }
    var phone by rememberSaveable(initial.id) { mutableStateOf(initial.phone.orEmpty()) }
    var cpf by rememberSaveable(initial.id) { mutableStateOf(initial.cpf.orEmpty()) }
    var notes by rememberSaveable(initial.id) { mutableStateOf(initial.notes.orEmpty()) }
    var confirmDelete by rememberSaveable(initial.id) { mutableStateOf(false) }
    var confirmInactivate by rememberSaveable(initial.id) { mutableStateOf(false) }
    var confirmReactivate by rememberSaveable(initial.id) { mutableStateOf(false) }
    var blockedDeleteMessage by rememberSaveable(initial.id) { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id == 0L) "Novo cliente" else "Editar cliente") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (initial.id != 0L) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Situação:", style = MaterialTheme.typography.titleSmall)
                        StatusBadge(
                            text = item.statusLabel,
                            tone = if (initial.isActive) BadgeTone.POSITIVE else BadgeTone.DANGER
                        )
                    }
                }
                OutlinedTextField(name, { name = it }, label = { Text("Nome") }, singleLine = true, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(phone, { phone = it }, label = { Text("Telefone") }, singleLine = true, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(cpf, { cpf = it }, label = { Text("CPF") }, singleLine = true, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(notes, { notes = it }, label = { Text("Observações") }, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())

                if (initial.id != 0L) {
                    HorizontalDivider(Modifier.padding(vertical = 4.dp))
                    item.deleteBlockedReason?.let { reason ->
                        Text(
                            text = reason,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (item.canDelete) {
                        OutlinedButton(
                            onClick = { confirmDelete = true },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Excluir cliente") }
                    }
                    if (item.canInactivate) {
                        OutlinedButton(
                            onClick = { confirmInactivate = true },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Inativar cliente") }
                    }
                    if (item.canReactivate) {
                        OutlinedButton(
                            onClick = { confirmReactivate = true },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Reativar cliente") }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = { onSave(initial.copy(name = name, phone = phone, cpf = cpf, notes = notes)) }
            ) { Text("Salvar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )

    if (confirmDelete) {
        ConfirmDialog(
            title = "Excluir cliente",
            message = "Deseja excluir definitivamente ${initial.name}? Apenas o cadastro será excluído e os registros de auditoria serão preservados.",
            confirmLabel = "Confirmar",
            isDestructive = true,
            onConfirm = {
                confirmDelete = false
                onDelete { res ->
                    if (res is DeletePersonResult.BlockedHasLoans) {
                        blockedDeleteMessage = res.message
                    }
                }
            },
            onDismiss = { confirmDelete = false }
        )
    }

    if (confirmInactivate) {
        ConfirmDialog(
            title = "Inativar cliente",
            message = "Deseja inativar ${initial.name}? Novos empréstimos serão impedidos, mantendo todo o histórico financeiro preservado.",
            onConfirm = { confirmInactivate = false; onInactivate() },
            onDismiss = { confirmInactivate = false }
        )
    }

    if (confirmReactivate) {
        ConfirmDialog(
            title = "Reativar cliente",
            message = "Deseja reativar ${initial.name}? O cliente voltará a ficar ativo para novos empréstimos.",
            onConfirm = { confirmReactivate = false; onReactivate() },
            onDismiss = { confirmReactivate = false }
        )
    }

    blockedDeleteMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = { blockedDeleteMessage = null },
            title = { Text("Exclusão bloqueada") },
            text = { Text(msg) },
            confirmButton = {
                if (initial.isActive) {
                    TextButton(
                        onClick = {
                            blockedDeleteMessage = null
                            confirmInactivate = true
                        }
                    ) { Text("Inativar cliente") }
                }
            },
            dismissButton = {
                TextButton(onClick = { blockedDeleteMessage = null }) { Text("Fechar") }
            }
        )
    }
}

@Preview(name = "Clientes Escuro", showBackground = true)
@Composable
private fun PersonsDarkPreview() {
    val sample = PersonsUiState(
        isLoading = false,
        allItems = listOf(
            PersonItemUi(Person(1, "Ana Souza", "(11) 99999-0000"), "Ativo", false, true, false, null),
            PersonItemUi(Person(2, "Carlos Lima", "(11) 98888-1111", isActive = false), "Inativo", false, false, true, null)
        )
    )
    ControleCreditoTheme(ThemeMode.DARK) {
        PersonsContent(
            state = sample,
            contentPadding = PaddingValues(0.dp),
            onQueryChange = {}, onFilterChange = {}, onRetry = {},
            onSave = { _, _ -> }, onDelete = { _, _ -> }, onInactivate = { _, _ -> }, onReactivate = { _, _ -> }
        )
    }
}
