package com.isiteki.app.data

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.data.local.SyncStatus
import com.isiteki.app.domain.model.Task
import com.isiteki.app.domain.repository.TaskResult
import com.isiteki.app.domain.repository.TaskSchedule
import com.isiteki.app.domain.rules.TASKS_OPEN_MAX
import com.isiteki.app.domain.rules.TaskError
import com.isiteki.app.testing.FakeDatabase
import com.isiteki.app.testing.FakeDateProvider
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.onboardingInput
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalTime
import org.junit.Test

// Tareas sueltas (D-041) con la base en memoria. Hoy es el jueves 10/12/2026.
class TaskRepositoryTest {

    private val db = FakeDatabase()
    private val dates = FakeDateProvider(dec(10))
    private val repos = db.repositories(dates)

    private suspend fun setUp() {
        repos.profile.completeOnboarding(onboardingInput())
    }

    private suspend fun tasks(): List<Task> = repos.task.observeTasks().first()

    /** Lo que anunciaba el aviso de las 09:00 de hoy. */
    private val nine = TaskSchedule(dec(10), LocalTime(9, 0))

    private suspend fun added(title: String = "Llamar al banco"): Task = (repos.task.add(title) as TaskResult.Ok).task

    @Test
    fun `sin perfil no se captura nada`() = runTest {
        assertThat(repos.task.add("Llamar")).isEqualTo(TaskResult.NoProfile)
        assertThat(db.tasks.value).isEmpty()
    }

    @Test
    fun `capturar deja la tarea en el inbox, normalizada y pendiente de subir`() = runTest {
        setUp()
        val task = added("  Llamar   al banco ")
        assertThat(task.title).isEqualTo("Llamar al banco")
        assertThat(task.dueDate).isNull()
        assertThat(task.createdOn).isEqualTo(dec(10))
        assertThat(tasks()).containsExactly(task)
        val row = db.tasks.value.values.single()
        assertThat(row.sync.syncStatus).isEqualTo(SyncStatus.PENDING)
        assertThat(row.sync.isDeleted).isFalse()
    }

    @Test
    fun `un rechazo no escribe nada`() = runTest {
        setUp()
        assertThat(repos.task.add("   ")).isEqualTo(TaskResult.Invalid(setOf(TaskError.EMPTY_TITLE)))
        assertThat(repos.task.add("Ayer", dec(9))).isEqualTo(TaskResult.Invalid(setOf(TaskError.PAST_DATE)))
        assertThat(repos.task.add("Hora", null, LocalTime(9, 0))).isEqualTo(TaskResult.Invalid(setOf(TaskError.TIME_WITHOUT_DATE)))
        assertThat(db.tasks.value).isEmpty()
    }

    @Test
    fun `programar, cambiar y devolver al inbox`() = runTest {
        setUp()
        val task = added()
        val scheduled = repos.task.update(task.id, task.title, dec(11), LocalTime(9, 0)) as TaskResult.Ok
        assertThat(scheduled.task.dueDate).isEqualTo(dec(11))
        assertThat(scheduled.task.dueTime).isEqualTo(LocalTime(9, 0))
        // Repetir lo mismo no escribe.
        dates.millis = 5_000L
        assertThat(repos.task.update(task.id, task.title, dec(11), LocalTime(9, 0))).isInstanceOf(TaskResult.Unchanged::class.java)
        assertThat(db.tasks.value.values.single().sync.updatedAt).isNotEqualTo(5_000L)
        val back = repos.task.update(task.id, "Llamar", null, null) as TaskResult.Ok
        assertThat(back.task.dueDate).isNull()
        assertThat(back.task.title).isEqualTo("Llamar")
    }

    @Test
    fun `una atrasada cambia de titulo sin fecha nueva, pero no se mueve a otro dia pasado`() = runTest {
        setUp()
        val task = (repos.task.add("Entregar", dec(10)) as TaskResult.Ok).task
        dates.set(dec(12))
        assertThat(repos.task.update(task.id, "Entregar informe", dec(10), null)).isInstanceOf(TaskResult.Ok::class.java)
        assertThat(repos.task.update(task.id, "Entregar informe", dec(11), null))
            .isEqualTo(TaskResult.Invalid(setOf(TaskError.PAST_DATE)))
        assertThat(tasks().single().dueDate).isEqualTo(dec(10))
    }

    @Test
    fun `completar una atrasada guarda hoy y conserva su fecha`() = runTest {
        setUp()
        val task = (repos.task.add("Entregar", dec(10)) as TaskResult.Ok).task
        dates.set(dec(12))
        val done = (repos.task.setDone(task.id, true) as TaskResult.Ok).task
        assertThat(done.completedOn).isEqualTo(dec(12))
        assertThat(done.dueDate).isEqualTo(dec(10))
        assertThat(db.tasks.value.values.single().completedAt).isNotNull()
    }

