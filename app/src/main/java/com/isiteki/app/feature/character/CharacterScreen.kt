package com.isiteki.app.feature.character

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.isiteki.app.domain.model.Area
import com.isiteki.app.ui.components.ScreenHeader
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing

/**
 * Personaje (D-033), de arriba abajo: tú hoy frente a tu yo futuro, tus horas por área (desplegables)
 * y récords e hitos.
 *
 * @param onDefineFuture `EMPEZAR` sin ninguna frase: abre «Yo futuro» en Ajustes.
 * @param onAddPhrase `Sin frase · añadir ›` de un área: abre su frase en Ajustes.
 */
@Composable
fun CharacterScreen(
    onDefineFuture: () -> Unit,
    onAddPhrase: (Area) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CharacterViewModel = viewModel(factory = CharacterFeature.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    CharacterContent(
        state = state,
        onDefineFuture = onDefineFuture,
        onAddPhrase = onAddPhrase,
        onToggleArea = viewModel::toggleArea,
        onToggleMilestones = viewModel::toggleMilestones,
        modifier = modifier,
    )
}

@Composable
private fun CharacterContent(
    state: CharacterUiState,
    onDefineFuture: () -> Unit,
    onAddPhrase: (Area) -> Unit,
    onToggleArea: (Area) -> Unit,
    onToggleMilestones: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize().background(IsitekiColors.Black)) {
        ScreenHeader(title = "Personaje")
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            if (!state.loading) {
                CharacterFigures(state, onDefineFuture)
                HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
                HoursSection(state, onToggleArea, onAddPhrase)
                RecordsSection(state, onToggleMilestones)
                Spacer(Modifier.height(Spacing.xl))
            }
        }
    }
}
