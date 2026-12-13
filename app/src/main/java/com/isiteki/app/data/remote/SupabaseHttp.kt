package com.isiteki.app.data.remote

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Proyecto de Supabase de esta compilación (D-044): URL y clave publicable, públicas por diseño (la
 * seguridad la pone RLS). Vacías si la compilación no tiene `supabase.properties`.
 */
data class SupabaseConfig(val url: String, val publishableKey: String) {
    val isConfigured: Boolean get() = url.startsWith("https://") && publishableKey.isNotBlank()
}

/** Respuesta HTTP en crudo. `code` 0 = sin conexión. */
internal data class HttpReply(val code: Int, val body: String) {
    val ok: Boolean get() = code in 200..299
}

/**
 * HTTP mínimo hacia Supabase con `HttpURLConnection` (sin dependencias): Auth (`/auth/v1`) y
 * PostgREST (`/rest/v1`). Siempre en `Dispatchers.IO`.
 */
internal open class SupabaseHttp(private val config: SupabaseConfig) {
    open suspend fun request(
        method: String,
        path: String,
        body: String? = null,
        token: String? = null,
        headers: Map<String, String> = emptyMap(),
    ): HttpReply = withContext(Dispatchers.IO) {
        try {
            val connection = URL(config.url.trimEnd('/') + path).openConnection() as HttpURLConnection
            try {
                connection.requestMethod = method
                connection.connectTimeout = TIMEOUT_MS
                connection.readTimeout = TIMEOUT_MS
                connection.setRequestProperty("apikey", config.publishableKey)
                connection.setRequestProperty("Authorization", "Bearer ${token ?: config.publishableKey}")
                connection.setRequestProperty("Accept", "application/json")
                headers.forEach { (k, v) -> connection.setRequestProperty(k, v) }
                if (body != null) {
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/json")
                    connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                }
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                HttpReply(code, stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty())
            } finally {
                connection.disconnect()
            }
        } catch (e: IOException) {
            HttpReply(0, e.message.orEmpty())
        }
    }

    private companion object {
        const val TIMEOUT_MS = 15_000
    }
}
