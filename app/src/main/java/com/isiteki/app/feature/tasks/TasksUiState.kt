package com.isiteki.app.feature.tasks

import com.isiteki.app.domain.model.Task
import com.isiteki.app.domain.repository.TaskSchedule
import com.isiteki.app.domain.rules.QuickDate
import com.isiteki.app.domain.rules.TaskError
import com.isiteki.app.domain.rules.TaskStatus
import com.isiteki.app.domain.rules.inboxTasks
import com.isiteki.app.domain.rules.overdueTasks
import com.isiteki.app.domain.rules.quickDates
import com.isiteki.app.domain.rules.taskDayCount
import com.isiteki.app.domain.rules.taskStatus
import com.isiteki.app.domain.rules.tasksDoneOn
import com.isiteki.app.domain.rules.tasksDueOn
import com.isiteki.app.domain.rules.upcomingTaskDays
import com.isiteki.app.domain.rules.withAlarmLabel
import com.isiteki.app.ui.components.SystemNoticeUi
import com.isiteki.app.ui.formatDayTag
import com.isiteki.app.ui.formatLongDate
import com.isiteki.app.ui.formatTime
import com.isiteki.app.ui.twoDigits
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus

/** Subpestañas de TAREAS (D-041): lo capturado sin clarificar y lo que ya tiene día. */
enum class TasksTab { INBOX, UPCOMING }

/** Fila de una tarea lista para pintar. [label]: hora o día de una atrasada. */
data class TaskRowUi(val id: String, val title: String, val done: Boolean, val label: String? = null, val overdue: Boolean = false)

/** Bloque de PRÓXIMO: `// ATRASADAS`, `// HOY · JUE 10`… */
data class TaskSectionUi(val title: String, val rows: List<TaskRowUi>)

/** Atajo de fecha de la hoja: `HOY`, `MAÑANA`, `SÁB 12`, `LUN 14`. */
data class QuickDateUi(val label: String, val date: LocalDate, val selected: Boolean)

/**
 * Hoja de una tarea abierta: título y cuándo.
 *
 * @param otherDate la fecha elegida si no es ninguno de los atajos (`12 ene 2027`); `null` si lo es o no hay.
 * @param pickerMin primer día que deja elegir el calendario (hoy) y [pickerMax] el último.
 */
data class TaskSheetUi(
    val title: String,
    val date: LocalDate?,
    val time: LocalTime?,
    /** `ALARMA` elegida (D-042); solo se ofrece con hora. */
    val alarm: Boolean = false,
    val quick: List<QuickDateUi>,
    val otherDate: String?,
    val pickerMin: LocalDate,
    val pickerMax: LocalDate,
    val errors: Set<TaskError> = emptySet(),
    val confirmDelete: Boolean = false,
)

data class TasksUiState(
    val loading: Boolean = true,
    val tab: TasksTab = TasksTab.INBOX,
    /** Texto del campo de alta rápida. */
    val draft: String = "",
    /** `04` del rótulo de la pestaña INBOX; `null` si está vacío. */
    val inboxCount: String? = null,
    val inbox: List<TaskRowUi> = emptyList(),
    val sections: List<TaskSectionUi> = emptyList(),
    val doneToday: List<TaskRowUi> = emptyList(),
    /** `HOY 2 DE 4` y su barra; `null` si hoy no pide ninguna tarea. */
    val dayCount: String? = null,
    val dayProgress: Float = 0f,
    val sheet: TaskSheetUi? = null,
    val notice: SystemNoticeUi? = null,
    /** Sube con cada tarea completada de verdad: la pantalla vibra una vez por valor nuevo. */
    val doneTick: Int = 0,
)

/** Borrador de la hoja mientras está abierta. */
internal data class SheetDraft(
    val id: String,
    val title: String,
    val date: LocalDate?,
    val time: LocalTime?,
    val alarm: Boolean,
    /** Día y hora de la tarea al abrir la hoja: al guardar se comparan con la fila (`TaskSchedule`). */
    val seen: TaskSchedule,
    /** Título y alarma al abrir la hoja: si no se tocan, se guarda lo que tenga la fila al guardar. */
    val seenTitle: String = title,
    val seenAlarm: Boolean = alarm,
    val errors: Set<TaskError> = emptySet(),
    val confirmDelete: Boolean = false,
)

/** Estado efímero de la pantalla (lo que no vive en la base). */
internal data class TasksTransient(
    val tab: TasksTab = TasksTab.INBOX,
    val draft: String = "",
    val sheet: SheetDraft? = null,
    val notice: SystemNoticeUi? = null,
    val doneTick: Int = 0,
)

