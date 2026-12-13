package com.isiteki.app.feature.settings

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.isiteki.app.BuildConfig
import com.isiteki.app.IsitekiApp
import com.isiteki.app.container
import com.isiteki.app.navigation.Feature
import com.isiteki.app.navigation.Navigator
import com.isiteki.app.navigation.Routes

/** Ajustes (Fase 4, §8): se abre desde el engranaje de Hoy. En debug, DEPURACIÓN al final (D-019). */
object SettingsFeature : Feature {
    val Factory: ViewModelProvider.Factory = viewModelFactory {
        initializer {
            val c = container()
            SettingsViewModel(
                profiles = c.profileRepository,
                settings = c.settingsRepository,
                dates = c.dateProvider,
                debug = c.debugTools,
                journal = c.journalRepository,
                version = BuildConfig.VERSION_NAME,
                reminders = c.reminderScheduler,
                battery = c.batteryOptimization,
            )
        }
    }

    /** CUENTA de Ajustes (D-044). */
    val AccountFactory: ViewModelProvider.Factory = viewModelFactory {
        initializer {
            val c = container()
            AccountViewModel(c.accountRepository, c.syncTasks, testMode = c.isTestMode, assistant = c.assistantLink)
        }
    }

    /** DATOS de Ajustes (D-046): copia de todos los datos reales. */
    val BackupFactory: ViewModelProvider.Factory = viewModelFactory {
        initializer {
            val c = container()
            BackupViewModel(c.backupRepository, c.dateProvider, testMode = c.isTestMode, signedIn = {
                c.accountRepository.current() != null
            })
        }
    }

    override fun register(graph: NavGraphBuilder, nav: Navigator) {
        graph.composable(
            Routes.SETTINGS_PATTERN,
            arguments = listOf(
                navArgument(Routes.SETTINGS_FOCUS_ARG) {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
        ) { entry ->
            val viewModel: SettingsViewModel = viewModel(factory = Factory)
            val effect by viewModel.effect.collectAsStateWithLifecycle()
            val activity = requireNotNull(LocalActivity.current) { "Ajustes necesita una Activity" }
            LaunchedEffect(effect) {
                val app = activity.application as IsitekiApp
                when (val e = effect) {
                    is SettingsEffect.SwitchTestMode -> app.setTestMode(activity, e.enabled)
                    SettingsEffect.RestartUi -> app.restartUi(activity)
                    null -> return@LaunchedEffect
                }
                viewModel.onEffectHandled()
            }
            SettingsScreen(
                viewModel,
                onOpenHabits = { nav.openTab(Routes.monthHabits()) },
                onRestartApp = { (activity.application as IsitekiApp).restartProcess(activity) },
                focus = entry.arguments?.getString(Routes.SETTINGS_FOCUS_ARG),
            )
        }
    }
}
