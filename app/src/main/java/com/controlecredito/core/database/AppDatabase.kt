package com.controlecredito.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.controlecredito.data.local.converter.Converters
import com.controlecredito.data.local.dao.AuditLogDao
import com.controlecredito.data.local.dao.CommitmentDao
import com.controlecredito.data.local.dao.CalendarDao
import com.controlecredito.data.local.dao.ReportDao
import com.controlecredito.data.local.dao.InterestPeriodDao
import com.controlecredito.data.local.dao.LoanDao
import com.controlecredito.data.local.dao.PaymentDao
import com.controlecredito.data.local.dao.PersonDao
import com.controlecredito.data.local.dao.ReminderDao
import com.controlecredito.data.local.dao.RenegotiationDao
import com.controlecredito.data.local.dao.SettingDao
import com.controlecredito.data.local.entity.AgreementEntity
import com.controlecredito.data.local.entity.AuditLogEntity
import com.controlecredito.data.local.entity.CommitmentEntity
import com.controlecredito.data.local.entity.InterestPeriodEntity
import com.controlecredito.data.local.entity.LoanEntity
import com.controlecredito.data.local.entity.PaymentAllocationEntity
import com.controlecredito.data.local.entity.PaymentEntity
import com.controlecredito.data.local.entity.PersonEntity
import com.controlecredito.data.local.entity.ReminderEntity
import com.controlecredito.data.local.entity.RenegotiationEntity
import com.controlecredito.data.local.entity.SettingEntity

@Database(
    entities = [
        PersonEntity::class,
        LoanEntity::class,
        InterestPeriodEntity::class,
        PaymentEntity::class,
        PaymentAllocationEntity::class,
        ReminderEntity::class,
        RenegotiationEntity::class,
        AuditLogEntity::class,
        SettingEntity::class,
        AgreementEntity::class,
        CommitmentEntity::class
    ],
    version = 4,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun personDao(): PersonDao
    abstract fun loanDao(): LoanDao
    abstract fun interestPeriodDao(): InterestPeriodDao
    abstract fun paymentDao(): PaymentDao
    abstract fun reminderDao(): ReminderDao
    abstract fun renegotiationDao(): RenegotiationDao
    abstract fun auditLogDao(): AuditLogDao
    abstract fun settingDao(): SettingDao
    abstract fun calendarDao(): CalendarDao
    abstract fun reportDao(): ReportDao
    abstract fun commitmentDao(): CommitmentDao
}
