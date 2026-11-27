package com.controlecredito.data.repository

import com.controlecredito.data.local.dao.CalendarDao
import com.controlecredito.data.local.dao.DueRow
import com.controlecredito.domain.calendar.DueItem
import com.controlecredito.domain.model.ReceiptMode
import com.controlecredito.domain.repository.CalendarRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import javax.inject.Inject

class CalendarRepositoryImpl @Inject constructor(private val dao: CalendarDao) : CalendarRepository {
    override fun observeOpenDue(): Flow<List<DueItem>> = dao.observeOpenDue().map { it.toDueItems() }
}

/** Ignora linhas sem valor a receber. Cada linha já traz só o pendente combinado do compromisso. */
internal fun List<DueRow>.toDueItems(): List<DueItem> =
    map {
        DueItem(
            it.loanId, it.periodId, it.personId, it.personName,
            runCatching { ReceiptMode.valueOf(it.mode) }.getOrDefault(ReceiptMode.INTEREST_ONLY),
            it.interestCents, it.principalCents, LocalDate.parse(it.dueDate)
        )
    }.filter { it.amountCents > 0 }
