package com.controlecredito.domain.repository

import com.controlecredito.domain.calendar.DueItem
import kotlinx.coroutines.flow.Flow

interface CalendarRepository {
    /** Todos os vencimentos em aberto (juros e principal), sempre refletindo o banco. */
    fun observeOpenDue(): Flow<List<DueItem>>
}
