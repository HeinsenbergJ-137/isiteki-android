package com.isiteki.app.data.remote

import com.isiteki.app.domain.repository.AccountRepository
import com.isiteki.app.domain.repository.AssistantLinkRepository
import com.isiteki.app.domain.repository.Remote
import org.json.JSONObject

/**
 * Enlaces del asistente con las funciones `create_mcp_token` y `revoke_mcp_tokens` (D-045), siempre
 * con la sesión del usuario: la nube decide de quién es el enlace.
 */
class SupabaseAssistantLink(private val config: SupabaseConfig, private val account: AccountRepository) : AssistantLinkRepository {
    private val http = SupabaseHttp(config)

    override suspend fun create(timeZone: String): Remote<String> {
        val token = account.accessToken() ?: return Remote.Unauthorized
        val reply = http.request("POST", "/rest/v1/rpc/create_mcp_token", JSONObject().put("p_time_zone", timeZone).toString(), token)
        return when {
            // PostgREST devuelve el texto como JSON: `"isk_…"`.
            reply.ok -> runCatching { mcpUrl(config.url, reply.body.trim().removeSurrounding("\"")) }
                .fold({ Remote.Ok(it) }, { Remote.Failed(it.message.orEmpty()) })
            reply.code == 0 -> Remote.Offline
            reply.code == 401 -> Remote.Unauthorized
            else -> Remote.Failed("HTTP ${reply.code}")
        }
    }

    override suspend fun revoke(): Remote<Unit> {
        val token = account.accessToken() ?: return Remote.Unauthorized
        val reply = http.request("POST", "/rest/v1/rpc/revoke_mcp_tokens", "{}", token)
        return when {
            reply.ok -> Remote.Ok(Unit)
            reply.code == 0 -> Remote.Offline
            reply.code == 401 -> Remote.Unauthorized
            else -> Remote.Failed("HTTP ${reply.code}")
        }
    }
}

/** URL que se pega en el asistente: `https://<proyecto>.supabase.co/functions/v1/mcp?key=isk_…`. */
internal fun mcpUrl(base: String, secret: String): String {
    require(Regex("^isk_[0-9a-f]{64}$").matches(secret)) { "Enlace no válido" }
    return "${base.trimEnd('/')}/functions/v1/mcp?key=$secret"
}