/** Años hacia delante que deja elegir el calendario de una tarea. */
private const val PICKER_YEARS = 5

/** Datos del dominio → estado de la pantalla. Pura: sin reloj ni base. */
internal fun tasksUiState(today: LocalDate, tasks: List<Task>, t: TasksTransient): TasksUiState {
    val inbox = inboxTasks(tasks)
    val count = taskDayCount(tasks, today)
    return TasksUiState(
        loading = false,
        tab = t.tab,
        draft = t.draft,
        inboxCount = inbox.size.takeIf { it > 0 }?.let(::twoDigits),
        inbox = inbox.map { row(it, today) },
        sections = sections(tasks, today),
        doneToday = tasksDoneOn(tasks, today).map { row(it, today) },
        dayCount = if (count.isEmpty) null else "HOY ${count.done} DE ${count.total}",
        dayProgress = if (count.isEmpty) 0f else count.done.toFloat() / count.total,
        sheet = t.sheet?.let { sheet(it, today) },
        notice = t.notice,
        doneTick = t.doneTick,
    )
}

private fun sections(tasks: List<Task>, today: LocalDate): List<TaskSectionUi> {
    val tomorrow = today.plus(1, DateTimeUnit.DAY)
    val overdue = overdueTasks(tasks, today)
    val dueToday = tasksDueOn(tasks, today)
    return buildList {
        if (overdue.isNotEmpty()) add(TaskSectionUi("// ATRASADAS", overdue.map { row(it, today) }))
        if (dueToday.isNotEmpty()) add(TaskSectionUi("// HOY · ${formatDayTag(today)}", dueToday.map { row(it, today) }))
        upcomingTaskDays(tasks, today).forEach { day ->
            val title = if (day.date == tomorrow) "MAÑANA · ${formatDayTag(day.date)}" else dayTitle(day.date, today)
            add(TaskSectionUi("// $title", day.tasks.map { row(it, today) }))
        }
    }
}

/** `SÁB 12` dentro de la semana que viene; más lejos, la fecha entera (`12 ENE 2027`). */
private fun dayTitle(date: LocalDate, today: LocalDate): String =
    if (date < today.plus(7, DateTimeUnit.DAY)) formatDayTag(date) else formatLongDate(date).uppercase()

private fun row(task: Task, today: LocalDate): TaskRowUi {
    val overdue = taskStatus(task, today) == TaskStatus.OVERDUE
    val time = task.dueTime?.let(::formatTime)
    val label = when {
        task.isDone -> null
        overdue -> listOfNotNull(task.dueDate?.let(::formatDayTag), time).joinToString(" · ")
        else -> time
    }.let { withAlarmLabel(it, task.alarm && !task.isDone) }
    return TaskRowUi(task.id, task.title, task.isDone, label, overdue)
}

private fun sheet(draft: SheetDraft, today: LocalDate): TaskSheetUi {
    val quick = quickDates(today).map { (kind, date) -> QuickDateUi(quickLabel(kind, date), date, date == draft.date) }
    return TaskSheetUi(
        title = draft.title,
        date = draft.date,
        time = draft.time,
        alarm = draft.alarm && draft.time != null,
        quick = quick,
        otherDate = draft.date?.takeIf { date -> quick.none { it.date == date } }?.let(::formatLongDate),
        pickerMin = today,
        pickerMax = today.plus(PICKER_YEARS, DateTimeUnit.YEAR),
        errors = draft.errors,
        confirmDelete = draft.confirmDelete,
    )
}

private fun quickLabel(kind: QuickDate, date: LocalDate): String = when (kind) {
    QuickDate.TODAY -> "HOY"
    QuickDate.TOMORROW -> "MAÑANA"
    QuickDate.WEEKEND, QuickDate.NEXT_WEEK -> formatDayTag(date)
}

/** Texto de un rechazo al guardar una tarea. Exhaustivo: un error nuevo obliga a escribir el suyo. */
internal fun taskErrorText(error: TaskError): String = when (error) {
    TaskError.EMPTY_TITLE -> "Escribe la tarea."
    TaskError.TITLE_TOO_LONG -> "Título demasiado largo."
    TaskError.PAST_DATE -> "Ese día ya pasó. Elige otro."
    TaskError.TIME_WITHOUT_DATE -> "Elige primero el día."
    TaskError.TOO_MANY -> "Demasiadas tareas abiertas. Cierra alguna."
}
