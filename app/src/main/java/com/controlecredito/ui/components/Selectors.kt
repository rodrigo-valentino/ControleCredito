package com.controlecredito.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.controlecredito.domain.model.InterestFrequency
import com.controlecredito.domain.model.InterestType
import com.controlecredito.domain.model.Person

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PersonSelector(
    persons: List<Person>,
    selectedPersonId: Long?,
    onSelect: (Long) -> Unit,
    modifier: Modifier = Modifier,
    label: String = "Cliente",
    placeholder: String = "Selecionar cliente",
    emptyMessage: String = "Cadastre um cliente primeiro na aba Clientes.",
    errorText: String? = null
) {
    var openSheet by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    val selected = persons.firstOrNull { it.id == selectedPersonId }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (persons.isEmpty()) {
            Text(emptyMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            OutlinedButton(
                onClick = { search = ""; openSheet = true },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Person, contentDescription = null)
                        Text(
                            text = selected?.let { formatPersonName(it) } ?: placeholder,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = null)
                }
            }
        }
        errorText?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }

    if (openSheet) {
        val filtered = remember(persons, search) {
            val q = search.trim()
            if (q.isEmpty()) persons
            else persons.filter {
                it.name.contains(q, ignoreCase = true) || (it.phone?.contains(q, ignoreCase = true) == true)
            }
        }
        ModalBottomSheet(onDismissRequest = { openSheet = false }) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(label, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    placeholder = { Text("Buscar por nome ou apelido") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) }
                )
                if (filtered.isEmpty()) {
                    Text(
                        "Nenhum cliente encontrado.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                        items(filtered, key = { it.id }) { person ->
                            val isSelected = person.id == selectedPersonId
                            Surface(
                                color = if (isSelected) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onSelect(person.id)
                                        openSheet = false
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(person.name, style = MaterialTheme.typography.titleSmall)
                                        if (!person.isActive) {
                                            StatusBadge(text = "Inativo", tone = BadgeTone.DANGER)
                                        }
                                    }
                                    if (isSelected) {
                                        Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }
        }
    }
}

private fun formatPersonName(p: Person): String = if (p.isActive) p.name else "${p.name} (Inativo)"

@Composable
fun InterestTypeSelector(
    selected: InterestType,
    onSelect: (InterestType) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = selected == InterestType.PERCENTAGE,
            onClick = { onSelect(InterestType.PERCENTAGE) },
            label = { Text("Percentual (%)") },
            modifier = Modifier.weight(1f)
        )
        FilterChip(
            selected = selected == InterestType.FIXED,
            onClick = { onSelect(InterestType.FIXED) },
            label = { Text("Valor fixo (R$)") },
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
fun PaymentFrequencySelector(
    selected: InterestFrequency,
    onSelect: (InterestFrequency) -> Unit,
    customDays: String,
    onCustomDaysChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    customDaysError: String? = null
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = selected == InterestFrequency.MONTHLY,
                onClick = { onSelect(InterestFrequency.MONTHLY) },
                label = { Text("Mensal") },
                modifier = Modifier.weight(1f)
            )
            FilterChip(
                selected = selected == InterestFrequency.DAILY,
                onClick = { onSelect(InterestFrequency.DAILY) },
                label = { Text("Diária") },
                modifier = Modifier.weight(1f)
            )
            FilterChip(
                selected = selected == InterestFrequency.CUSTOM,
                onClick = { onSelect(InterestFrequency.CUSTOM) },
                label = { Text("Outra") },
                modifier = Modifier.weight(1f)
            )
        }
        if (selected == InterestFrequency.CUSTOM) {
            OutlinedTextField(
                value = customDays,
                onValueChange = { input -> onCustomDaysChange(input.filter { it.isDigit() }) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                label = { Text("Intervalo em dias") },
                placeholder = { Text("Ex.: 15") },
                isError = customDaysError != null,
                supportingText = {
                    if (customDaysError != null) {
                        Text(customDaysError, color = MaterialTheme.colorScheme.error)
                    } else {
                        Text("Quantidade de dias entre cada vencimento.")
                    }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
            )
        }
    }
}
