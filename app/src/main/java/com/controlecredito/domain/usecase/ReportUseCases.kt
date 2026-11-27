package com.controlecredito.domain.usecase

import com.controlecredito.domain.repository.CalendarRepository
import com.controlecredito.domain.repository.ReportRepository
import com.controlecredito.domain.report.ReportPeriod
import java.time.LocalDate
import javax.inject.Inject

class ObserveOpenDueUseCase @Inject constructor(private val repo: CalendarRepository) {
    operator fun invoke() = repo.observeOpenDue()
}

class ObserveGeneralReportUseCase @Inject constructor(private val repo: ReportRepository) {
    operator fun invoke(period: ReportPeriod, today: LocalDate) = repo.observeGeneral(period, today)
}

class ObservePersonReportUseCase @Inject constructor(private val repo: ReportRepository) {
    operator fun invoke(personId: Long) = repo.observePerson(personId)
}
