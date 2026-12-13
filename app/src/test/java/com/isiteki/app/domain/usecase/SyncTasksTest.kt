package com.isiteki.app.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.data.local.SyncStatus
import com.isiteki.app.data.repository.RoomTaskSyncLocal
import com.isiteki.app.domain.model.RemoteTask
import com.isiteki.app.domain.repository.SetupResult
import com.isiteki.app.domain.repository.TaskResult
import com.isiteki.app.domain.rules.SYNC_PAGE_SIZE
import com.isiteki.app.testing.FakeAccount
import com.isiteki.app.testing.FakeCloud
import com.isiteki.app.testing.FakeDatabase
import com.isiteki.app.testing.FakeDateProvider
import com.isiteki.app.testing.ProcessDeath
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.onboardingInput
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalTime
import org.junit.Test

// Sincronización de tareas (D-044): dos móviles de la misma cuenta y una nube falsa con las reglas
// del SQL (dueño, borrado definitivo, el último que escribe gana, revisión por escritura).
class SyncTasksTest {
    private val cloud = FakeCloud()

    private inner class Phone(user: String = "u1", val account: FakeAccount = FakeAccount(user), enabled: Boolean = true) {
        val db = FakeDatabase()
        val dates = FakeDateProvider(dec(10))
        val repos = db.repositories(dates)
        val sync = SyncTasks(account, RoomTaskSyncLocal(db.profileDao, db.taskDao, db.tx, dates), cloud.store, dates) {
            if (enabled &&
                active
            ) {
                epoch
            } else {
                null
            }
        }
        var epoch = 0L
        var active = true

        suspend fun setUp() = apply {
            assertThat(repos.profile.completeOnboarding(onboardingInput())).isInstanceOf(SetupResult.Ok::class.java)
        }

        suspend fun tasks() = repos.task.observeTasks().first()

        /** Lo que haría un proceso nuevo: otro `SyncTasks` sobre la misma base y la misma cuenta guardada. */
        fun restartedSync() = SyncTasks(account, RoomTaskSyncLocal(db.profileDao, db.taskDao, db.tx, dates), cloud.store, dates) { 0L }

        fun tick(ms: Long = 1_000) {
            dates.millis += ms
        }
    }

    @Test
    fun `una tarea creada en un movil llega al otro con su dia, hora y alarma`() = runTest {
        val a = Phone().setUp()
        val b = Phone().setUp()
        val task = (a.repos.task.add("Llamar al banco", dec(11), LocalTime(9, 0)) as TaskResult.Ok).task
        a.tick()
        a.repos.task.update(task.id, "Llamar al banco", dec(11), LocalTime(9, 0), alarm = true)
        assertThat(a.sync.run()).isEqualTo(SyncResult.OK)
        assertThat(a.db.tasks.value.values.single().sync.syncStatus).isEqualTo(SyncStatus.SYNCED)
        assertThat(b.sync.run()).isEqualTo(SyncResult.OK)
        val got = b.tasks().single()
        assertThat(got.title).isEqualTo("Llamar al banco")
        assertThat(got.dueTime).isEqualTo(LocalTime(9, 0))
        assertThat(got.alarm).isTrue()
        // Lo bajado no queda pendiente de subir.
        assertThat(b.db.tasks.value.values.single().sync.syncStatus).isEqualTo(SyncStatus.SYNCED)
    }

    @Test
    fun `gana el ultimo que escribe y un borrado gana siempre`() = runTest {
        val a = Phone().setUp()
        val b = Phone().setUp()
        val task = (a.repos.task.add("Comprar pan", null, null) as TaskResult.Ok).task
        a.sync.run()
        b.sync.run()
        // B la cambia después que A: gana B en los dos.
        a.tick(1_000)
        a.repos.task.update(task.id, "Comprar pan A", null, null)
        b.tick(5_000)
        b.repos.task.update(task.id, "Comprar pan B", null, null)
        a.sync.run()
        b.sync.run()
        a.sync.run()
        assertThat(a.tasks().single().title).isEqualTo("Comprar pan B")
        assertThat(b.tasks().single().title).isEqualTo("Comprar pan B")
        // A la borra; B la cambia más tarde: el borrado gana igual.
        a.tick(10_000)
        a.repos.task.delete(task.id)
        b.tick(20_000)
        b.repos.task.update(task.id, "Comprar pan C", null, null)
        a.sync.run()
        b.sync.run()
        a.sync.run()
        assertThat(a.tasks()).isEmpty()
        assertThat(b.tasks()).isEmpty()
        assertThat(cloud.all("u1").single().isDeleted).isTrue()
    }

