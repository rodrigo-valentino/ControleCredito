package com.controlecredito.domain.model

data class PaymentRecord(
    val id: Long,
    val totalCents: Long,
    val dateMillis: Long,
    val status: String,
    val notes: String?,
    val interestCents: Long,
    val principalCents: Long
) {
    val isReversed: Boolean get() = status == PaymentStatus.REVERSED
}
