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
class SupabaseAccount(
    context: Context,
    private val config: SupabaseConfig,
    private val dates: DateProvider,
) : AccountRepository {
    private val http = SupabaseHttp(config)
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private val account = MutableStateFlow(readAccount())
    private val lastSync = MutableStateFlow(prefs.getLong(KEY_LAST_SYNC, 0L).takeIf { it > 0 })
    private val refreshing = Mutex()

    /** Sube al salir, al entrar y al perder la sesión: lo que empezó antes no vuelve a guardar nada. */
    private val generation = AtomicLong(0)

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

    override suspend fun verify(email: String, code: String): AccountResult {
        if (!isConfigured) return AccountResult.NOT_CONFIGURED
        val body = JSONObject().put("type", "email").put("email", email).put("token", code).toString()
        val reply = http.request("POST", "/auth/v1/verify", body)
        return when {
            reply.ok -> if (saveSession(reply.body, generation.incrementAndGet())) AccountResult.OK else AccountResult.FAILED
            reply.code == 0 -> AccountResult.OFFLINE
            reply.code in 400..422 -> AccountResult.INVALID_CODE
            else -> AccountResult.FAILED
        }
    }

    override suspend fun signOut() {
        // Primero se invalida: un refresco o una sincronización en vuelo ya no guarda nada.
        generation.incrementAndGet()
        val token = prefs.getString(KEY_ACCESS, null)
        prefs.edit { clear() }
        account.value = null
        lastSync.value = null
        // Cierra solo esta sesión en Supabase (`scope=local`): los otros móviles de la cuenta siguen dentro.
        if (token != null && isConfigured) http.request("POST", "/auth/v1/logout?scope=local", "{}", token)
    }

    override suspend fun accessToken(): String? = refreshing.withLock {
        val started = generation.get()
        val token = prefs.getString(KEY_ACCESS, null) ?: return null
        if (prefs.getLong(KEY_EXPIRES, 0L) - REFRESH_MARGIN_MS > dates.nowMillis()) return token
        val refresh = prefs.getString(KEY_REFRESH, null) ?: return null
        val reply = http.request("POST", "/auth/v1/token?grant_type=refresh_token", JSONObject().put("refresh_token", refresh).toString())
        // Se salió o se entró con otra cuenta mientras renovaba: la respuesta ya no es de nadie.
        if (generation.get() != started) return null
        when {
            reply.ok && saveSession(reply.body, started) -> prefs.getString(KEY_ACCESS, null)
            // El refresco ya no vale (sesión cerrada en otro sitio): hay que volver a entrar.
            reply.code in 400..401 -> {
                generation.incrementAndGet()
                prefs.edit { remove(KEY_ACCESS).remove(KEY_REFRESH) }
                account.value = null
                null
            }
            else -> null
        }
    }

    override suspend fun session(): SessionResult {
        val started = generation.get()
        val user = account.value ?: return SessionResult.SignedOut
        val token = accessToken()
        return when {
            generation.get() != started || account.value?.userId != user.userId -> SessionResult.SignedOut
            token == null -> if (account.value == null) SessionResult.SignedOut else SessionResult.Offline
            else -> SessionResult.Ok(Session(user.userId, token, started))
        }
    }

    override fun isCurrent(generation: Long): Boolean = this.generation.get() == generation && account.value != null

    override fun tokenRejected() {
        prefs.edit { putLong(KEY_EXPIRES, 0L) }
    }

    override suspend fun syncCursor(): Long = prefs.getLong(KEY_CURSOR, 0L)

    override suspend fun setSyncCursor(revision: Long, atMillis: Long) {
        prefs.edit { putLong(KEY_CURSOR, revision).putLong(KEY_LAST_SYNC, atMillis) }
        lastSync.value = atMillis
    }

    override fun observeLastSync(): Flow<Long?> = lastSync

    /** Guarda la sesión de [json] si la generación sigue siendo [expected]. */
    private fun saveSession(json: String, expected: Long): Boolean = runCatching {
        if (generation.get() != expected) return false
        val o = JSONObject(json)
        val user = o.getJSONObject("user")
        val expiresIn = o.optLong("expires_in", DEFAULT_EXPIRES_S)
        val userId = user.getString("id")
        val email = user.optString("email")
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
        true
    }.getOrDefault(false)

    private fun readAccount(): Account? {
        val user = prefs.getString(KEY_USER, null) ?: return null
        if (prefs.getString(KEY_REFRESH, null) == null) return null
        return Account(user, prefs.getString(KEY_EMAIL, null).orEmpty())
    }

    private companion object {
        const val FILE = "isiteki_session"
        const val KEY_ACCESS = "access_token"
        const val KEY_REFRESH = "refresh_token"
        const val KEY_EXPIRES = "expires_at"
        const val KEY_USER = "user_id"
        const val KEY_EMAIL = "email"
        const val KEY_CURSOR = "task_cursor"
        const val KEY_LAST_SYNC = "last_sync"
        const val DEFAULT_EXPIRES_S = 3600L
        const val REFRESH_MARGIN_MS = 60_000L
    }
}