    @Test
    fun `lo que escribe un asistente en la nube llega al movil y otra cuenta no lo ve`() = runTest {
        val a = Phone().setUp()
        a.sync.run()
        cloud.write("u1", remote("t-asistente", "Preparar la reunión"))
        cloud.write("u2", remote("t-ajena", "Tarea de otra persona"))
        assertThat(a.sync.run()).isEqualTo(SyncResult.OK)
        assertThat(a.tasks().map { it.title }).containsExactly("Preparar la reunión")
        // La otra cuenta no puede reescribir una tarea ajena aunque conozca su id.
        val other = Phone("u2").setUp()
        other.db.tasks.value += "t-asistente" to a.db.tasks.value.getValue("t-asistente").let {
            it.copy(
                profileId = other.db.profiles.value.keys.single(),
                title = "Robada",
                sync = it.sync.copy(syncStatus = SyncStatus.PENDING, updatedAt = 99_999),
            )
        }
        // RLS la rechaza (403): la fila se queda atascada, sin reintentos rápidos.
        assertThat(other.sync.run()).isEqualTo(SyncResult.STUCK)
        assertThat(cloud.all("u1").single { it.id == "t-asistente" }.title).isEqualTo("Preparar la reunión")
    }

    @Test
    fun `sin conexion no pierde nada y lo sube al volver`() = runTest {
        val a = Phone().setUp()
        a.repos.task.add("Pagar luz", null, null)
        cloud.offline = true
        assertThat(a.sync.run()).isEqualTo(SyncResult.OFFLINE)
        assertThat(a.db.tasks.value.values.single().sync.syncStatus).isEqualTo(SyncStatus.PENDING)
        cloud.offline = false
        assertThat(a.sync.run()).isEqualTo(SyncResult.OK)
        assertThat(cloud.all("u1").map { it.title }).containsExactly("Pagar luz")
    }

    @Test
    fun `un movil ligado a otra cuenta, sin sesion o en modo prueba no sincroniza`() = runTest {
        val a = Phone().setUp()
        assertThat(a.sync.run()).isEqualTo(SyncResult.OK)
        a.account.account.value = com.isiteki.app.domain.model.Account("u9", "otra@isiteki.test")
        assertThat(a.sync.run()).isEqualTo(SyncResult.OTHER_ACCOUNT)
        a.account.account.value = null
        assertThat(a.sync.run()).isEqualTo(SyncResult.NOT_SIGNED_IN)
        val test = Phone(enabled = false).setUp()
        test.repos.task.add("Secreta", null, null)
        assertThat(test.sync.run()).isEqualTo(SyncResult.DISABLED)
        assertThat(cloud.all("u1").map { it.title }).doesNotContain("Secreta")
        val fresh = Phone()
        assertThat(fresh.sync.run()).isEqualTo(SyncResult.NO_PROFILE)
    }

    @Test
    fun `un cambio local durante la subida sigue pendiente`() = runTest {
        val a = Phone().setUp()
        val task = (a.repos.task.add("Leer", null, null) as TaskResult.Ok).task
        val local = RoomTaskSyncLocal(a.db.profileDao, a.db.taskDao, a.db.tx, a.dates)
        val sent = local.pending()
        a.tick()
        a.repos.task.update(task.id, "Leer más", null, null)
        local.markSynced(sent, sent.map { it.copy(revision = 1) })
        assertThat(a.db.tasks.value.getValue(task.id).sync.syncStatus).isEqualTo(SyncStatus.PENDING)
    }

