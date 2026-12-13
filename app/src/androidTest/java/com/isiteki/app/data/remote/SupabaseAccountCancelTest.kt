package com.isiteki.app.data.remote

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.repository.AccountResult
import com.isiteki.app.domain.time.DateProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Acceso cancelado mientras se canjea el código (auditoría de la pila, 19) con `SupabaseAccount` real,
 * preferencias reales y un HTTP falso. Usa su propio archivo de preferencias: la sesión real no se toca.
 */
// Nombres con guiones bajos: DEX no admite espacios en nombres de métodos por debajo de API 30.
@RunWith(AndroidJUnit4::class)
class SupabaseAccountCancelTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val config = SupabaseConfig("https://prueba.supabase.co", "clave")

    private class FakeHttp(config: SupabaseConfig) : SupabaseHttp(config) {
        val calls = mutableListOf<Pair<String, String?>>()

        override suspend fun request(method: String, path: String, body: String?, token: String?, headers: Map<String, String>): HttpReply {
            calls += path to token
            return when {
                path.startsWith("/auth/v1/verify") -> HttpReply(200, SESSION)
                path.startsWith("/auth/v1/logout") -> HttpReply(204, "")
                else -> HttpReply(404, "")
            }
        }
    }

    private object Dates : DateProvider {
        override val today: StateFlow<LocalDate> = MutableStateFlow(LocalDate(2026, 12, 13))
        override val timeOfDay: StateFlow<LocalTime> = MutableStateFlow(LocalTime(12, 0))
        override fun currentDate(): LocalDate = today.value
        override fun nowMillis(): Long = 1_800_000_000_000L
    }

    private fun account(http: SupabaseHttp) = SupabaseAccount(context, config, Dates, http, FILE)

    @After
    fun tearDown() {
        context.deleteSharedPreferences(FILE)
    }

    @Test
    fun cancelar_antes_de_guardar_no_publica_la_sesion_y_la_cierra_en_supabase() = runBlocking {
        val http = FakeHttp(config)
        val account = account(http)
        val result = account.verify("jesus@ejemplo.com", "123456") { false }
        assertThat(result).isEqualTo(AccountResult.FAILED)
        assertThat(account.current()).isNull()
        assertThat(account.accessToken()).isNull()
        // Ni siquiera al volver a abrir la app (preferencias releídas) aparece la sesión.
        assertThat(account(FakeHttp(config)).current()).isNull()
        // La sesión que Supabase abrió se cierra con su propio token.
        assertThat(http.calls).contains("/auth/v1/logout?scope=local" to "token-a")
    }

    @Test
    fun sin_cancelar_la_sesion_se_publica_y_no_se_cierra() = runBlocking {
        val http = FakeHttp(config)
        val account = account(http)
        assertThat(account.verify("jesus@ejemplo.com", "123456") { true }).isEqualTo(AccountResult.OK)
        assertThat(account.current()?.userId).isEqualTo("u-1")
        assertThat(account.accessToken()).isEqualTo("token-a")
        assertThat(http.calls.map { it.first }).doesNotContain("/auth/v1/logout?scope=local")
    }

    private companion object {
        const val FILE = "isiteki_session_cancel_test"
        const val SESSION =
            """{"access_token":"token-a","refresh_token":"refresh-a","expires_in":3600,"user":{"id":"u-1","email":"jesus@ejemplo.com"}}"""
    }
}