    @Test
    fun `un segundo HECHO no escribe y solo se desmarca el mismo dia`() = runTest {
        setUp()
        val task = added()
        assertThat(repos.task.setDone(task.id, true)).isInstanceOf(TaskResult.Ok::class.java)
        val before = db.tasks.value
        assertThat(repos.task.setDone(task.id, true)).isInstanceOf(TaskResult.Unchanged::class.java)
        assertThat(db.tasks.value).isEqualTo(before)

        assertThat(repos.task.setDone(task.id, false)).isInstanceOf(TaskResult.Ok::class.java)
        assertThat(db.tasks.value.values.single().completedAt).isNull()
        repos.task.setDone(task.id, true)
        dates.set(dec(11))
        assertThat(repos.task.setDone(task.id, false)).isEqualTo(TaskResult.Locked)
        assertThat(tasks().single().completedOn).isEqualTo(dec(10))
    }

    @Test
    fun `una tarea hecha no se edita ni se aplaza`() = runTest {
        setUp()
        val task = (repos.task.add("Llamar", dec(10), LocalTime(9, 0)) as TaskResult.Ok).task
        repos.task.setDone(task.id, true)
        assertThat(repos.task.update(task.id, "Otro", dec(11), null)).isEqualTo(TaskResult.Locked)
        assertThat(repos.task.snooze(task.id, nine) { LocalTime(9, 0) }).isEqualTo(TaskResult.Stale)
    }

    @Test
    fun `mas 10 min mueve solo la hora de hoy y un aviso antiguo no toca nada`() = runTest {
        setUp()
        val task = (repos.task.add("Llamar", dec(10), LocalTime(9, 0)) as TaskResult.Ok).task
        val snoozed = (repos.task.snooze(task.id, nine) { LocalTime(9, 2) } as TaskResult.Ok).task
        assertThat(snoozed.dueTime).isEqualTo(LocalTime(9, 10))
        assertThat(snoozed.dueDate).isEqualTo(dec(10))
        // Segundo toque del mismo botón: la hora ya es otra, caduca y no suma otros 10.
        val before = db.tasks.value
        assertThat(repos.task.snooze(task.id, nine) { LocalTime(9, 3) }).isEqualTo(TaskResult.Stale)
        assertThat(db.tasks.value).isEqualTo(before)
        // Demasiado tarde: se conserva la hora.
        assertThat(repos.task.snooze(task.id, TaskSchedule(dec(10), LocalTime(9, 10))) { LocalTime(23, 55) }).isEqualTo(TaskResult.Locked)
        // La tarea se movió a mañana: el botón del aviso de hoy ya no la aplaza.
        repos.task.update(task.id, "Llamar", dec(11), LocalTime(9, 0))
        assertThat(repos.task.snooze(task.id, nine) { LocalTime(9, 0) }).isEqualTo(TaskResult.Stale)
        assertThat(tasks().single().dueTime).isEqualTo(LocalTime(9, 0))
    }

    @Test
    fun `HECHO de un aviso antiguo no completa una tarea movida o devuelta al inbox`() = runTest {
        setUp()
        val task = (repos.task.add("Llamar", dec(10), LocalTime(9, 0)) as TaskResult.Ok).task
        repos.task.update(task.id, "Llamar", dec(11), LocalTime(9, 0))
        val before = db.tasks.value
        assertThat(repos.task.completeFromReminder(task.id, nine)).isEqualTo(TaskResult.Stale)
        repos.task.update(task.id, "Llamar", null, null)
        assertThat(repos.task.completeFromReminder(task.id, nine)).isEqualTo(TaskResult.Stale)
        assertThat(tasks().single().isDone).isFalse()
        assertThat(db.tasks.value.values.single().completedOn).isEqualTo(before.values.single().completedOn)
        // Con la programación que anunciaba, sí; y un segundo toque solo confirma.
        repos.task.update(task.id, "Llamar", dec(10), LocalTime(9, 0))
        assertThat(repos.task.completeFromReminder(task.id, nine)).isInstanceOf(TaskResult.Ok::class.java)
        assertThat(repos.task.completeFromReminder(task.id, nine)).isInstanceOf(TaskResult.Unchanged::class.java)
    }

    @Test
    fun `guardar la hoja no deshace un aplazamiento y un cambio doble es un conflicto`() = runTest {
        setUp()
        val task = (repos.task.add("Llamar", dec(10), LocalTime(9, 0)) as TaskResult.Ok).task
        // La hoja se abrió con las 09:00; mientras, el aviso la aplazó a las 09:10.
        repos.task.snooze(task.id, nine) { LocalTime(9, 0) }
        val titleOnly = repos.task.update(task.id, "Llamar al banco", dec(10), LocalTime(9, 0), seen = nine) as TaskResult.Ok
        assertThat(titleOnly.task.title).isEqualTo("Llamar al banco")
        assertThat(titleOnly.task.dueTime).isEqualTo(LocalTime(9, 10))
        // Si la hoja también cambió la hora, no se pisa: conflicto sin escribir.
        val before = db.tasks.value
        assertThat(repos.task.update(task.id, "Llamar al banco", dec(10), LocalTime(18, 0), seen = nine)).isEqualTo(TaskResult.Stale)
        assertThat(db.tasks.value).isEqualTo(before)
    }

