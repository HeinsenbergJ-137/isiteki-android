package com.isiteki.app.feature.tasks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.isiteki.app.domain.repository.TaskRepository
import com.isiteki.app.domain.repository.TaskResult
import com.isiteki.app.domain.repository.TaskSchedule
import com.isiteki.app.domain.rules.taskDayCount
import com.isiteki.app.domain.rules.taskDoneLine
import com.isiteki.app.domain.rules.taskTitleInput
import com.isiteki.app.domain.time.DateProvider
import com.isiteki.app.domain.usecase.TaskDoneCue
import com.isiteki.app.ui.components.SystemNoticeUi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/**
 * TAREAS (D-041): capturar en el inbox, clarificar (día y hora) y completar. No contiene reglas:
 * valida y escribe el repositorio con `TaskRules`.
 */
class TasksViewModel(
    private val dates: DateProvider,
    private val tasks: TaskRepository,
    private val doneCue: TaskDoneCue,
) : ViewModel() {
    private val transient = MutableStateFlow(TasksTransient())
    private var noticeId = 0L

    /** Guarda síncrona contra el doble toque: una escritura a la vez. */
    private var busy = false

    val state: StateFlow<TasksUiState> = combine(dates.today, tasks.observeTasks(), transient, ::tasksUiState)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TasksUiState())

    fun selectTab(tab: TasksTab) = transient.update { it.copy(tab = tab) }

    fun setDraft(text: String) = transient.update { it.copy(draft = taskTitleInput(text)) }

    /** Alta rápida: en INBOX captura sin fecha; en PRÓXIMO, para hoy. Vacío no hace nada. */
    fun add() {
        val current = transient.value
        if (current.draft.isBlank()) return
        write {
            val due = if (current.tab == TasksTab.UPCOMING) dates.currentDate() else null
            when (val result = tasks.add(current.draft, due)) {
                // Solo se limpia lo que se envió: lo que se haya empezado a escribir mientras guardaba se queda.
                is TaskResult.Ok -> transient.update { if (it.draft == current.draft) it.copy(draft = "") else it }
                is TaskResult.Invalid -> notice(result.errors.joinToString(" ") { taskErrorText(it) })
                else -> notice(WRITE_FAILED)
            }
        }
    }

    /** Marca o desmarca [id]. Al completar, la línea de evidencia del día (`3 de 5 hoy.`). */
    fun toggle(id: String, done: Boolean) = write {
        when (val result = tasks.setDone(id, done)) {
            is TaskResult.Ok -> if (done) {
                transient.update { it.copy(doneTick = it.doneTick + 1) }
                doneCue.play()
                notice(taskDoneLine(taskDayCount(tasks.observeTasks().first(), dates.currentDate())))
            }
            is TaskResult.Unchanged -> Unit
            TaskResult.Locked -> notice("Se completó otro día: ya no se desmarca.")
            is TaskResult.Invalid -> notice(result.errors.joinToString(" ") { taskErrorText(it) })
            TaskResult.NotFound, TaskResult.NoProfile, TaskResult.Stale -> notice(WRITE_FAILED)
        }
    }

    // ---- Hoja de una tarea ----

    fun open(id: String) {
        viewModelScope.launch {
            // Foto fija a propósito: el borrador de la hoja parte de la tarea tal como está al abrirla.
            val task = tasks.observeTasks().first().firstOrNull { it.id == id && !it.isDone } ?: return@launch
            val seen = TaskSchedule(task.dueDate, task.dueTime)
            transient.update { it.copy(sheet = SheetDraft(task.id, task.title, task.dueDate, task.dueTime, task.alarm, seen)) }
        }
    }

    fun closeSheet() = transient.update { it.copy(sheet = null) }

    fun setSheetTitle(text: String) = sheet { it.copy(title = taskTitleInput(text), errors = emptySet()) }

    /** Elige el día; `null` devuelve la tarea al inbox (y le quita la hora: sin día no avisa). */
    fun pickDate(date: LocalDate?) = sheet { it.copy(date = date, time = if (date == null) null else it.time, errors = emptySet()) }

    fun pickTime(time: LocalTime?) = sheet { it.copy(time = time, errors = emptySet()) }

    /** `AVISO` o `ALARMA` (D-042): cómo suena el aviso de la tarea. */
    fun pickAlarm(alarm: Boolean) = sheet { it.copy(alarm = alarm) }

    fun save() {
        val draft = transient.value.sheet ?: return
        write {
            // Lo que no se tocó en la hoja no pisa lo que cambió entretanto (el asistente, el otro móvil).
            val title = if (draft.title == draft.seenTitle) {
                tasks.observeTasks().first().firstOrNull { it.id == draft.id }?.title ?: draft.title
            } else {
                draft.title
            }
            val alarm = draft.alarm.takeIf { it != draft.seenAlarm }
            when (val result = tasks.update(draft.id, title, draft.date, draft.time, draft.seen, alarm)) {
                is TaskResult.Ok, is TaskResult.Unchanged -> closeSheet()
                is TaskResult.Invalid -> sheet { it.copy(errors = result.errors) }
                // Se movió desde el aviso mientras la hoja estaba abierta: se cierra sin pisar ese cambio.
                TaskResult.Stale -> {
                    closeSheet()
                    notice("La tarea cambió mientras la editabas. Ábrela otra vez.")
                }
                else -> {
                    closeSheet()
                    notice(WRITE_FAILED)
                }
            }
        }
    }

    /** Primer toque de `BORRAR`: pide confirmación en la misma hoja. */
    fun askDelete() = sheet { it.copy(confirmDelete = true) }

    fun delete() {
        val draft = transient.value.sheet ?: return
        write {
            tasks.delete(draft.id)
            closeSheet()
            notice("Tarea borrada.")
        }
    }

    fun onNoticeShown(id: Long) = transient.update { if (it.notice?.id == id) it.copy(notice = null) else it }

    private fun sheet(change: (SheetDraft) -> SheetDraft) = transient.update { it.copy(sheet = it.sheet?.let(change)) }

    private fun notice(text: String) = transient.update { it.copy(notice = SystemNoticeUi(++noticeId, text)) }

    /** Lanza una escritura: una a la vez, y un fallo inesperado deja la pantalla reintentable. */
    private fun write(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notice(WRITE_FAILED)
            } finally {
                busy = false
            }
        }
    }

    private companion object {
        const val WRITE_FAILED = "No se pudo guardar. Inténtalo otra vez."
    }
}
