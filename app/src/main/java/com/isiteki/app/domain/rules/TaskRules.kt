package com.isiteki.app.domain.rules

import com.isiteki.app.domain.model.Task
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus

// Tareas sueltas e inbox (D-041). Funciones puras: `today` siempre es parámetro. Una tarea no da
// horas ni toca racha, semana ni hitos. Nada se mueve solo: lo que no se hizo se queda en ATRASADAS
// hasta que el usuario lo completa o lo reprograma.

/** Máximo de grafemas del título de una tarea. */
const val TASK_TITLE_MAX = 80

/**
 * Tope de la nube (`char_length` de la tabla `tasks`, en puntos de código, D-044): un título de 80
 * grafemas muy compuestos (familias de emojis con tono de piel) puede pasarlo. Se comprueba aquí para
 * que el móvil nunca guarde una tarea que la nube no admite.
 */
const val TASK_TITLE_STORED_MAX = 640

/** Máximo de tareas abiertas por perfil: un tope de cordura (también para lo que cree un asistente). */
const val TASKS_OPEN_MAX = 200

/** Dónde está una tarea vista desde hoy. */
enum class TaskStatus {
    /** Abierta y sin fecha: capturada, aún sin clarificar. */
    INBOX,

    /** Abierta con fecha de hoy o posterior. */
    SCHEDULED,

    /** Abierta con fecha anterior a hoy. */
    OVERDUE,
    DONE,
}

enum class TaskError {
    /** Título vacío (o solo espacios). */
    EMPTY_TITLE,

    /** Título de más de [TASK_TITLE_MAX] grafemas. */
    TITLE_TOO_LONG,

    /** Se intenta programar en un día anterior a hoy. */
    PAST_DATE,

    /** Hora sin fecha: una tarea del inbox no avisa. */
    TIME_WITHOUT_DATE,

    /** Ya hay [TASKS_OPEN_MAX] tareas abiertas. */
    TOO_MANY,
}

/** Estado de [task] en [today]. */
fun taskStatus(task: Task, today: LocalDate): TaskStatus {
    val due = task.dueDate
    return when {
        task.isDone -> TaskStatus.DONE
        due == null -> TaskStatus.INBOX
        due < today -> TaskStatus.OVERDUE
        else -> TaskStatus.SCHEDULED
    }
}

/** Lo que admite el campo del título mientras se escribe: 1 línea y como mucho [TASK_TITLE_MAX]. */
fun taskTitleInput(raw: String): String = takeGraphemes(raw.replace(Regex("[\\r\\n]"), " "), TASK_TITLE_MAX)

/**
 * Errores de una tarea con [title], [dueDate] y [dueTime]; vacío si se puede guardar.
 *
 * @param previousDate la fecha que ya tenía (al editar): una atrasada puede cambiar de título sin
 * que se le exija fecha nueva; lo que no vale es **mover** una tarea a un día anterior a hoy.
 * @param otherOpen tareas abiertas del perfil sin contar esta; `null` si no se crea ni se reabre nada.
 */
fun validateTask(
    title: String,
    dueDate: LocalDate?,
    dueTime: LocalTime?,
    today: LocalDate,
    previousDate: LocalDate? = null,
    otherOpen: Int? = null,
): Set<TaskError> = buildSet {
    val line = normalizeLine(title)
    if (line == null) add(TaskError.EMPTY_TITLE)
    if (line != null &&
        (takeGraphemes(line, TASK_TITLE_MAX).length < line.length || line.codePointCount(0, line.length) > TASK_TITLE_STORED_MAX)
    ) {
        add(TaskError.TITLE_TOO_LONG)
    }
    if (dueDate != null && dueDate < today && dueDate != previousDate) add(TaskError.PAST_DATE)
    if (dueDate == null && dueTime != null) add(TaskError.TIME_WITHOUT_DATE)
    if (otherOpen != null && otherOpen >= TASKS_OPEN_MAX) add(TaskError.TOO_MANY)
}

/**
 * Si [task], completada, aún se puede desmarcar en [today]: solo el mismo día en que se completó. Si
 * el reloj retrocede (zona horaria), una tarea hecha «mañana» sigue hecha y no se reabre.
 */
fun canReopen(task: Task, today: LocalDate): Boolean = task.completedOn == today

// ---- Programar: atajos de fecha ----

/** Atajo de fecha al programar una tarea (el «snooze»: un toque en vez de un calendario). */
enum class QuickDate { TODAY, TOMORROW, WEEKEND, NEXT_WEEK }

/**
 * Atajos de fecha de [today], en orden: hoy, mañana, el próximo sábado y el próximo lunes. Un atajo
 * que repite una fecha anterior no sale (un viernes, «fin de semana» es mañana; un domingo, «próxima
 * semana» es mañana), y en sábado o domingo no hay «fin de semana».
 */
fun quickDates(today: LocalDate): List<Pair<QuickDate, LocalDate>> {
    val tomorrow = today.plus(1, DateTimeUnit.DAY)
    val weekend = nextOn(today, DayOfWeek.SATURDAY).takeIf { today.dayOfWeek != DayOfWeek.SUNDAY }
    val options = listOfNotNull(
        QuickDate.TODAY to today,
        QuickDate.TOMORROW to tomorrow,
        weekend?.let { QuickDate.WEEKEND to it },
        QuickDate.NEXT_WEEK to nextOn(today, DayOfWeek.MONDAY),
    )
    return options.distinctBy { it.second }
}

/** Primer [day] estrictamente posterior a [from]. */
private fun nextOn(from: LocalDate, day: DayOfWeek): LocalDate =
    generateSequence(from.plus(1, DateTimeUnit.DAY)) { it.plus(1, DateTimeUnit.DAY) }.first { it.dayOfWeek == day }

