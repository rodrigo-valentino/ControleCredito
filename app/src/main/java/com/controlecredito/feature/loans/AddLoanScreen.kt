package com.controlecredito.feature.loans

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.controlecredito.core.common.InputParser
import com.controlecredito.core.common.formatBrl
import com.controlecredito.domain.finance.LoanSimulation
import com.controlecredito.domain.finance.SimulatedInstallment
import com.controlecredito.domain.model.InterestFrequency
import com.controlecredito.domain.model.InterestType
import com.controlecredito.domain.model.Person
import com.controlecredito.domain.model.PersonSummary
import com.controlecredito.domain.model.ReceiptMode
import com.controlecredito.domain.model.ThemeMode
import com.controlecredito.ui.components.ConfirmDialog
import com.controlecredito.ui.components.DatePickerField
import com.controlecredito.ui.components.ErrorContent
import com.controlecredito.ui.components.LoadingContent
import com.controlecredito.ui.components.MoneyText
import com.controlecredito.ui.components.MoneyTextField
import com.controlecredito.ui.components.SmartClientSelector
import com.controlecredito.ui.theme.ControleCreditoTheme
import java.time.LocalDate

@Composable
fun AddLoanScreen(
    onBack: () -> Unit,
    onCreated: () -> Unit,
    viewModel: AddLoanViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(state.createdLoanId) {
        if (state.createdLoanId != null) {
            viewModel.consumeCreated()
            onCreated()
        }
    }

    AddLoanContent(
        state = state,
        onBack = onBack,
        onRetry = viewModel::retryLoad,
        onSelectCreationMode = viewModel::selectCreationMode,
        onClientQueryChange = viewModel::onClientQueryChange,
        onSelectPerson = viewModel::selectPerson,
        onClearPerson = viewModel::clearSelectedPerson,
        onQuickCreatePerson = viewModel::quickCreateSelectedClient,
        onStartDateChange = viewModel::onStartDateChange,
        onNotesChange = viewModel::onNotesChange,
        onPrincipalChange = viewModel::onPrincipalChange,
        onInstallmentCountChange = viewModel::onInstallmentCountChange,
        onToggleInterestType = viewModel::toggleInterestType,
        onInterestValueChange = viewModel::onInterestValueChange,
        onDesiredInstallmentChange = viewModel::onDesiredInstallmentChange,
        onSelectFrequency = viewModel::selectFrequency,
        onCustomDaysChange = viewModel::onCustomDaysChange,
        onFirstDueDateChange = viewModel::onFirstDueDateChange,
        onSelectReceiptMode = viewModel::selectReceiptMode,
        onPrincipalInstallmentChange = viewModel::onPrincipalInstallmentChange,
        onFreeAmountChange = viewModel::onFreeAmountChange,
        onRequestConfirm = viewModel::requestConfirm,
        onDismissConfirm = viewModel::dismissConfirm,
        onConfirmCreate = viewModel::confirmCreate
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddLoanContent(
    state: AddLoanUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onSelectCreationMode: (LoanCreationMode) -> Unit,
    onClientQueryChange: (String) -> Unit,
    onSelectPerson: (Long) -> Unit,
    onClearPerson: () -> Unit,
    onQuickCreatePerson: () -> Unit,
    onStartDateChange: (String) -> Unit,
    onNotesChange: (String) -> Unit,
    onPrincipalChange: (String) -> Unit,
    onInstallmentCountChange: (String) -> Unit,
    onToggleInterestType: () -> Unit,
    onInterestValueChange: (String) -> Unit,
    onDesiredInstallmentChange: (String) -> Unit,
    onSelectFrequency: (InterestFrequency) -> Unit,
    onCustomDaysChange: (String) -> Unit,
    onFirstDueDateChange: (String) -> Unit,
    onSelectReceiptMode: (ReceiptMode) -> Unit,
    onPrincipalInstallmentChange: (String) -> Unit,
    onFreeAmountChange: (String) -> Unit,
    onRequestConfirm: () -> Unit,
    onDismissConfirm: () -> Unit,
    onConfirmCreate: () -> Unit
) {
    var showModeSheet by rememberSaveable { mutableStateOf(false) }
    var showFrequencySheet by rememberSaveable { mutableStateOf(false) }
    var showNotes by rememberSaveable { mutableStateOf(state.notes.isNotBlank()) }
    var showSchedule by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Adicionar crédito") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
                    }
                }
            )
        }
    ) { padding ->
        when {
            state.isLoading -> LoadingContent(Modifier.padding(padding), message = "Carregando clientes...")
            state.loadError != null -> ErrorContent(state.loadError, Modifier.padding(padding), onRetry = onRetry)
            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // 1. Forma de empréstimo* (no topo, estilo referência)
                    SelectorField(
                        label = "Forma de empréstimo*",
                        value = state.creationMode.title,
                        helper = state.creationMode.description,
                        highlighted = true,
                        onClick = { showModeSheet = true }
                    )

                    // 2. Cliente* (busca inteligente, recentes e cadastro rápido por nome/apelido)
                    SmartClientSelector(
                        query = state.clientQuery,
                        onQueryChange = onClientQueryChange,
                        selectedClient = state.selectedPersonSummary,
                        recentClients = state.recentClients,
                        matchingClients = state.matchingClients,
                        canQuickCreate = state.canQuickCreateClient,
                        isQuickCreating = state.isQuickCreatingPerson,
                        onSelectClient = onSelectPerson,
                        onClearSelection = onClearPerson,
                        onQuickCreate = onQuickCreatePerson,
                        errorText = state.personError
                    )

                    // 3. Valor do crédito
                    MoneyTextField(
                        value = state.principal,
                        onValueChange = onPrincipalChange,
                        label = "Valor*",
                        placeholder = "1.000,00",
                        errorText = state.principalError
                    )

                    // 4. Parcelas (somente para Capital inicial e Cada parcela)
                    if (state.creationMode.usesInstallments) {
                        OutlinedTextField(
                            value = state.installmentCount,
                            onValueChange = onInstallmentCountChange,
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            label = { Text("Parcelas*") },
                            placeholder = { Text("Ex.: 5") },
                            isError = state.installmentCountError != null,
                            supportingText = state.installmentCountError?.let { err ->
                                { Text(err, color = MaterialTheme.colorScheme.error) }
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                        )
                    }

                    // 4b. Opções específicas do Acordo personalizado
                    if (state.creationMode == LoanCreationMode.CUSTOM_AGREEMENT) {
                        CustomAgreementSection(
                            selected = state.receiptMode,
                            onSelect = onSelectReceiptMode,
                            principalInstallment = state.principalInstallment,
                            onPrincipalInstallmentChange = onPrincipalInstallmentChange,
                            freeAmount = state.freeAmount,
                            onFreeAmountChange = onFreeAmountChange,
                            errorText = state.receiptAmountError
                        )
                    }

                    // 5. Juros (com Parcela bidirecional ⇄ quando parcelado)
                    if (state.receiptMode != ReceiptMode.PRINCIPAL_ONLY) {
                        if (state.creationMode.supportsDesiredInstallment) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    InterestCompactField(
                                        value = state.interestValue,
                                        onValueChange = onInterestValueChange,
                                        interestType = state.interestType,
                                        onToggleType = onToggleInterestType,
                                        label = if (state.creationMode == LoanCreationMode.INITIAL_CAPITAL) "Juros totais" else "Juros/parcela",
                                        isError = state.interestValueError != null,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = "⇄",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    OutlinedTextField(
                                        value = state.desiredInstallment,
                                        onValueChange = onDesiredInstallmentChange,
                                        modifier = Modifier.weight(1f),
                                        singleLine = true,
                                        shape = RoundedCornerShape(14.dp),
                                        label = { Text("Parcela") },
                                        placeholder = { Text("Opcional") },
                                        prefix = { Text("R$ ") },
                                        isError = state.desiredInstallmentError != null,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                                    )
                                }
                                state.interestValueError?.let {
                                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                }
                                state.desiredInstallmentError?.let {
                                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                }
                                state.desiredInstallmentNote?.let {
                                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                InterestCompactField(
                                    value = state.interestValue,
                                    onValueChange = onInterestValueChange,
                                    interestType = state.interestType,
                                    onToggleType = onToggleInterestType,
                                    label = "Juros por período*",
                                    isError = state.interestValueError != null,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                state.interestValueError?.let {
                                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }

                    // 6. Frequência de pagamento* (dropdown compacto)
                    SelectorField(
                        label = "Frequência de pagamento*",
                        value = frequencyLabel(state.frequency, state.customDays),
                        highlighted = false,
                        onClick = { showFrequencySheet = true }
                    )
                    if (state.frequency == InterestFrequency.CUSTOM) {
                        OutlinedTextField(
                            value = state.customDays,
                            onValueChange = onCustomDaysChange,
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            label = { Text("Intervalo em dias*") },
                            placeholder = { Text("Ex.: 15") },
                            isError = state.customDaysError != null,
                            supportingText = state.customDaysError?.let { err ->
                                { Text(err, color = MaterialTheme.colorScheme.error) }
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                        )
                    }

                    // 7. Datas lado a lado
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        DatePickerField(
                            value = state.startDate,
                            onValueChange = onStartDateChange,
                            label = "Data",
                            errorText = state.startDateError,
                            modifier = Modifier.weight(1f)
                        )
                        DatePickerField(
                            value = state.firstDueDate,
                            onValueChange = onFirstDueDateChange,
                            label = "1º vencimento",
                            errorText = state.firstDueDateError,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // 8. Resumo compacto da simulação (com datas expansíveis)
                    CompactSimulationCard(
                        simulation = state.simulation,
                        expanded = showSchedule,
                        onToggleSchedule = { showSchedule = !showSchedule }
                    )

                    // 9. Observação recolhida por padrão
                    if (showNotes) {
                        OutlinedTextField(
                            value = state.notes,
                            onValueChange = onNotesChange,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            label = { Text("Observação") },
                            minLines = 2
                        )
                    } else {
                        TextButton(onClick = { showNotes = true }) {
                            Text("+ Adicionar observação")
                        }
                    }

                    state.submitError?.let { err ->
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(err, modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium)
                        }
                    }

                    // 10. Ação principal
                    Button(
                        onClick = onRequestConfirm,
                        enabled = !state.isSaving,
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(if (state.isSaving) "Salvando..." else "Confirmar empréstimo")
                    }
                }
            }
        }
    }

    // Bottom sheet estilo 1ª imagem para escolher Forma de empréstimo com explicação clara
    if (showModeSheet) {
        ModalBottomSheet(onDismissRequest = { showModeSheet = false }) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "Forma de empréstimo",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                )
                LoanCreationMode.entries.forEach { mode ->
                    val selected = state.creationMode == mode
                    Surface(
                        color = if (selected) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSelectCreationMode(mode)
                                showModeSheet = false
                            }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(
                                modifier = Modifier.weight(1f).padding(end = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = mode.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = mode.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (selected) {
                                Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showFrequencySheet) {
        ModalBottomSheet(onDismissRequest = { showFrequencySheet = false }) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "Frequência de pagamento",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                )
                listOf(
                    Triple(InterestFrequency.MONTHLY, "Mensal", "Vencimento uma vez por mês na mesma data."),
                    Triple(InterestFrequency.DAILY, "Diária", "Vencimento todos os dias."),
                    Triple(InterestFrequency.CUSTOM, "Personalizada", "Defina o intervalo exato em dias (ex.: 7, 15, 30).")
                ).forEach { (freq, title, desc) ->
                    val selected = state.frequency == freq
                    Surface(
                        color = if (selected) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSelectFrequency(freq)
                                showFrequencySheet = false
                            }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (selected) {
                                Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }
    }

    if (state.showConfirmDialog) {
        val personName = state.persons.firstOrNull { it.id == state.personId }?.name.orEmpty()
        val sim = state.simulation
        val summary = if (sim != null) {
            "Confirmar novo crédito (${state.creationMode.title}) para $personName?\n\n" +
                "• Crédito: ${sim.principalCents.formatBrl()}\n" +
                "• Juros previstos: ${sim.totalInterestCents.formatBrl()}\n" +
                "• Total previsto: ${sim.totalExpectedCents.formatBrl()}\n" +
                "• Parcela estimada: ${sim.installmentCount}x de ${sim.estimatedInstallmentCents.formatBrl()}"
        } else {
            "Deseja confirmar o cadastro deste empréstimo para $personName?"
        }
        ConfirmDialog(
            title = "Confirmar empréstimo",
            message = summary,
            confirmLabel = "Confirmar",
            onConfirm = onConfirmCreate,
            onDismiss = onDismissConfirm
        )
    }
}

@Composable
private fun SelectorField(
    label: String,
    value: String,
    onClick: () -> Unit,
    helper: String? = null,
    highlighted: Boolean = false
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Surface(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(
                width = if (highlighted) 1.5.dp else 1.dp,
                color = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
            )
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = value,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(Icons.Default.KeyboardArrowDown, contentDescription = null)
            }
        }
        helper?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }
}

@Composable
private fun InterestCompactField(
    value: String,
    onValueChange: (String) -> Unit,
    interestType: InterestType,
    onToggleType: () -> Unit,
    label: String,
    isError: Boolean,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        placeholder = { Text(if (interestType == InterestType.PERCENTAGE) "0,00" else "0,00") },
        isError = isError,
        trailingIcon = {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .padding(end = 8.dp)
                    .clickable(onClick = onToggleType)
            ) {
                Text(
                    text = if (interestType == InterestType.PERCENTAGE) "%" else "R$",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    )
}

@Composable
private fun CustomAgreementSection(
    selected: ReceiptMode,
    onSelect: (ReceiptMode) -> Unit,
    principalInstallment: String,
    onPrincipalInstallmentChange: (String) -> Unit,
    freeAmount: String,
    onFreeAmountChange: (String) -> Unit,
    errorText: String?
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(ReceiptMode.PRINCIPAL_ONLY, ReceiptMode.INTEREST_AND_PRINCIPAL, ReceiptMode.FREE).forEach { mode ->
                FilterChip(
                    selected = selected == mode,
                    onClick = { onSelect(mode) },
                    label = {
                        Text(
                            when (mode) {
                                ReceiptMode.PRINCIPAL_ONLY -> "Só principal"
                                ReceiptMode.INTEREST_AND_PRINCIPAL -> "Juros + princ."
                                ReceiptMode.FREE -> "Livre"
                                else -> mode.label
                            },
                            maxLines = 1
                        )
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
        if (selected == ReceiptMode.PRINCIPAL_ONLY || selected == ReceiptMode.INTEREST_AND_PRINCIPAL) {
            MoneyTextField(
                value = principalInstallment,
                onValueChange = onPrincipalInstallmentChange,
                label = "Principal por vencimento*",
                errorText = errorText
            )
        }
        if (selected == ReceiptMode.FREE) {
            MoneyTextField(
                value = freeAmount,
                onValueChange = onFreeAmountChange,
                label = "Valor combinado por vencimento*",
                errorText = errorText
            )
        }
    }
}

@Composable
private fun CompactSimulationCard(
    simulation: LoanSimulation?,
    expanded: Boolean,
    onToggleSchedule: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (simulation == null) {
                Text(
                    text = "Preencha valor e juros para ver a simulação automática.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    SimStat(
                        label = if (simulation.isRecurringOpenEnded) "Por período" else "Parcela (${simulation.installmentCount}x)",
                        cents = simulation.estimatedInstallmentCents,
                        primary = true
                    )
                    SimStat(label = "Juros", cents = simulation.totalInterestCents)
                    SimStat(label = "Total", cents = simulation.totalExpectedCents)
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier.fillMaxWidth().clickable(onClick = onToggleSchedule),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (expanded) "Ocultar datas previstas" else "Ver datas previstas (${simulation.installmentCount})",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Icon(
                        imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }

                AnimatedVisibility(visible = expanded) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        simulation.installments.take(12).forEach { inst ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "${inst.number}ª • ${InputParser.formatDate(inst.dueDate)}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    "${inst.totalCents.formatBrl()} (J ${inst.interestCents.formatBrl()} + P ${inst.principalCents.formatBrl()})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (simulation.installments.size > 12) {
                            Text(
                                text = "+ ${simulation.installments.size - 12} parcela(s) até ${InputParser.formatDate(simulation.installments.last().dueDate)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SimStat(label: String, cents: Long, primary: Boolean = false) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        MoneyText(
            cents = cents,
            style = if (primary) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
            color = if (primary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Bold
        )
    }
}

private fun frequencyLabel(freq: InterestFrequency, customDays: String): String = when (freq) {
    InterestFrequency.MONTHLY -> "Mensal"
    InterestFrequency.DAILY -> "Diária"
    InterestFrequency.CUSTOM -> if (customDays.isNotBlank()) "A cada $customDays dias" else "Personalizada"
}

@Preview(name = "Adicionar Crédito Compacto — Escuro", showBackground = true)
@Composable
private fun AddLoanCompactDarkPreview() {
    val sampleState = AddLoanUiState(
        isLoading = false,
        creationMode = LoanCreationMode.INITIAL_CAPITAL,
        personSummaries = listOf(
            PersonSummary(Person(1, "João da Silva"), totalLoans = 2, activeLoans = 1, lastActivityAt = 200),
            PersonSummary(Person(2, "Joãozinho"), totalLoans = 1, activeLoans = 0, lastActivityAt = 100)
        ),
        personId = 1,
        principal = "1.000,00",
        installmentCount = "5",
        interestType = InterestType.PERCENTAGE,
        interestValue = "10",
        desiredInstallment = "220,00",
        simulation = LoanSimulation(
            principalCents = 100_000,
            totalInterestCents = 10_000,
            totalExpectedCents = 110_000,
            installmentCount = 5,
            estimatedInstallmentCents = 22_000,
            installments = (1..5).map { idx ->
                SimulatedInstallment(idx, LocalDate.of(2026, 12, 10).plusMonths((idx - 1).toLong()), 2_000, 20_000)
            },
            isRecurringOpenEnded = false
        )
    )
    ControleCreditoTheme(ThemeMode.DARK) {
        AddLoanContent(
            state = sampleState,
            onBack = {}, onRetry = {}, onSelectCreationMode = {}, onClientQueryChange = {},
            onSelectPerson = {}, onClearPerson = {}, onQuickCreatePerson = {},
            onStartDateChange = {}, onNotesChange = {}, onPrincipalChange = {},
            onInstallmentCountChange = {}, onToggleInterestType = {}, onInterestValueChange = {},
            onDesiredInstallmentChange = {}, onSelectFrequency = {}, onCustomDaysChange = {},
            onFirstDueDateChange = {}, onSelectReceiptMode = {}, onPrincipalInstallmentChange = {},
            onFreeAmountChange = {}, onRequestConfirm = {}, onDismissConfirm = {}, onConfirmCreate = {}
        )
    }
}