    @Test
    fun `si se cambia de cuenta a mitad de la pasada no se escribe nada de la anterior`() = runTest {
        val a = Phone().setUp()
        assertThat(a.sync.run()).isEqualTo(SyncResult.OK)
        cloud.write("u1", remote("t-u1", "De la cuenta 1"))
        a.repos.task.add("Hecha en el móvil", null, null)
        cloud.beforePull = { a.account.switchTo("u2") }
        assertThat(a.sync.run()).isEqualTo(SyncResult.NOT_SIGNED_IN)
        cloud.beforePull = {}
        // Lo subido fue con la sesión de u1, entera: nada cruzó a u2.
        assertThat(cloud.all("u1").map { it.title }).contains("Hecha en el móvil")
        assertThat(cloud.all("u2")).isEmpty()
        // Lo que bajó para u1 después del cambio no se aplicó y el cursor no avanzó.
        assertThat(a.tasks().map { it.title }).doesNotContain("De la cuenta 1")
        assertThat(a.account.cursor).isEqualTo(0)
    }

    @Test
    fun `pasar al modo prueba a mitad de la pasada corta la escritura`() = runTest {
        val a = Phone().setUp()
        cloud.write("u1", remote("t-u1", "De la nube"))
        // Real → prueba → real mientras bajaba: es otra época, aunque el modo vuelva a ser el mismo.
        cloud.beforePull = { a.epoch++ }
        assertThat(a.sync.run()).isEqualTo(SyncResult.DISABLED)
        cloud.beforePull = {}
        assertThat(a.tasks()).isEmpty()
        assertThat(a.account.cursor).isEqualTo(0)
    }

    @Test
    fun `una rechazada sigue pendiente si se cae la red y se concilia en la siguiente`() = runTest {
        val a = Phone().setUp()
        val b = Phone().setUp()
        val task = (a.repos.task.add("Pagar el gas", null, null) as TaskResult.Ok).task
        a.sync.run()
        b.sync.run()
        b.tick(5_000)
        b.repos.task.update(task.id, "Pagar el gas (B)", null, null)
        b.sync.run()
        // A edita con el reloj por detrás de B: la nube lo rechaza y la red cae antes de bajarla.
        a.tick(1_000)
        a.repos.task.update(task.id, "Pagar el gas (A)", null, null)
        cloud.fetchOffline = true
        assertThat(a.sync.run()).isEqualTo(SyncResult.OFFLINE)
        assertThat(a.db.tasks.value.getValue(task.id).sync.syncStatus).isEqualTo(SyncStatus.PENDING)
        cloud.fetchOffline = false
        assertThat(a.sync.run()).isEqualTo(SyncResult.OK)
        assertThat(a.tasks().single().title).isEqualTo("Pagar el gas (B)")
        assertThat(a.db.tasks.value.getValue(task.id).sync.syncStatus).isEqualTo(SyncStatus.SYNCED)
    }

    @Test
    fun `una fila que la nube no admite no frena a las demas ni la bajada`() = runTest {
        val a = Phone().setUp()
        val bad = (a.repos.task.add("No cabe", null, null) as TaskResult.Ok).task
        a.repos.task.add("Normal", null, null)
        cloud.refused += bad.id
        cloud.write("u1", remote("t-nube", "Desde el asistente"))
        // Atascada, no fallida: no dispara reintentos rápidos ni da la pasada por buena.
        assertThat(a.sync.run()).isEqualTo(SyncResult.STUCK)
        assertThat(a.account.lastSync.value).isNull()
        assertThat(a.account.cursor).isEqualTo(cloud.all("u1").maxOf { it.revision!! })
        assertThat(cloud.all("u1").map { it.title }).containsExactly("Normal", "Desde el asistente")
        assertThat(a.tasks().map { it.title }).contains("Desde el asistente")
        assertThat(a.db.tasks.value.getValue(bad.id).sync.syncStatus).isEqualTo(SyncStatus.PENDING)
        // Sigue atascada en la siguiente pasada, y lo que llega de la nube sigue bajando.
        cloud.write("u1", remote("t-nube-2", "Otra del asistente"))
        assertThat(a.sync.run()).isEqualTo(SyncResult.STUCK)
        assertThat(a.tasks().map { it.title }).contains("Otra del asistente")
        // Un fallo de la nube (5xx) no se reintenta fila a fila ni pierde nada: se corta y sube después.
        cloud.refused.clear()
        cloud.failNextBatches = 1
        assertThat(a.sync.run()).isEqualTo(SyncResult.SERVER_ERROR)
        assertThat(cloud.all("u1").map { it.title }).doesNotContain("No cabe")
        assertThat(a.sync.run()).isEqualTo(SyncResult.OK)
        assertThat(cloud.all("u1").map { it.title }).contains("No cabe")
    }

