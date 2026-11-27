package com.controlecredito.core.database

import android.content.Context
import androidx.room.Room
import com.controlecredito.data.local.migration.IntegrityCallback
import com.controlecredito.data.local.migration.Migrations
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides @Singleton
    fun provideDatabase(@ApplicationContext ctx: Context): AppDatabase =
        Room.databaseBuilder(ctx, AppDatabase::class.java, "controle_credito.db")
            .addMigrations(*Migrations.ALL)   // sem migração destrutiva: dados financeiros nunca são descartados
            .addCallback(IntegrityCallback)
            .build()

    @Provides fun personDao(db: AppDatabase) = db.personDao()
    @Provides fun loanDao(db: AppDatabase) = db.loanDao()
    @Provides fun interestPeriodDao(db: AppDatabase) = db.interestPeriodDao()
    @Provides fun paymentDao(db: AppDatabase) = db.paymentDao()
    @Provides fun reminderDao(db: AppDatabase) = db.reminderDao()
    @Provides fun renegotiationDao(db: AppDatabase) = db.renegotiationDao()
    @Provides fun auditLogDao(db: AppDatabase) = db.auditLogDao()
    @Provides fun settingDao(db: AppDatabase) = db.settingDao()
    @Provides fun calendarDao(db: AppDatabase) = db.calendarDao()
    @Provides fun reportDao(db: AppDatabase) = db.reportDao()
    @Provides fun commitmentDao(db: AppDatabase) = db.commitmentDao()
}
