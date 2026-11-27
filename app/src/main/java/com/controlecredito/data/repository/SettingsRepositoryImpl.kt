package com.controlecredito.data.repository

import com.controlecredito.data.local.dao.SettingDao
import com.controlecredito.data.local.entity.SettingEntity
import com.controlecredito.domain.model.ThemeMode
import com.controlecredito.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

class SettingsRepositoryImpl @Inject constructor(
    private val settingDao: SettingDao
) : SettingsRepository {

    override fun observeThemeMode(): Flow<ThemeMode> =
        settingDao.observe(KEY_THEME_MODE).map { raw ->
            raw?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.DARK
        }

    override suspend fun setThemeMode(mode: ThemeMode) {
        settingDao.put(SettingEntity(KEY_THEME_MODE, mode.name))
    }

    private companion object {
        const val KEY_THEME_MODE = "theme_mode"
    }
}
