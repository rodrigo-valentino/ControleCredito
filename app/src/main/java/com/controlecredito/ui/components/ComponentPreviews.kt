package com.controlecredito.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.controlecredito.domain.model.InterestFrequency
import com.controlecredito.domain.model.InterestType
import com.controlecredito.domain.model.LoanStatus
import com.controlecredito.domain.model.LoanSummary
import com.controlecredito.domain.model.Person
import com.controlecredito.domain.model.ReceiptMode
import com.controlecredito.domain.model.ThemeMode
import com.controlecredito.ui.theme.ControleCreditoTheme

private val previewPersons = listOf(
    Person(id = 1, name = "Ana Souza", phone = "(11) 99999-0000", isActive = true),
    Person(id = 2, name = "Carlos Lima", phone = "(11) 98888-1111", isActive = false)
)

private val previewLoan = LoanSummary(
    id = 10,
    personId = 1,
    personName = "Ana Souza",
    originalPrincipalCents = 100_000,
    principalPaidCents = 20_000,
    pendingInterestCents = 10_000,
    interestReceivedCents = 10_000,
    dueDate = "2026-12-10",
    status = LoanStatus.ACTIVE,
    receiptMode = ReceiptMode.INTEREST_AND_PRINCIPAL,
    nextInterestCents = 10_000,
    nextPrincipalCents = 20_000
)

@Preview(name = "Components Dark", showBackground = true)
@Composable
private fun ComponentsDarkPreview() {
    ControleCreditoTheme(themeMode = ThemeMode.DARK) {
        PreviewShowcase()
    }
}

@Preview(name = "Components Light", showBackground = true)
@Composable
private fun ComponentsLightPreview() {
    ControleCreditoTheme(themeMode = ThemeMode.LIGHT) {
        PreviewShowcase()
    }
}

@Composable
private fun PreviewShowcase() {
    Surface {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SectionHeader(title = "Resumo de crédito", subtitle = "Visualização isolada de Preview")
            LoanSummaryCard(loan = previewLoan, onClick = {})
            PersonSelector(persons = previewPersons, selectedPersonId = 1, onSelect = {})
            InterestTypeSelector(selected = InterestType.PERCENTAGE, onSelect = {})
            PaymentFrequencySelector(
                selected = InterestFrequency.MONTHLY,
                onSelect = {},
                customDays = "",
                onCustomDaysChange = {}
            )
            MoneyTextField(value = "1.000,00", onValueChange = {}, label = "Valor do crédito")
            DatePickerField(value = "10/12/2026", onValueChange = {}, label = "Primeiro vencimento")
        }
    }
}