// ---- Listas ----

/** Con hora, por hora; después las que no tienen; a igualdad, la más antigua primero. */
private val AgendaOrder = compareBy<Task>({ it.dueTime == null }, { it.dueTime }, { it.createdAtMillis }, { it.id })

/** Inbox: abiertas sin fecha, la última capturada arriba. */
fun inboxTasks(tasks: Collection<Task>): List<Task> =
    tasks.filter { !it.isDone && it.dueDate == null }.sortedWith(compareByDescending<Task> { it.createdAtMillis }.thenBy { it.id })

/** Atrasadas en [today]: abiertas con fecha anterior, la más antigua primero. */
fun overdueTasks(tasks: Collection<Task>, today: LocalDate): List<Task> =
    tasks.filter { taskStatus(it, today) == TaskStatus.OVERDUE }.sortedWith(compareBy<Task> { it.dueDate }.then(AgendaOrder))

/** Abiertas que tocan exactamente en [date], en orden de agenda. */
fun tasksDueOn(tasks: Collection<Task>, date: LocalDate): List<Task> =
    tasks.filter { !it.isDone && it.dueDate == date }.sortedWith(AgendaOrder)

/** Completadas en [today] (las únicas hechas que se siguen viendo), en orden de agenda. */
fun tasksDoneOn(tasks: Collection<Task>, today: LocalDate): List<Task> =
    tasks.filter { it.completedOn == today }.sortedWith(AgendaOrder)

/** Tareas de un día futuro. */
data class TaskDay(val date: LocalDate, val tasks: List<Task>)

/** Lo programado después de [today], un grupo por día con tareas, en orden de fecha. */
fun upcomingTaskDays(tasks: Collection<Task>, today: LocalDate): List<TaskDay> =
    tasks.filter { !it.isDone && it.dueDate?.let { due -> due > today } == true }
        .groupBy { checkNotNull(it.dueDate) }
        .toSortedMap()
        .map { (date, list) -> TaskDay(date, list.sortedWith(AgendaOrder)) }

/**
 * Cuenta de hoy: hechas hoy frente a lo que hoy pide (hechas hoy + abiertas de hoy + atrasadas). El
 * inbox no cuenta: aún no es un compromiso.
 */
data class TaskDayCount(val done: Int, val total: Int) {
    val isEmpty: Boolean get() = total == 0
}

fun taskDayCount(tasks: Collection<Task>, today: LocalDate): TaskDayCount {
    val done = tasks.count { it.completedOn == today }
    val open = tasks.count { !it.isDone && it.dueDate?.let { due -> due <= today } == true }
    return TaskDayCount(done, done + open)
}

/** Línea de evidencia al completar una tarea: `3 de 5 hoy.` */
fun taskDoneLine(count: TaskDayCount): String = "${count.done} de ${count.total} hoy."

// ---- Avisos ----

fun taskReminderId(taskId: String, date: LocalDate): String = "task|$taskId|$date"

/** Texto del aviso de una tarea. */
const val TASK_REMINDER_TEXT = "Tarea de hoy."

/** Texto tras `HECHO` en el aviso de una tarea, y si ya estaba hecha (segundo toque). */
const val TASK_DONE_TEXT = "Hecha."
const val TASK_ALREADY_DONE_TEXT = "Ya estaba hecha."

/**
 * Avisos de tarea de [date] (D-041): uno a la hora de cada tarea abierta que toca ese día y tiene
 * hora. Una tarea sin hora, del inbox, atrasada o hecha no avisa. Como los demás avisos, solo se
 * programan los que aún no han pasado: poner una hora ya pasada de hoy no dispara nada.
 */
fun taskRemindersOn(date: LocalDate, zone: TimeZone, tasks: Collection<Task>): List<Reminder> =
    tasksDueOn(tasks, date).mapNotNull { task ->
        val time = task.dueTime ?: return@mapNotNull null
        Reminder(
            id = taskReminderId(task.id, date),
            at = instantOf(date, time, zone),
            kind = ReminderKind.TASK,
            date = date,
            time = time,
            title = "${task.title} · ${clockText(time)}",
            text = TASK_REMINDER_TEXT,
            target = ReminderTarget.TASKS,
            taskId = task.id,
            alarm = task.alarm,
        )
    }

/**
 * Si el aviso de tarea [reminder] aún se puede mostrar en [today]: solo en su propio día. Una alarma
 * de las 23:58 que llega pasada la medianoche ya no suena: la tarea está en ATRASADAS.
 */
fun isTaskReminderDay(reminder: Reminder, today: LocalDate): Boolean = reminder.kind != ReminderKind.TASK || reminder.date == today

/**
 * Avisos de tarea que siguen vigentes, por id, con su hora: los de las tareas abiertas con día y hora.
 * Una notificación de tarea ya publicada que no esté aquí (o con otra hora) se retira de la bandeja.
 */
fun liveTaskReminders(tasks: Collection<Task>): Map<String, LocalTime> = buildMap {
    tasks.forEach { task ->
        val date = task.dueDate
        val time = task.dueTime
        if (!task.isDone && date != null && time != null) put(taskReminderId(task.id, date), time)
    }
}

/**
 * `+10 MIN` del aviso de una tarea: la hora nueva de [task] vista a las [now], o `null` si no se puede
 * aplazar (ya hecha, sin hora o demasiado tarde: [snoozedTime]). Nunca cambia de día.
 */
fun taskSnoozedTime(task: Task, now: LocalTime): LocalTime? {
    val time = task.dueTime ?: return null
    if (task.isDone || task.dueDate == null) return null
    return snoozedTime(time, now)
}
