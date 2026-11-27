package com.controlecredito.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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

@Composable
fun PersonSelector(
    persons: List<Person>,
    selectedPersonId: Long?,
    onSelect: (Long) -> Unit,
    modifier: Modifier = Modifier,
    label: String = "Cliente",
    placeholder: String = "Selecionar pessoa",
    emptyMessage: String = "Cadastre uma pessoa primeiro na aba Pessoas.",
    errorText: String? = null
) {
    var expanded by remember { mutableStateOf(false) }
    val selected = persons.firstOrNull { it.id == selectedPersonId }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (persons.isEmpty()) {
            Text(emptyMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Box(Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { expanded = true },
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
                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false }
                ) {
                    persons.forEach { person ->
                        DropdownMenuItem(
                            text = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(person.name)
                                    if (!person.isActive) {
                                        StatusBadge(text = "Inativo", tone = BadgeTone.DANGER)
                                    }
                                }
                            },
                            onClick = {
                                onSelect(person.id)
                                expanded = false
                            }
                        )
                    }
                }
            }
        }
        errorText?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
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
