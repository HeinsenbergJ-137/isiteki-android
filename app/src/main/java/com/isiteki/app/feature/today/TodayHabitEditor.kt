package com.isiteki.app.feature.today

import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.repository.HabitRepository
import com.isiteki.app.domain.repository.HabitWriteResult
import com.isiteki.app.domain.rules.HabitDraft
import com.isiteki.app.domain.rules.draftOf
import com.isiteki.app.domain.rules.habitNameInput
import com.isiteki.app.domain.rules.validateHabitDraft
import com.isiteki.app.ui.components.EditorUi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

/**
 * Hoja de edición de un hábito desde Hoy (`Editar hábito ›` de «Solo hoy»): editar y archivar. Los
 * hábitos se crean en Mes (D-031). Separada de [TodayViewModel], que le delega los eventos.
 */
internal class TodayHabitEditor(
    private val scope: CoroutineScope,
    private val habits: HabitRepository,
    private val transient: MutableStateFlow<Transient>,
    private val latestHabits: () -> List<HabitWithSchedules>,
    private val today: () -> LocalDate?,
    private val notice: (String) -> Unit,
) {
    fun open(habitId: String) {
        val today = today() ?: return
        val item = latestHabits().firstOrNull { it.habit.id == habitId } ?: return
        val draft = draftOf(item, today)
        transient.value = transient.value.copy(editor = EditorUi(habitId, draft, validateHabitDraft(draft)))
    }

    fun update(draft: HabitDraft) {
        val editor = transient.value.editor ?: return
        val cleaned = draft.copy(name = habitNameInput(draft.name))
        transient.value = transient.value.copy(editor = editor.copy(draft = cleaned, errors = validateHabitDraft(cleaned)))
    }

    fun dismiss() {
        transient.value = transient.value.copy(editor = null)
    }

    fun save() {
        val editor = transient.value.editor ?: return
        // Hoy solo edita («Editar hábito ›» de «Solo hoy»): los hábitos se crean en Mes (D-031).
        val habitId = editor.habitId ?: return
        if (!editor.canSave) return
        // En curso desde ya: un segundo toque en GUARDAR no guarda dos veces.
        transient.value = transient.value.copy(editor = editor.copy(saving = true))
        scope.launch {
            val result = try {
                habits.update(habitId, editor.draft)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (result == HabitWriteResult.Ok) {
                transient.value = transient.value.copy(editor = null)
            } else {
                transient.value = transient.value.copy(editor = transient.value.editor?.copy(saving = false))
                notice("No se pudo guardar el hábito.")
            }
        }
    }

    fun askArchive() {
        val editor = transient.value.editor ?: return
        transient.value = transient.value.copy(editor = editor.copy(confirmArchive = true))
    }

    fun cancelArchive() {
        val editor = transient.value.editor ?: return
        transient.value = transient.value.copy(editor = editor.copy(confirmArchive = false))
    }

    fun confirmArchive() {
        val habitId = transient.value.editor?.habitId ?: return
        scope.launch {
            habits.archive(habitId)
            transient.value = transient.value.copy(editor = null)
        }
    }
}
