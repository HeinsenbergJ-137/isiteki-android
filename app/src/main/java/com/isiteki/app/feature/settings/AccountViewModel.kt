package com.isiteki.app.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.isiteki.app.domain.repository.AccountRepository
import com.isiteki.app.domain.repository.AccountResult
import com.isiteki.app.domain.repository.AssistantLinkRepository
import com.isiteki.app.domain.repository.Remote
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
    /** Enlace del asistente recién creado (D-045): se muestra una vez, hasta copiarlo. */
    val assistantUrl: String? = null,
    val assistantLine: String? = null,
    val confirmCreate: Boolean = false,
    val confirmRevoke: Boolean = false,
)

private data class AccountTransient(
    val step: AccountStep? = null,
    val email: String = "",
    val code: String = "",
    val error: String? = null,
    val busy: Boolean = false,
    val confirmSignOut: Boolean = false,
    val assistantUrl: String? = null,
    /** Cuenta que creó [assistantUrl]: con otra cuenta no se muestra. */
    val assistantFor: String? = null,
    val assistantLine: String? = null,
    val confirmCreate: Boolean = false,
    val confirmRevoke: Boolean = false,
)

class AccountViewModel(
    private val account: AccountRepository,
    private val sync: SyncTasks,
    private val testMode: Boolean,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
    private val assistant: AssistantLinkRepository? = null,
) : ViewModel() {
    private val transient = MutableStateFlow(AccountTransient())

    /** Sube al salir: la respuesta de una llamada de una sesión anterior se descarta. */
    private var session = 0

    /** Trabajo en curso de [busy]. */
    private var work = 0

    /** Sube al cancelar el acceso: la respuesta de un envío o un código ya cancelados se descarta. */
    @Volatile private var attempt = 0

    /** Intento cuyo código abrió la sesión vigente: uno cancelado más antiguo no la cierra. */
    private var opened = -1

    val state: StateFlow<AccountUi> = combine(
        account.observe(),
        account.observeLastSync(),
        sync.observeLastResult(),
        transient,
    ) { current, last, result, t ->
        AccountUi(
            available = account.isConfigured,
            testMode = testMode,
            email = current?.email,
            // La última pasada, también las automáticas (O-015.15): su problema o, si fue bien, la hora.
            syncLine = result?.let(::syncProblemText) ?: last?.let { syncedLine(it, zone()) },
            step = t.step,
            emailDraft = t.email,
            codeDraft = t.code,
            error = t.error,
            busy = t.busy,
            confirmSignOut = t.confirmSignOut,
            // El secreto solo se ve con la sesión abierta de la cuenta que lo creó.
            assistantUrl = t.assistantUrl.takeIf { current != null && current.userId == t.assistantFor },
            assistantLine = t.assistantLine,
            confirmCreate = t.confirmCreate,
            confirmRevoke = t.confirmRevoke,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AccountUi())

    init {
        // Al perder la sesión (salir, caducar o entrar con otra cuenta), el enlace sin copiar se olvida.
        viewModelScope.launch {
            account.observe().collect { current ->
                transient.update { if (current?.userId != it.assistantFor) it.copy(assistantUrl = null, assistantFor = null) else it }
            }
        }
    }

    fun open() = transient.update { it.copy(step = AccountStep.EMAIL, error = null, code = "") }

    fun close() {
        attempt++
        work++
        transient.update { it.copy(step = null, error = null, busy = false) }
    }

    fun setEmail(text: String) = transient.update { it.copy(email = emailInput(text), error = null) }

    fun setCode(text: String) = transient.update { it.copy(code = otpInput(text), error = null) }

    /** `ENVIAR CÓDIGO`: Supabase manda un código de acceso al correo. */
    fun sendCode() {
        val email = transient.value.email
        if (!isValidEmail(email)) return transient.update { it.copy(error = "Revisa el correo.") }
        val started = attempt
        busy {
            val result = account.sendCode(email)
            if (started != attempt) return@busy
            when (result) {
                AccountResult.CODE_SENT -> transient.update { it.copy(step = AccountStep.CODE, code = "") }
                else -> transient.update { it.copy(error = accountErrorText(result)) }
            }
        }
    }

    /** `ENTRAR`: canjea el código y sincroniza por primera vez. */
    fun verify() {
        val t = transient.value
        if (!isValidOtp(t.code)) return transient.update { it.copy(error = "El código son 6 cifras o más.") }
        val started = attempt
        busy {
            val result = account.verify(t.email, t.code) { started == attempt }
            if (started != attempt) {
                // Cancelado justo después de guardar la sesión: se cierra, salvo que otro acceso más
                // nuevo ya haya entrado. Antes de guardarla, el repositorio ni la publica.
                if (result == AccountResult.OK && opened < started) account.signOut()
                return@busy
            }
            when (result) {
                AccountResult.OK -> {
                    opened = started
                    transient.update { it.copy(step = null, code = "") }
                    syncNow()
                }
                else -> transient.update { it.copy(error = accountErrorText(result)) }
            }
        }
    }

    /** `SINCRONIZAR`: el resultado llega a la línea por [SyncTasks.observeLastResult], como el de las automáticas. */
    fun syncNow() {
        viewModelScope.launch {
            try {
                sync.run()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Ya contado como fallo en la línea ([SyncTasks.observeLastResult]).
            }
        }
    }

    /**
     * `CREAR ENLACE` (D-045): el primer toque avisa de que el anterior deja de valer; el segundo crea
     * uno nuevo. Si entretanto se sale de la cuenta, el enlace no se muestra.
     */
    fun createAssistantLink() {
        val repo = assistant ?: return
        if (!transient.value.confirmCreate) {
            return transient.update {
                it.copy(confirmCreate = true, confirmRevoke = false, assistantLine = "Crear uno nuevo anula el anterior.")
            }
        }
        val started = session
        val owner = account.current()?.userId ?: return
        busy {
            val r = repo.create(zone().id)
            if (started != session || account.current()?.userId != owner) return@busy
            when (r) {
                is Remote.Ok -> transient.update {
                    it.copy(assistantUrl = r.value, assistantFor = owner, assistantLine = null, confirmCreate = false)
                }
                else -> transient.update { it.copy(assistantLine = remoteProblemText(r), confirmCreate = false) }
            }
        }
    }

    /** `COPIAR`: el enlace sale de la pantalla en cuanto se copia. */
    fun assistantLinkCopied() = transient.update {
        it.copy(assistantUrl = null, assistantFor = null, assistantLine = "Copiado. Pégalo en Claude: Ajustes > Conectores.")
    }

    /** `ANULAR`: el primer toque pide confirmación; después el asistente deja de entrar. */
    fun revokeAssistantLink() {
        val repo = assistant ?: return
        if (!transient.value.confirmRevoke) return transient.update { it.copy(confirmRevoke = true, confirmCreate = false) }
        val started = session
        busy {
            val r = repo.revoke()
            if (started != session) return@busy
            transient.update {
                it.copy(confirmRevoke = false, assistantLine = if (r is Remote.Ok) "Enlace anulado." else remoteProblemText(r))
            }
        }
    }

    /** `SALIR`: el primer toque pide confirmación. Las tareas se quedan en el móvil. */
    fun signOut() {
        if (!transient.value.confirmSignOut) return transient.update { it.copy(confirmSignOut = true) }
        session++
        // Se limpia ya: si la salida tarda, un acceso nuevo que se abra entretanto no se borra al terminar.
        transient.update { AccountTransient() }
        viewModelScope.launch {
            account.signOut()
        }
    }

    private fun busy(block: suspend () -> Unit) {
        if (transient.value.busy) return
        val mine = ++work
        transient.update { it.copy(busy = true) }
        viewModelScope.launch {
            try {
                block()
            } finally {
                // Solo libera su propio trabajo: uno cancelado no quita el `busy` del siguiente.
                if (work == mine) transient.update { it.copy(busy = false) }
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
    SyncResult.RATE_LIMITED -> "La nube pide esperar. Se reintenta en un rato."
    SyncResult.SERVER_ERROR -> "La nube no responde. Se reintenta solo."
    SyncResult.FAILED -> "No se pudo sincronizar. Se reintenta solo."
    SyncResult.STUCK -> "Una tarea no se pudo subir. Se reintenta en la próxima."
}

/** Texto de una llamada a la nube que no salió. */
internal fun remoteProblemText(r: Remote<*>): String = when (r) {
    is Remote.Ok -> ""
    Remote.Offline -> "Sin conexión. Inténtalo otra vez."
    Remote.Unauthorized -> "Sesión caducada. Vuelve a entrar."
    is Remote.Failed -> "No se pudo. Inténtalo otra vez."
}

/** `Sincronizado 12/12 13:05`. */
internal fun syncedLine(atMillis: Long, zone: TimeZone): String {
    val at = Instant.fromEpochMilliseconds(atMillis).toLocalDateTime(zone)
    fun two(n: Int) = n.toString().padStart(2, '0')
    return "Sincronizado ${two(at.day)}/${two(at.month.ordinal + 1)} ${two(at.hour)}:${two(at.minute)}"
}
