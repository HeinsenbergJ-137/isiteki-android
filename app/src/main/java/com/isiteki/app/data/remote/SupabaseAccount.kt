package com.isiteki.app.data.remote

import android.content.Context
import androidx.core.content.edit
import com.isiteki.app.domain.model.Account
import com.isiteki.app.domain.repository.AccountRepository
import com.isiteki.app.domain.repository.AccountResult
import com.isiteki.app.domain.repository.Session
import com.isiteki.app.domain.repository.SessionResult
import com.isiteki.app.domain.time.DateProvider
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

/**
 * Cuenta con Supabase Auth y código por correo (D-044): `POST /auth/v1/otp` manda el código y
 * `POST /auth/v1/verify` lo canjea por una sesión, que se renueva con el token de refresco. La sesión
 * vive en preferencias privadas del móvil (fuera de las copias, D-013) y solo con los datos reales.
 */
class SupabaseAccount internal constructor(
    context: Context,
    private val config: SupabaseConfig,
    private val dates: DateProvider,
    private val http: SupabaseHttp,
    prefsFile: String,
) : AccountRepository {
    constructor(context: Context, config: SupabaseConfig, dates: DateProvider) : this(context, config, dates, SupabaseHttp(config), FILE)

    private val prefs = context.applicationContext.getSharedPreferences(prefsFile, Context.MODE_PRIVATE)
    private val account = MutableStateFlow(readAccount())
    private val lastSync = MutableStateFlow(prefs.getLong(KEY_LAST_SYNC, 0L).takeIf { it > 0 })
    private val refreshing = Mutex()

    /** Sube al salir, al entrar y al perder la sesión: lo que empezó antes no vuelve a guardar nada. */
    private val generation = AtomicLong(0)

    /** Generación, cuenta y credenciales cambian siempre juntas, bajo este cerrojo. */
    private val lock = Any()

    private data class Credentials(val generation: Long, val token: String?, val expires: Long, val refresh: String?)

    override val isConfigured: Boolean get() = config.isConfigured

    override fun observe(): Flow<Account?> = account

    override fun current(): Account? = account.value

    override suspend fun sendCode(email: String): AccountResult {
        if (!isConfigured) return AccountResult.NOT_CONFIGURED
        val body = JSONObject().put("email", email).put("create_user", true).toString()
        val reply = http.request("POST", "/auth/v1/otp", body)
        return when {
            reply.ok -> AccountResult.CODE_SENT
            reply.code == 0 -> AccountResult.OFFLINE
            reply.code in 400..422 -> AccountResult.INVALID_EMAIL
            else -> AccountResult.FAILED
        }
    }

    override suspend fun verify(email: String, code: String, stillWanted: () -> Boolean): AccountResult {
        if (!isConfigured) return AccountResult.NOT_CONFIGURED
        val body = JSONObject().put("type", "email").put("email", email).put("token", code).toString()
        val reply = http.request("POST", "/auth/v1/verify", body)
        return when {
            // Entrar es una sesión nueva: lo que estuviera en vuelo con la anterior deja de valer.
            reply.ok -> when (saveSession(reply.body, expected = null, stillWanted)) {
                Saved.YES -> AccountResult.OK
                Saved.CANCELLED -> {
                    // Acceso cancelado: la sesión recién abierta en Supabase se cierra sin haberse guardado.
                    accessTokenOf(reply.body)?.let { http.request("POST", "/auth/v1/logout?scope=local", "{}", it) }
                    AccountResult.FAILED
                }
                Saved.NO -> AccountResult.FAILED
            }
            reply.code == 0 -> AccountResult.OFFLINE
            reply.code in 400..422 -> AccountResult.INVALID_CODE
            else -> AccountResult.FAILED
        }
    }

    override suspend fun signOut() {
        // Primero se invalida y se olvida, de una vez: un refresco o una sincronización en vuelo ya no guarda nada.
        val token = synchronized(lock) {
            generation.incrementAndGet()
            val token = prefs.getString(KEY_ACCESS, null)
            prefs.edit { clear() }
            account.value = null
            lastSync.value = null
            token
        }
        // Cierra solo esta sesión en Supabase (`scope=local`): los otros móviles de la cuenta siguen dentro.
        if (token != null && isConfigured) http.request("POST", "/auth/v1/logout?scope=local", "{}", token)
    }

    override suspend fun accessToken(): String? = refreshing.withLock {
        val (started, token, expires, refresh) = synchronized(lock) {
            Credentials(
                generation.get(),
                prefs.getString(KEY_ACCESS, null),
                prefs.getLong(KEY_EXPIRES, 0L),
                prefs.getString(KEY_REFRESH, null),
            )
        }
        if (token == null) return null
        if (expires - REFRESH_MARGIN_MS > dates.nowMillis()) return token
        if (refresh == null) return null
        val reply = http.request("POST", "/auth/v1/token?grant_type=refresh_token", JSONObject().put("refresh_token", refresh).toString())
        when {
            // Si se salió o se entró con otra cuenta mientras renovaba, saveSession no guarda nada.
            reply.ok -> {
                val saved = saveSession(reply.body, expected = started) == Saved.YES
                if (saved) synchronized(lock) { prefs.getString(KEY_ACCESS, null) } else null
            }
            // El refresco ya no vale (sesión cerrada en otro sitio): hay que volver a entrar.
            reply.code in 400..401 -> synchronized(lock) {
                if (generation.get() == started) {
                    generation.incrementAndGet()
                    prefs.edit { remove(KEY_ACCESS).remove(KEY_REFRESH) }
                    account.value = null
                }
                null
            }
            else -> null
        }
    }

    override suspend fun session(): SessionResult {
        // Renueva si hace falta; después, usuario, token y generación se leen de una vez.
        val fresh = accessToken()
        return synchronized(lock) {
            val user = account.value
            val token = prefs.getString(KEY_ACCESS, null)
            when {
                user == null || prefs.getString(KEY_USER, null) != user.userId -> SessionResult.SignedOut
                fresh == null || token == null -> SessionResult.Offline
                else -> SessionResult.Ok(Session(user.userId, token, generation.get()))
            }
        }
    }

    override fun isCurrent(generation: Long): Boolean = synchronized(lock) { this.generation.get() == generation && account.value != null }

    override fun tokenRejected() {
        synchronized(lock) { prefs.edit { putLong(KEY_EXPIRES, 0L) } }
    }

    override suspend fun syncCursor(): Long = prefs.getLong(KEY_CURSOR, 0L)

    override suspend fun setSyncCursor(revision: Long, atMillis: Long?) {
        synchronized(lock) {
            prefs.edit {
                putLong(KEY_CURSOR, revision)
                if (atMillis != null) putLong(KEY_LAST_SYNC, atMillis)
            }
            if (atMillis != null) lastSync.value = atMillis
        }
    }

    override fun observeLastSync(): Flow<Long?> = lastSync

    /**
     * Guarda la sesión de [json] junto con la cuenta, de una vez. Con [expected] (un refresco), solo si
     * la generación sigue siendo esa; sin él (entrar), abre una generación nueva.
     */
    private fun saveSession(json: String, expected: Long?, stillWanted: () -> Boolean = { true }): Saved = runCatching {
        val o = JSONObject(json)
        val user = o.getJSONObject("user")
        val expiresIn = o.optLong("expires_in", DEFAULT_EXPIRES_S)
        val userId = user.getString("id")
        val email = user.optString("email")
        synchronized(lock) {
            if (expected != null && generation.get() != expected) return Saved.NO
            // Comprobado bajo el cerrojo: o se publica entera o no se publica nada (auditoría de la pila, 19).
            if (!stillWanted()) return Saved.CANCELLED
            if (expected == null) generation.incrementAndGet()
            // Otra cuenta en este móvil: el cursor de la anterior no sirve.
            val previous = prefs.getString(KEY_USER, null)
            prefs.edit {
                if (previous != null && previous != userId) remove(KEY_CURSOR).remove(KEY_LAST_SYNC)
                putString(KEY_ACCESS, o.getString("access_token"))
                putString(KEY_REFRESH, o.getString("refresh_token"))
                putLong(KEY_EXPIRES, dates.nowMillis() + expiresIn * 1000)
                putString(KEY_USER, userId)
                putString(KEY_EMAIL, email)
            }
            account.value = Account(userId, email)
        }
        Saved.YES
    }.getOrDefault(Saved.NO)

    private enum class Saved { YES, NO, CANCELLED }

    private fun accessTokenOf(json: String): String? = runCatching { JSONObject(json).getString("access_token") }.getOrNull()

    private fun readAccount(): Account? {
        val user = prefs.getString(KEY_USER, null) ?: return null
        if (prefs.getString(KEY_REFRESH, null) == null) return null
        return Account(user, prefs.getString(KEY_EMAIL, null).orEmpty())
    }

    companion object {
        /**
         * Olvida el cursor de tareas y la última sincronización, de forma síncrona (`commit`). Lo usa la
         * restauración de una copia (D-046) en el arranque, antes de crear la cuenta: la próxima pasada
         * vuelve a bajar todas las tareas.
         */
        fun resetSyncCursor(context: Context): Boolean =
            context.applicationContext.getSharedPreferences(
                FILE,
                Context.MODE_PRIVATE,
            ).edit().remove(KEY_CURSOR).remove(KEY_LAST_SYNC).commit()

        private const val FILE = "isiteki_session"
        private const val KEY_ACCESS = "access_token"
        private const val KEY_REFRESH = "refresh_token"
        private const val KEY_EXPIRES = "expires_at"
        private const val KEY_USER = "user_id"
        private const val KEY_EMAIL = "email"
        private const val KEY_CURSOR = "task_cursor"
        private const val KEY_LAST_SYNC = "last_sync"
        private const val DEFAULT_EXPIRES_S = 3600L
        private const val REFRESH_MARGIN_MS = 60_000L
    }
}
