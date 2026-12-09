package com.isiteki.app.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.isiteki.app.container
import com.isiteki.app.domain.repository.OnboardingDraftStore
import com.isiteki.app.domain.repository.ProfileRepository
import com.isiteki.app.domain.rules.decodeDraft
import com.isiteki.app.ui.formatShortDay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

enum class RootState { LOADING, NEEDS_ONBOARDING, READY }

/** Decide la ruta inicial: la configuración inicial si no hay perfil, Hoy si ya lo hay. */
class RootViewModel(
    profiles: ProfileRepository,
    testMode: Boolean = false,
    today: StateFlow<LocalDate>? = null,
    drafts: OnboardingDraftStore? = null,
) : ViewModel() {
    val state: StateFlow<RootState> = profiles.observeProfile()
        .map { if (it == null) RootState.NEEDS_ONBOARDING else RootState.READY }
        .stateIn(viewModelScope, SharingStarted.Eagerly, RootState.LOADING)

    /** Franja fija `MODO PRUEBA · fecha simulada LUN 14 DIC` en modo prueba (D-019); `null` con los datos reales. */
    val testBanner: StateFlow<String?> = if (testMode && today != null) {
        today.map { "MODO PRUEBA · fecha simulada ${formatShortDay(it)}" }
            .stateIn(viewModelScope, SharingStarted.Eagerly, "MODO PRUEBA · fecha simulada ${formatShortDay(today.value)}")
    } else {
        MutableStateFlow(null)
    }

    init {
        if (drafts != null) viewModelScope.launch { finishPendingOnboarding(profiles, drafts) }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val c = container()
                RootViewModel(
                    c.profileRepository,
                    testMode = c.debugTools?.isTestMode == true,
                    today = c.dateProvider.today,
                    drafts = c.onboardingDraftStore,
                )
            }
        }
    }
}

/**
 * Termina un EMPEZAR que quedó a medias: el perfil se creó en Room, pero la app murió antes de
 * aplicar los ajustes y borrar el borrador en DataStore. Perfil y borrador a la vez solo se dan
 * en ese caso. Un borrador ilegible se borra igual (trae datos personales que ya no hacen falta).
 */
internal suspend fun finishPendingOnboarding(profiles: ProfileRepository, drafts: OnboardingDraftStore) {
    try {
        if (profiles.observeProfile().first() == null) return
        val text = drafts.loadDraft() ?: return
        val draft = decodeDraft(text)
        if (draft != null) drafts.finishOnboarding(draft.hardMode, draft.eveningTime) else drafts.clearDraft()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        // Se reintenta en el próximo arranque.
    }
}