    @Test
    fun `con el reloj atrasado una tarea que vino adelantada se puede completar`() = runTest {
        val a = Phone().setUp()
        cloud.write("u1", remote("t-futura", "De un móvil adelantado").copy(updatedAtMillis = 9_000_000_000))
        a.sync.run()
        assertThat(a.repos.task.setDone("t-futura", true)).isInstanceOf(TaskResult.Ok::class.java)
        assertThat(a.sync.run()).isEqualTo(SyncResult.OK)
        assertThat(cloud.all("u1").single().completedOn).isEqualTo(dec(10))
    }

    @Test
    fun `un 401 renueva el token una vez y reintenta`() = runTest {
        val a = Phone().setUp()
        a.repos.task.add("Pagar luz", null, null)
        cloud.unauthorizedOnce = true
        assertThat(a.sync.run()).isEqualTo(SyncResult.OK)
        assertThat(a.account.rejectedTokens).isEqualTo(1)
        assertThat(cloud.all("u1").map { it.title }).containsExactly("Pagar luz")
    }

    @Test
    fun `una rechazada que la nube no devuelve sigue pendiente y no se da por sincronizado`() = runTest {
        val a = Phone().setUp()
        val b = Phone().setUp()
        val task = (a.repos.task.add("Pagar el gas", null, null) as TaskResult.Ok).task
        a.sync.run()
        b.sync.run()
        b.tick(5_000)
        b.repos.task.update(task.id, "Pagar el gas (B)", null, null)
        b.sync.run()
        a.tick(1_000)
        a.repos.task.update(task.id, "Pagar el gas (A)", null, null)
        val before = a.account.lastSync.value
        cloud.hiddenFromFetch += task.id
        assertThat(a.sync.run()).isEqualTo(SyncResult.FAILED)
        assertThat(a.account.lastSync.value).isEqualTo(before)
    }

    @Test
    fun `una pasada cortada entre Room y el cursor repite la pagina sin duplicar ni perder filas`() = runTest {
        val a = Phone().setUp()
        // 501 filas: una página entera (SYNC_PAGE_SIZE) y una más.
        repeat(SYNC_PAGE_SIZE + 1) { cloud.write("u1", remote("t-$it", "Tarea $it")) }
        // El proceso muere justo después de aplicar la primera página y antes de guardar su cursor.
        a.account.crashCursorWrites = 1
        assertThat(runCatching { a.sync.run() }.exceptionOrNull()).isInstanceOf(ProcessDeath::class.java)
        assertThat(a.tasks()).hasSize(SYNC_PAGE_SIZE)
        assertThat(a.account.cursor).isEqualTo(0)
        // Proceso nuevo: otro `SyncTasks` sobre la misma base y la misma cuenta guardada.
        assertThat(a.restartedSync().run()).isEqualTo(SyncResult.OK)
        val tasks = a.tasks()
        assertThat(tasks).hasSize(SYNC_PAGE_SIZE + 1)
        assertThat(tasks.map { it.id }.toSet()).hasSize(SYNC_PAGE_SIZE + 1)
        assertThat(a.account.cursor).isEqualTo(cloud.all("u1").maxOf { it.revision!! })
        assertThat(a.db.tasks.value.values.map { it.sync.syncStatus }.toSet()).containsExactly(SyncStatus.SYNCED)
    }

