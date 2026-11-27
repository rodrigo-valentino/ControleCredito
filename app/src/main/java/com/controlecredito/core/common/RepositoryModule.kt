package com.controlecredito.core.common

import com.controlecredito.data.notification.AndroidReminderNotifier
import com.controlecredito.data.repository.CalendarRepositoryImpl
import com.controlecredito.data.repository.LoanRepositoryImpl
import com.controlecredito.data.repository.ReportRepositoryImpl
import com.controlecredito.data.repository.RoomReminderStore
import com.controlecredito.data.repository.PaymentRepositoryImpl
import com.controlecredito.data.repository.PersonRepositoryImpl
import com.controlecredito.data.repository.RoomLedgerStore
import com.controlecredito.data.repository.SettingsRepositoryImpl
import com.controlecredito.domain.calendar.ReminderNotifier
import com.controlecredito.domain.calendar.ReminderStore
import com.controlecredito.domain.finance.LedgerStore
import com.controlecredito.domain.repository.CalendarRepository
import com.controlecredito.domain.repository.LoanRepository
import com.controlecredito.domain.repository.PaymentRepository
import com.controlecredito.domain.repository.PersonRepository
import com.controlecredito.domain.repository.ReportRepository
import com.controlecredito.domain.repository.SettingsRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {
    @Binds abstract fun bindPersonRepository(impl: PersonRepositoryImpl): PersonRepository
    @Binds abstract fun bindLoanRepository(impl: LoanRepositoryImpl): LoanRepository
    @Binds abstract fun bindPaymentRepository(impl: PaymentRepositoryImpl): PaymentRepository
    @Binds abstract fun bindLedgerStore(impl: RoomLedgerStore): LedgerStore
    @Binds abstract fun bindCalendarRepository(impl: CalendarRepositoryImpl): CalendarRepository
    @Binds abstract fun bindReportRepository(impl: ReportRepositoryImpl): ReportRepository
    @Binds abstract fun bindReminderStore(impl: RoomReminderStore): ReminderStore
    @Binds abstract fun bindReminderNotifier(impl: AndroidReminderNotifier): ReminderNotifier
    @Binds abstract fun bindSettingsRepository(impl: SettingsRepositoryImpl): SettingsRepository
}
