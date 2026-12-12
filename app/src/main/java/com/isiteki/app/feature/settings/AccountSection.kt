package com.isiteki.app.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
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
                // El asistente (D-045): un enlace secreto que se pega en Claude como conector.
                ValueRow("Asistente", "CREAR ENLACE ›", enabled = !state.busy, onClick = viewModel::createAssistantLink)
                ValueRow(
                    "Anular enlace",
                    if (state.confirmRevoke) "TOCA OTRA VEZ" else "ANULAR ›",
                    enabled = !state.busy,
                    onClick = viewModel::revokeAssistantLink,
                )
                state.assistantLine?.let { InfoLine(it) }
                ValueRow("Salir", if (state.confirmSignOut) "TOCA OTRA VEZ" else "SALIR ›", onClick = viewModel::signOut)
            }
        }
    }
    state.step?.let { step -> AccountDialog(state, step, viewModel) }
    state.assistantUrl?.let { url -> AssistantLinkDialog(url, viewModel::closeAssistantLink) }
}

/**
 * El enlace recién creado, una sola vez: se copia y se pega en Claude (Ajustes > Conectores >
 * Añadir conector personalizado). Quien lo tenga puede ver y cambiar tus tareas: no lo compartas.
 */
@Composable
private fun AssistantLinkDialog(url: String, onDismiss: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RectangleShape,
        containerColor = IsitekiColors.Surface,
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                Text(
                    "Pégalo en Claude: Ajustes > Conectores > Añadir conector personalizado.",
                    style = monoStyle(12),
                    color = IsitekiColors.Secondary,
                )
                Text(url, style = monoStyle(11), color = IsitekiColors.White)
                Text(
                    "Quien tenga este enlace ve y cambia tus tareas. No lo compartas. Crear otro anula este.",
                    style = monoStyle(12),
                    color = IsitekiColors.Secondary,
                )
            }
        },
        confirmButton = {
            DialogButton(if (copied) "COPIADO" else "COPIAR", primary = true) {
                clipboard.setText(AnnotatedString(url))
                copied = true
            }
        },
        dismissButton = { DialogButton("CERRAR", primary = false, onClick = onDismiss) },
    )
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