    @Test
    fun `tras reiniciar el proceso la sincronizacion sigue desde el cursor guardado`() = runTest {
        val a = Phone().setUp()
        repeat(SYNC_PAGE_SIZE + 1) { cloud.write("u1", remote("t-$it", "Tarea $it")) }
        // Muere al guardar el cursor de la segunda página: la primera ya quedó guardada.
        a.account.crashCursorWrites = 0
        var pulls = 0
        cloud.beforePull = { if (++pulls == 2) a.account.crashCursorWrites = 1 }
        assertThat(runCatching { a.sync.run() }.exceptionOrNull()).isInstanceOf(ProcessDeath::class.java)
        cloud.beforePull = {}
        val saved = a.account.cursor
        assertThat(saved).isEqualTo(cloud.all("u1").sortedBy { it.revision }[SYNC_PAGE_SIZE - 1].revision)
        // Llega otra tarea mientras tanto (el asistente): el proceso nuevo baja solo lo que falta.
        cloud.write("u1", remote("t-asistente", "Desde el asistente"))
        var since = -1L
        cloud.beforePull = { if (since < 0) since = a.account.cursor }
        assertThat(a.restartedSync().run()).isEqualTo(SyncResult.OK)
        assertThat(since).isEqualTo(saved)
        assertThat(a.tasks()).hasSize(SYNC_PAGE_SIZE + 2)
    }

    @Test
    fun `con el cursor ya avanzado una rechazada se concilia tras reiniciar el proceso`() = runTest {
        val a = Phone().setUp()
        val b = Phone().setUp()
        repeat(80) { cloud.write("u1", remote("t-$it", "Tarea $it")) }
        val task = (a.repos.task.add("Pagar el gas", null, null) as TaskResult.Ok).task
        a.sync.run()
        b.sync.run()
        assertThat(a.account.cursor).isAtLeast(80)
        b.tick(5_000)
        b.repos.task.update(task.id, "Pagar el gas (B)", null, null)
        b.sync.run()
        // A edita con el reloj por detrás: la nube lo rechaza y la red cae antes de bajar la ganadora.
        a.tick(1_000)
        a.repos.task.update(task.id, "Pagar el gas (A)", null, null)
        cloud.fetchOffline = true
        assertThat(a.sync.run()).isEqualTo(SyncResult.OFFLINE)
        cloud.fetchOffline = false
        // Proceso nuevo: la rechazada sigue pendiente en la base y se concilia aunque el cursor ya la pasó.
        assertThat(a.db.tasks.value.getValue(task.id).sync.syncStatus).isEqualTo(SyncStatus.PENDING)
        assertThat(a.restartedSync().run()).isEqualTo(SyncResult.OK)
        assertThat(a.tasks().single { it.id == task.id }.title).isEqualTo("Pagar el gas (B)")
        assertThat(a.db.tasks.value.getValue(task.id).sync.syncStatus).isEqualTo(SyncStatus.SYNCED)
        assertThat(cloud.all("u1").single { it.id == task.id }.title).isEqualTo("Pagar el gas (B)")
    }

    private fun remote(id: String, title: String) = RemoteTask(
        id = id,
        title = title,
        createdOn = dec(10),
        dueDate = dec(10),
        dueTime = null,
        completedOn = null,
        completedAtMillis = null,
        alarm = false,
        isDeleted = false,
        createdAtMillis = 5,
        updatedAtMillis = 5,
    )

    @Test
    fun `O-015-15 - un 429 y un 5xx se distinguen y cualquier pasada deja su resultado`() = runTest {
        val a = Phone().setUp()
        assertThat(a.sync.observeLastResult().value).isNull()
        a.repos.task.add("Pagar luz", null, null)
        cloud.failNextBatches = 1
        cloud.failCode = 429
        assertThat(a.sync.run()).isEqualTo(SyncResult.RATE_LIMITED)
        assertThat(a.sync.observeLastResult().value).isEqualTo(SyncResult.RATE_LIMITED)
        cloud.failNextBatches = 1
        cloud.failCode = 503
        assertThat(a.sync.run()).isEqualTo(SyncResult.SERVER_ERROR)
        assertThat(a.sync.run()).isEqualTo(SyncResult.OK)
        assertThat(a.sync.observeLastResult().value).isEqualTo(SyncResult.OK)
        assertThat(syncFailureOf(502)).isEqualTo(SyncResult.SERVER_ERROR)
        assertThat(syncFailureOf(0)).isEqualTo(SyncResult.FAILED)
    }
}
