package com.isiteki.app.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.isiteki.app.domain.repository.AccountRepository
import com.isiteki.app.domain.repository.AccountResult
import com.isiteki.app.domain.rules.emailInput
import com.isiteki.app.domain.rules.isValidEmail
import com.isiteki.app.domain.rules.isValidOtp
import com.isiteki.app.domain.rules.otpInput
import com.isiteki.app.domain.usecase.SyncResult
import com.isiteki.app.domain.usecase.SyncTasks
import kotlin.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** Paso del acceso con código: pedir el correo o escribir el código que llegó. */
enum class AccountStep { EMAIL, CODE }

/**
 * Sección CUENTA de Ajustes (D-044).
 *
 * @param available `false` sin proyecto de Supabase en la compilación: la sección no sale.
 * @param testMode con el modo prueba (D-019) no se sincroniza: la sección lo dice.
 * @param syncLine `Sincronizado 12/12 13:05`, o el último problema.
 */
data class AccountUi(
    val available: Boolean = false,
    val testMode: Boolean = false,
    val email: String? = null,
    val syncLine: String? = null,
    val step: AccountStep? = null,
    val emailDraft: String = "",
    val codeDraft: String = "",
    val error: String? = null,
    val busy: Boolean = false,
    val confirmSignOut: Boolean = false,
)

private data class AccountTransient(
    val step: AccountStep? = null,
    val email: String = "",
    val code: String = "",
    val error: String? = null,
    val busy: Boolean = false,
    val confirmSignOut: Boolean = false,
    val problem: String? = null,
)

class AccountViewModel(
    private val account: AccountRepository,
    private val sync: SyncTasks,
    private val testMode: Boolean,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) : ViewModel() {
    private val transient = MutableStateFlow(AccountTransient())

    val state: StateFlow<AccountUi> = combine(account.observe(), account.observeLastSync(), transient) { current, last, t ->
        AccountUi(
            available = account.isConfigured,
            testMode = testMode,
            email = current?.email,
            syncLine = t.problem ?: last?.let { syncedLine(it, zone()) },
            step = t.step,
            emailDraft = t.email,
            codeDraft = t.code,
            error = t.error,
            busy = t.busy,
            confirmSignOut = t.confirmSignOut,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AccountUi())

    fun open() = transient.update { it.copy(step = AccountStep.EMAIL, error = null, code = "") }

    fun close() = transient.update { it.copy(step = null, error = null, busy = false) }

    fun setEmail(text: String) = transient.update { it.copy(email = emailInput(text), error = null) }

    fun setCode(text: String) = transient.update { it.copy(code = otpInput(text), error = null) }

    /** `ENVIAR CÓDIGO`: Supabase manda un código de acceso al correo. */
    fun sendCode() {
        val email = transient.value.email
        if (!isValidEmail(email)) return transient.update { it.copy(error = "Revisa el correo.") }
        busy {
            when (val result = account.sendCode(email)) {
                AccountResult.CODE_SENT -> transient.update { it.copy(step = AccountStep.CODE, code = "") }
                else -> transient.update { it.copy(error = accountErrorText(result)) }
            }
        }
    }

    /** `ENTRAR`: canjea el código y sincroniza por primera vez. */
    fun verify() {
        val t = transient.value
        if (!isValidOtp(t.code)) return transient.update { it.copy(error = "El código son 6 cifras o más.") }
        busy {
            when (val result = account.verify(t.email, t.code)) {
                AccountResult.OK -> {
                    transient.update { it.copy(step = null, code = "") }
                    syncNow()
                }
                else -> transient.update { it.copy(error = accountErrorText(result)) }
            }
        }
    }

    fun syncNow() {
        viewModelScope.launch {
            val result = try {
                sync.run()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SyncResult.FAILED
            }
            transient.update { it.copy(problem = syncProblemText(result)) }
        }
    }

    /** `SALIR`: el primer toque pide confirmación. Las tareas se quedan en el móvil. */
    fun signOut() {
        if (!transient.value.confirmSignOut) return transient.update { it.copy(confirmSignOut = true) }
        viewModelScope.launch {
            account.signOut()
            transient.update { AccountTransient() }
        }
    }

    private fun busy(block: suspend () -> Unit) {
        if (transient.value.busy) return
        transient.update { it.copy(busy = true) }
        viewModelScope.launch {
            try {
                block()
            } finally {
                transient.update { it.copy(busy = false) }
            }
        }
    }
}

/** Texto de un acceso que no salió. Exhaustivo. */
internal fun accountErrorText(result: AccountResult): String? = when (result) {
    AccountResult.OK, AccountResult.CODE_SENT -> null
    AccountResult.INVALID_EMAIL -> "Revisa el correo."
    AccountResult.INVALID_CODE -> "Código incorrecto o caducado. Pide otro."
    AccountResult.OFFLINE -> "Sin conexión. Inténtalo otra vez."
    AccountResult.NOT_CONFIGURED -> "Esta versión no tiene cuentas."
    AccountResult.FAILED -> "No se pudo entrar. Inténtalo otra vez."
}

/** Línea de una sincronización con problema, o `null` si fue bien (sale la hora). Exhaustivo. */
internal fun syncProblemText(result: SyncResult): String? = when (result) {
    SyncResult.OK, SyncResult.DISABLED -> null
    SyncResult.NOT_SIGNED_IN -> "Sesión caducada. Vuelve a entrar."
    SyncResult.NO_PROFILE -> "Termina el inicio antes de sincronizar."
    SyncResult.OTHER_ACCOUNT -> "Este móvil ya está ligado a otra cuenta."
    SyncResult.OFFLINE -> "Sin conexión. Se sincroniza al volver."
    SyncResult.FAILED -> "No se pudo sincronizar. Se reintenta solo."
}

/** `Sincronizado 12/12 13:05`. */
internal fun syncedLine(atMillis: Long, zone: TimeZone): String {
    val at = Instant.fromEpochMilliseconds(atMillis).toLocalDateTime(zone)
    fun two(n: Int) = n.toString().padStart(2, '0')
    return "Sincronizado ${two(at.day)}/${two(at.month.ordinal + 1)} ${two(at.hour)}:${two(at.minute)}"
}