    @Test
    fun `borrar deja un tombstone y la tarea ya no existe para nadie`() = runTest {
        setUp()
        val task = added()
        assertThat(repos.task.delete(task.id)).isInstanceOf(TaskResult.Ok::class.java)
        assertThat(tasks()).isEmpty()
        val row = db.tasks.value.values.single()
        assertThat(row.sync.isDeleted).isTrue()
        assertThat(row.sync.syncStatus).isEqualTo(SyncStatus.PENDING)
        assertThat(repos.task.setDone(task.id, true)).isEqualTo(TaskResult.NotFound)
        assertThat(repos.task.update(task.id, "x", null, null)).isEqualTo(TaskResult.NotFound)
        assertThat(repos.task.delete(task.id)).isEqualTo(TaskResult.NotFound)
    }

    @Test
    fun `el tope de abiertas frena crear y reabrir, no completar`() = runTest {
        setUp()
        val first = added("Tarea 0")
        repeat(TASKS_OPEN_MAX - 1) { added("Tarea ${it + 1}") }
        assertThat(repos.task.add("Una más")).isEqualTo(TaskResult.Invalid(setOf(TaskError.TOO_MANY)))
        repos.task.setDone(first.id, true)
        added("Ocupa el hueco")
        assertThat(repos.task.setDone(first.id, false)).isEqualTo(TaskResult.Invalid(setOf(TaskError.TOO_MANY)))
    }

    @Test
    fun `la alarma de una tarea se guarda con hora y se pierde al quitarla`() = runTest {
        setUp()
        val task = (repos.task.add("Llamar", dec(10), LocalTime(9, 0)) as TaskResult.Ok).task
        assertThat(task.alarm).isFalse()
        val loud = (repos.task.update(task.id, "Llamar", dec(10), LocalTime(9, 0), alarm = true) as TaskResult.Ok).task
        assertThat(loud.alarm).isTrue()
        // Sin decir nada de la alarma, se conserva; al aplazar también.
        assertThat((repos.task.update(task.id, "Llamar al banco", dec(10), LocalTime(9, 0)) as TaskResult.Ok).task.alarm).isTrue()
        assertThat((repos.task.snooze(task.id, nine) { LocalTime(9, 0) } as TaskResult.Ok).task.alarm).isTrue()
        // Sin hora no hay aviso: la alarma se guarda apagada.
        assertThat((repos.task.update(task.id, "Llamar al banco", dec(10), null, alarm = true) as TaskResult.Ok).task.alarm).isFalse()
        // Mismos valores: sin cambios.
        assertThat(
            repos.task.update(task.id, "Llamar al banco", dec(10), null, alarm = false),
        ).isInstanceOf(TaskResult.Unchanged::class.java)
    }

    @Test
    fun `una tarea guardada con reglas anteriores se desmarca el mismo dia aunque su titulo ya no cabria`() = runTest {
        setUp()
        val task = added()
        // Un título que hoy no se aceptaría (más de 640 puntos de código), como si viniera de antes.
        val family = "\uD83D\uDC68\uD83C\uDFFB\u200D\uD83D\uDC69\uD83C\uDFFD\u200D" +
            "\uD83D\uDC67\uD83C\uDFFF\u200D\uD83D\uDC66\uD83C\uDFFE"
        val legacy = family.repeat(80)
        db.tasks.value += task.id to db.tasks.value.getValue(task.id).copy(title = legacy)
        assertThat(repos.task.setDone(task.id, true)).isInstanceOf(TaskResult.Ok::class.java)
        assertThat(repos.task.setDone(task.id, false)).isInstanceOf(TaskResult.Ok::class.java)
        // Y se puede reprogramar sin tocar el título.
        assertThat(repos.task.update(task.id, null, dec(11), null)).isInstanceOf(TaskResult.Ok::class.java)
    }

    @Test
    fun `guardar sin titulo nuevo conserva el que cambio otro entretanto`() = runTest {
        setUp()
        val task = added("Comprar pan")
        // Otro escritor (el asistente, vía sincronización) cambia el título mientras la hoja está abierta.
        repos.task.update(task.id, "Comprar pan integral", null, null)
        repos.task.update(task.id, null, dec(11), null)
        val saved = tasks().single()
        assertThat(saved.title).isEqualTo("Comprar pan integral")
        assertThat(saved.dueDate).isEqualTo(dec(11))
    }
}
