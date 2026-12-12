package com.isiteki.app.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.isiteki.app.ui.components.IsitekiTextField
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle

/**
 * CUENTA (D-044): entrar con un código que llega al correo, la última sincronización y SALIR. Sin
 * proyecto de Supabase en la compilación, no sale nada.
 */
@Composable
internal fun AccountSection(viewModel: AccountViewModel = viewModel(factory = SettingsFeature.AccountFactory)) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    if (!state.available) return
    Column {
        Label("CUENTA")
        when {
            state.testMode -> InfoLine("Las cuentas solo sincronizan los datos reales.")
            state.email == null -> ValueRow("Cuenta", "ENTRAR ›", onClick = viewModel::open)
            else -> {
                ValueRow("Cuenta", state.email.orEmpty(), enabled = false) {}
                ValueRow("Sincronizar", state.syncLine ?: "AHORA ›", onClick = viewModel::syncNow)
                ValueRow("Salir", if (state.confirmSignOut) "TOCA OTRA VEZ" else "SALIR ›", onClick = viewModel::signOut)
            }
        }
    }
    state.step?.let { step -> AccountDialog(state, step, viewModel) }
}

@Composable
private fun AccountDialog(state: AccountUi, step: AccountStep, viewModel: AccountViewModel) {
    AlertDialog(
        onDismissRequest = viewModel::close,
        shape = RectangleShape,
        containerColor = IsitekiColors.Surface,
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                when (step) {
                    AccountStep.EMAIL -> {
                        Text("Te llega un código al correo. Sin contraseñas.", style = monoStyle(12), color = IsitekiColors.Secondary)
                        IsitekiTextField(
                            state.emailDraft,
                            viewModel::setEmail,
                            "correo@ejemplo.com",
                            capitalization = KeyboardCapitalization.None,
                        )
                    }
                    AccountStep.CODE -> {
                        Text("Código enviado a ${state.emailDraft}.", style = monoStyle(12), color = IsitekiColors.Secondary)
                        IsitekiTextField(state.codeDraft, viewModel::setCode, "123456", capitalization = KeyboardCapitalization.None)
                    }
                }
                state.error?.let { Text("[$it]", style = monoStyle(12), color = IsitekiColors.White) }
            }
        },
        confirmButton = {
            when (step) {
                AccountStep.EMAIL -> DialogButton("ENVIAR CÓDIGO", primary = true, enabled = !state.busy, onClick = viewModel::sendCode)
                AccountStep.CODE -> DialogButton("ENTRAR", primary = true, enabled = !state.busy, onClick = viewModel::verify)
            }
        },
        dismissButton = { DialogButton("CANCELAR", primary = false, onClick = viewModel::close) },
    )
}
