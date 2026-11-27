package com.controlecredito.domain.repository

import com.controlecredito.domain.report.GeneralReport
import com.controlecredito.domain.report.PersonReport
import com.controlecredito.domain.report.ReportPeriod
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

interface ReportRepository {
    fun observeGeneral(period: ReportPeriod, today: LocalDate): Flow<GeneralReport>
    /** Emite null se a pessoa não existir. */
    fun observePerson(personId: Long): Flow<PersonReport?>
}
