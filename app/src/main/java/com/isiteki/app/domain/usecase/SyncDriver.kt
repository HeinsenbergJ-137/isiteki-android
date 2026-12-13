package com.isiteki.app.domain.usecase

import com.isiteki.app.domain.model.Account
import com.isiteki.app.domain.repository.SyncScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate

/**
 * Cuándo se sincronizan las tareas (D-044, O-013): en primer plano con cada cambio y al abrir la app,
 * y de fondo con [scheduler] mientras hay sesión y se usan los datos reales.
 *
 * @param sync una pasada (`SyncTasks.run`); un error inesperado cuenta como [SyncResult.FAILED].
 * @param reschedule reprograma los avisos tras una pasada de fondo que pudo escribir en la base.
 */
class SyncDriver(
    private val sync: suspend () -> SyncResult,
    private val scheduler: SyncScheduler,
    private val reschedule: suspend () -> Unit,
    private val debounceMs: Long = SYNC_DEBOUNCE_MS,
) {
    /**
     * Vigila la cuenta y los cambios de tareas ([changes] emite la cuenta con cada cambio). Sin
     * [enabled] (modo prueba o compilación sin Supabase) quita la sincronización de fondo y termina.
     * Una pasada nunca se cancela a medias por sus propias escrituras: los cambios que llegan
     * mientras sincroniza se juntan en una sola pasada después (`conflate`).
     */
    suspend fun drive(enabled: Boolean, changes: Flow<Account?>) {
        if (!enabled) {
            scheduler.cancel()
            return
        }
        changes.conflate().collect { account ->
            if (account == null) {
                scheduler.cancel()
                return@collect
            }
            scheduler.schedule()
            delay(debounceMs)
            syncNow()
        }
    }

    /**
     * Una pasada en primer plano. Si no pudo terminar (sin red o con la nube fallando), pide una de
     * fondo para cuando vuelva la red, que no depende de que la app siga abierta. Los avisos no se
     * reprograman aquí: con el proceso vivo, el vigilante de avisos ya observa la tabla de tareas.
     */
    suspend fun syncNow(): SyncResult {
        val result = safeSync()
        if (shouldRetrySync(result, attempt = 0)) scheduler.syncSoon()
        return result
    }

    /**
     * Una pasada de fondo en su intento [attempt] (0 el primero); `true` si hay que reintentarla.
     * Reprograma los avisos siempre que la pasada pudo escribir (todo salvo [SyncResult.DISABLED]):
     * el proceso puede morir al terminar el trabajo, antes de que el vigilante de avisos reaccione.
     */
    suspend fun backgroundPass(attempt: Int): Boolean {
        val result = safeSync()
        if (result != SyncResult.DISABLED) {
            try {
                reschedule()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // El vigilante de avisos lo vuelve a intentar con el siguiente cambio.
            }
        }
        return shouldRetrySync(result, attempt)
    }

    private suspend fun safeSync(): SyncResult = try {
        sync()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        SyncResult.FAILED
    }
}

/** Pausa para juntar escrituras seguidas antes de sincronizar. */
const val SYNC_DEBOUNCE_MS = 2_000L

/** Reintentos de una pasada de fondo antes de esperar a la siguiente (la periódica sigue). */
const val SYNC_MAX_RETRIES = 5

/**
 * Si una pasada que terminó en [result] se reintenta (con espera exponencial) en su intento [attempt].
 * Sin red o con la nube fallando (también 429 y 5xx), sí, hasta [SYNC_MAX_RETRIES]. Sin sesión, sin perfil, con otra
 * cuenta, en el modo prueba o con filas que la nube no admite ([SyncResult.STUCK]), reintentar
 * enseguida no cambia nada: lo pendiente se vuelve a subir en la siguiente pasada normal.
 */
fun shouldRetrySync(result: SyncResult, attempt: Int): Boolean =
    result in RETRIED && attempt < SYNC_MAX_RETRIES

private val RETRIED = setOf(SyncResult.OFFLINE, SyncResult.RATE_LIMITED, SyncResult.SERVER_ERROR, SyncResult.FAILED)
