package com.isiteki.app.feature.month

import com.isiteki.app.domain.model.LifeMark
import com.isiteki.app.domain.repository.LifeMarkRepository
import com.isiteki.app.domain.repository.LifeMarkResult
import com.isiteki.app.domain.rules.lifeMarkLabelInput
import com.isiteki.app.domain.rules.lifeWeekFirstDay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

/**
 * Fechas marcadas en VIDA (D-039): tocar una semana, `MARCAR FECHA`, editar y borrar. Vive aparte del
 * ViewModel de Mes y comparte su estado efímero. Valida el repositorio (`validateLifeMark`).
 */
internal class MonthLifeMarks(
    private val scope: CoroutineScope,
    private val marks: LifeMarkRepository,
    private val transient: MutableStateFlow<MonthTransient>,
    private val life: () -> LifeUi,
    /** Marcas del último estado. */
    private val current: () -> List<LifeMark>,
    private val birthDate: () -> LocalDate?,
    private val notice: (String) -> Unit,
) {
    /** Toca la semana [index]; tocar la misma la deja sin elegir. */
    fun selectWeek(index: Int) = transient.update { it.copy(lifeWeek = if (it.lifeWeek == index) null else index, markDraft = null) }

    /** `MARCAR FECHA`: nueva marca en el primer día de la semana tocada. */
    fun openNew() {
        val week = life().selected ?: return
        val birth = birthDate() ?: return
        if (!life().canMark) return
        transient.update { it.copy(markDraft = MarkDraft(null, lifeWeekFirstDay(birth, week), "")) }
    }

    /** Toca la línea de una marca: se abre para editarla o borrarla. */
    fun open(id: String) {
        val mark = current().firstOrNull { it.id == id } ?: return
        transient.update { it.copy(markDraft = MarkDraft(mark.id, mark.date, mark.label)) }
    }

    fun setLabel(text: String) = draft { it.copy(label = lifeMarkLabelInput(text), confirmDelete = false, writeError = null) }

    fun pickDate(open: Boolean) = draft { it.copy(pickingDate = open) }

    fun setDate(date: LocalDate) = draft { it.copy(date = date, pickingDate = false, confirmDelete = false, writeError = null) }

    /** Elegir semana sin tocar el lienzo (lectores de pantalla): la semana actual (Codex 8.2, hallazgo 6). */
    fun selectCurrentWeek() {
        val current = life().current ?: return
        transient.update { it.copy(lifeWeek = current, markDraft = null) }
    }

    fun close() = transient.update { it.copy(markDraft = null) }

    /** Guarda y cierra solo si Room lo acepta; si no, el borrador sigue con el motivo (Codex 8.2, hallazgo 7). */
    fun save() {
        val draft = transient.value.markDraft ?: return
        if (life().editor?.canSave != true) return
        draft { it.copy(saving = true, writeError = null) }
        scope.launch {
            val result = try {
                draft.id?.let { marks.update(it, draft.date, draft.label) } ?: marks.add(draft.date, draft.label)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            when (result) {
                LifeMarkResult.Ok -> close()
                is LifeMarkResult.Invalid -> draft {
                    it.copy(saving = false, writeError = result.errors.minByOrNull { e -> e.ordinal }?.let(::lifeMarkErrorText))
                }
                else -> {
                    draft { it.copy(saving = false) }
                    notice("No se pudo guardar.")
                }
            }
        }
    }

    /** `BORRAR`: el primer toque pide confirmación, el segundo borra. */
    fun delete() {
        val draft = transient.value.markDraft ?: return
        val id = draft.id ?: return
        if (!draft.confirmDelete) {
            draft { it.copy(confirmDelete = true) }
            return
        }
        close()
        write { marks.delete(id) }
    }

    private fun draft(change: (MarkDraft) -> MarkDraft) = transient.update { t -> t.copy(markDraft = t.markDraft?.let(change)) }

    private fun write(block: suspend () -> LifeMarkResult) {
        scope.launch {
            val ok = try {
                block() == LifeMarkResult.Ok
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                false
            }
            if (!ok) notice("No se pudo guardar.")
        }
    }
}
