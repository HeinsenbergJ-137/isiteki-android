package com.isiteki.app.ui

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.isiteki.app.IsitekiApp
import com.isiteki.app.ui.navigation.RootViewModel
import com.isiteki.app.ui.screens.character.CharacterViewModel
import com.isiteki.app.ui.screens.month.MonthViewModel
import com.isiteki.app.ui.screens.onboarding.OnboardingViewModel
import com.isiteki.app.ui.screens.review.MorningReviewViewModel
import com.isiteki.app.ui.screens.today.TodayViewModel

/** Crea los ViewModels con las dependencias de [com.isiteki.app.AppContainer] (sin Hilt ni Koin). */
object AppViewModelProvider {
    val Factory: ViewModelProvider.Factory = viewModelFactory {
        initializer { RootViewModel(app().container.profileRepository) }
        initializer { OnboardingViewModel(app().container.profileRepository) }
        initializer {
            val c = app().container
            TodayViewModel(c.dateProvider, c.profileRepository, c.habitRepository, c.habitLogRepository, c.morningReviewRepository)
        }
        initializer {
            val c = app().container
            MorningReviewViewModel(
                createSavedStateHandle(),
                c.dateProvider,
                c.profileRepository,
                c.habitRepository,
                c.habitLogRepository,
                c.morningReviewRepository,
            )
        }
        initializer {
            val c = app().container
            MonthViewModel(c.dateProvider, c.habitRepository, c.habitLogRepository, c.morningReviewRepository)
        }
        initializer {
            val c = app().container
            CharacterViewModel(c.dateProvider, c.profileRepository, c.habitRepository, c.habitLogRepository, c.morningReviewRepository)
        }
    }
}

private fun CreationExtras.app(): IsitekiApp =
    this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as IsitekiApp
