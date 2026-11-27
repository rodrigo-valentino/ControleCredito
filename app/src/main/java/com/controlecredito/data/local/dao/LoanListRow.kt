package com.controlecredito.data.local.dao

/** Resultado da consulta de lista (não é uma tabela). */
data class LoanListRow(
    val id: Long,
    val personId: Long,
    val personName: String,
    val originalPrincipalCents: Long,
    val principalPaidCents: Long,
    val pendingInterestCents: Long,
    val interestReceivedCents: Long,
    val dueDate: String,
    val status: String,
    val receiptMode: String?,
    val nextInterestCents: Long,
    val nextPrincipalCents: Long
)
