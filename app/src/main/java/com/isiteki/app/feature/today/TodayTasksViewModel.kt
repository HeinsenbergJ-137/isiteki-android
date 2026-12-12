package com.isiteki.app.feature.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.isiteki.app.domain.model.Task
import com.isiteki.app.domain.repository.TaskRepository
import com.isiteki.app.domain.rules.TaskStatus
import com.isiteki.app.domain.rules.inboxTasks
import com.isiteki.app.domain.rules.overdueTasks
import com.isiteki.app.domain.rules.taskDayCount
import com.isiteki.app.domain.rules.taskStatus
import com.isiteki.app.domain.rules.tasksDoneOn
import com.isiteki.app.domain.rules.tasksDueOn
import com.isiteki.app.domain.time.DateProvider
import com.isiteki.app.ui.formatDayTag
import com.isiteki.app.ui.formatTime
import com.isiteki.app.ui.twoDigits
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

/** Fila de una tarea en Hoy. [label]: hora, o el día de una atrasada. */
data class TodayTaskUi(val id: String, val title: String, val done: Boolean, val label: String?, val overdue: Boolean)

/**
 * Bloque de tareas de Hoy (D-041): atrasadas, las de hoy y las hechas hoy.
 *
 * @param count `1 DE 3`; `null` si hoy no pide ninguna tarea.
 * @param inbox `INBOX 04 ›`: lo capturado sin día; `null` si el inbox está vacío.
 */
data class TodayTasksUi(val rows: List<TodayTaskUi> = emptyList(), val count: String? = null, val inbox: String? = null) {
    /** Sin tareas de hoy ni inbox, Hoy no muestra el bloque: se queda limpio. */
    val isEmpty: Boolean get() = rows.isEmpty() && inbox == null
}

/**
 * Tareas de Hoy. ViewModel propio y pequeño: el de Hoy solo sabe de hábitos, y las tareas no tocan
 * horas, racha ni celebraciones. Marca por la misma ruta que TAREAS (`TaskRepository.setDone`).
 */
class TodayTasksViewModel(dates: DateProvider, private val tasks: TaskRepository) : ViewModel() {
    val state: StateFlow<TodayTasksUi> = combine(dates.today, tasks.observeTasks(), ::todayTasksUi)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TodayTasksUi())

    /** Guarda síncrona contra el doble toque. */
    private var busy = false

    fun toggle(id: String, done: Boolean) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            try {
                tasks.setDone(id, done)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // La fila sigue como estaba: se puede volver a tocar.
            } finally {
                busy = false
            }
        }
    }
}

/** Datos del dominio → bloque de tareas de Hoy. Pura. */
internal fun todayTasksUi(today: LocalDate, tasks: List<Task>): TodayTasksUi {
    val count = taskDayCount(tasks, today)
    val rows = overdueTasks(tasks, today) + tasksDueOn(tasks, today) + tasksDoneOn(tasks, today)
    return TodayTasksUi(
        rows = rows.map { todayTaskRow(it, today) },
        count = if (count.isEmpty) null else "${count.done} DE ${count.total}",
        inbox = inboxTasks(tasks).size.takeIf { it > 0 }?.let { "INBOX ${twoDigits(it)} ›" },
    )
}

private fun todayTaskRow(task: Task, today: LocalDate): TodayTaskUi {
    val overdue = taskStatus(task, today) == TaskStatus.OVERDUE
    val time = task.dueTime?.let(::formatTime)
    val label = when {
        task.isDone -> null
        overdue -> listOfNotNull(task.dueDate?.let(::formatDayTag), time).joinToString(" · ")
        else -> time
    }
    return TodayTaskUi(task.id, task.title, task.isDone, label, overdue)
}
