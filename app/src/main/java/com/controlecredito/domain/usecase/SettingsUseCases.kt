package com.controlecredito.domain.usecase

import com.controlecredito.domain.model.ThemeMode
import com.controlecredito.domain.repository.SettingsRepository
import javax.inject.Inject

class ObserveThemeModeUseCase @Inject constructor(private val repo: SettingsRepository) {
    operator fun invoke() = repo.observeThemeMode()
}

class SetThemeModeUseCase @Inject constructor(private val repo: SettingsRepository) {
    suspend operator fun invoke(mode: ThemeMode) = repo.setThemeMode(mode)
}
