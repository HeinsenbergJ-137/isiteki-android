package com.isiteki.app.data.remote

import com.isiteki.app.domain.model.RemoteTask
import com.isiteki.app.domain.repository.Remote
import com.isiteki.app.domain.repository.RemoteTaskStore
import java.net.URLEncoder
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import org.json.JSONArray
import org.json.JSONObject

/**
 * La tabla `tasks` de Supabase por PostgREST (D-044). RLS deja ver y escribir solo las de la sesión;
 * el dueño lo pone la nube (`auth.uid()`), nunca el móvil. El disparador de la tabla decide los
 * conflictos: un borrado es definitivo y una escritura más antigua no pisa la guardada.
 */
class SupabaseTaskStore(config: SupabaseConfig) : RemoteTaskStore {
    private val http = SupabaseHttp(config)

    override suspend fun push(token: String, rows: List<RemoteTask>): Remote<List<RemoteTask>> {
        val body = JSONArray(rows.map { it.toJson() }).toString()
        val reply = http.request(
            "POST",
            "/rest/v1/tasks?on_conflict=id&select=$COLUMNS",
            body,
            token,
            mapOf("Prefer" to "resolution=merge-duplicates,return=representation"),
        )
        return reply.toRows()
    }

    override suspend fun pull(token: String, since: Long, limit: Int): Remote<List<RemoteTask>> =
        http.request("GET", "/rest/v1/tasks?select=$COLUMNS&revision=gt.$since&order=revision.asc&limit=$limit", token = token).toRows()

    override suspend fun fetch(token: String, ids: List<String>): Remote<List<RemoteTask>> {
        // En tandas: una URL con cientos de ids puede pasar del límite del servidor (414).
        val rows = mutableListOf<RemoteTask>()
        for (chunk in ids.chunked(FETCH_CHUNK)) {
            val list = URLEncoder.encode(chunk.joinToString(","), "UTF-8")
            when (val r = http.request("GET", "/rest/v1/tasks?select=$COLUMNS&id=in.($list)", token = token).toRows()) {
                is Remote.Ok -> rows += r.value
                else -> return r
            }
        }
        return Remote.Ok(rows)
    }

    private fun HttpReply.toRows(): Remote<List<RemoteTask>> = when {
        ok -> runCatching { parse(body) }.fold({ Remote.Ok(it) }, { Remote.Failed(it.message.orEmpty()) })
        code == 0 -> Remote.Offline
        code == 401 -> Remote.Unauthorized
        else -> Remote.Failed("HTTP $code", code)
    }

    private companion object {
        const val FETCH_CHUNK = 50
        const val COLUMNS =
            "id,title,created_on,due_date,due_time,completed_on,completed_at,alarm,is_deleted,created_at,updated_at,revision"
    }
}

/** Las columnas que el móvil escribe: nunca `user_id` ni `revision`, que pone la nube. */
internal fun RemoteTask.toJson(): JSONObject = JSONObject()
    .put("id", id)
    .put("title", title)
    .put("created_on", createdOn.toString())
    .put("due_date", dueDate?.toString() ?: JSONObject.NULL)
    .put("due_time", dueTime?.toString() ?: JSONObject.NULL)
    .put("completed_on", completedOn?.toString() ?: JSONObject.NULL)
    .put("completed_at", completedAtMillis ?: JSONObject.NULL)
    .put("alarm", alarm && dueTime != null)
    .put("is_deleted", isDeleted)
    .put("created_at", createdAtMillis)
    .put("updated_at", updatedAtMillis)

internal fun parse(json: String): List<RemoteTask> {
    val array = JSONArray(json)
    return (0 until array.length()).map { i ->
        val o = array.getJSONObject(i)
        RemoteTask(
            id = o.getString("id"),
            title = o.getString("title"),
            createdOn = LocalDate.parse(o.getString("created_on")),
            dueDate = o.optStringOrNull("due_date")?.let(LocalDate::parse),
            // Postgres devuelve `09:00:00`: el móvil guarda horas y minutos.
            dueTime = o.optStringOrNull("due_time")?.let { LocalTime.parse(it.take(5)) },
            completedOn = o.optStringOrNull("completed_on")?.let(LocalDate::parse),
            completedAtMillis = if (o.isNull("completed_at")) null else o.getLong("completed_at"),
            alarm = o.optBoolean("alarm", false),
            isDeleted = o.optBoolean("is_deleted", false),
            createdAtMillis = o.getLong("created_at"),
            updatedAtMillis = o.getLong("updated_at"),
            revision = if (o.isNull("revision")) null else o.getLong("revision"),
        )
    }
}

private fun JSONObject.optStringOrNull(key: String): String? = if (isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }
