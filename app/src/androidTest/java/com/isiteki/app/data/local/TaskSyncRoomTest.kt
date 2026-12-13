package com.isiteki.app.data.local

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.isiteki.app.data.repository.RoomProfileRepository
import com.isiteki.app.data.repository.RoomTaskRepository
import com.isiteki.app.data.repository.RoomTaskSyncLocal
import com.isiteki.app.domain.model.Account
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.model.RemoteTask
import com.isiteki.app.domain.repository.AccountRepository
import com.isiteki.app.domain.repository.AccountResult
import com.isiteki.app.domain.repository.Remote
import com.isiteki.app.domain.repository.RemoteTaskStore
import com.isiteki.app.domain.repository.Session
import com.isiteki.app.domain.repository.SessionResult
import com.isiteki.app.domain.repository.SetupResult
import com.isiteki.app.domain.repository.TaskResult
import com.isiteki.app.domain.rules.EVERY_DAY
import com.isiteki.app.domain.rules.HabitDraft
import com.isiteki.app.domain.rules.OnboardingHabit
import com.isiteki.app.domain.rules.OnboardingInput
import com.isiteki.app.domain.rules.SYNC_PAGE_SIZE
import com.isiteki.app.domain.time.DateProvider
import com.isiteki.app.domain.usecase.SyncResult
import com.isiteki.app.domain.usecase.SyncTasks
import java.util.Collections
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

/**
 * La sincronización de tareas (D-044) con Room real (O-015.5 y auditoría de la pila, puntos 3 y 5):
 * 501 filas en dos páginas con el observador de la app activo, que dispara pasadas con cada escritura
 * como `startSync`; y un proceso que muere entre la escritura en Room y la del cursor.
 */
// Nombres con guiones bajos: DEX no admite espacios en nombres de métodos por debajo de API 30.
@RunWith(AndroidJUnit4::class)
class TaskSyncRoomTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dates = Dates()
    private val account = MemoryAccount()
    private val cloud = MemoryCloud()
    private var db = open(fresh = true)

    private fun open(fresh: Boolean = false): IsitekiDatabase {
        if (fresh) context.deleteDatabase(TEST_DB)
        return Room.databaseBuilder(context, IsitekiDatabase::class.java, TEST_DB).build()
    }

    private fun sync() = SyncTasks(
        account,
        RoomTaskSyncLocal(db.profileDao(), db.taskDao(), RoomTransactionRunner(db), dates),
        cloud,
        dates,
    )

    private fun tasks() = RoomTaskRepository(db.profileDao(), db.taskDao(), RoomTransactionRunner(db), dates)

    private suspend fun onboard() {
        val profiles =
            RoomProfileRepository(
                db.profileDao(),
                db.habitDao(),
                db.habitScheduleDao(),
                db.futureSelfDao(),
                RoomTransactionRunner(db),
                dates,
            )
        val input = OnboardingInput(
            name = "Neo",
            birthDate = null,
            habits = listOf(OnboardingHabit(HabitDraft("Entrenar", Area.BODY, HabitType.NON_NEGOTIABLE, 30, EVERY_DAY))),
            reviewTime = LocalTime(7, 30),
        )
        assertThat(profiles.completeOnboarding(input)).isInstanceOf(SetupResult.Ok::class.java)
    }

    @After
    fun tearDown() {
        db.close()
        context.deleteDatabase(TEST_DB)
    }

    @Test
    fun bajan_501_filas_con_el_observador_activo_sin_cancelarse_ni_repetir() = runBlocking<Unit> {
        onboard()
        val local = (tasks().add("Del móvil", null, null) as TaskResult.Ok).task
        repeat(SYNC_PAGE_SIZE + 1) { cloud.write(remote("t-$it", "Tarea $it")) }
        val sync = sync()
        val results = Collections.synchronizedList(mutableListOf<SyncResult>())
        // Como `startSync`: cada cambio de la tabla pide una pasada; las que llegan durante una se juntan.
        val observer = launch(Dispatchers.Default) {
            tasks().observeTasks().conflate().collect { results += sync.run() }
        }
        withTimeout(60_000) {
            while (tasks().observeTasks().first().size < SYNC_PAGE_SIZE + 2 || account.lastSync == null || results.isEmpty()) delay(50)
        }
        observer.cancelAndJoin()
        // Ninguna pasada se cortó ni falló por sus propias escrituras, y la primera página se bajó una sola vez.
        assertThat(results).isNotEmpty()
        assertThat(results.toSet()).containsExactly(SyncResult.OK)
        assertThat(cloud.pulls.count { it == 0L }).isEqualTo(1)
        val all = tasks().observeTasks().first()
        assertThat(all.map { it.id }.toSet()).hasSize(SYNC_PAGE_SIZE + 2)
        assertThat(cloud.rows.keys).contains(local.id)
        assertThat(account.cursor).isEqualTo(cloud.revision)
        // El cursor se guardó por página (500 y después el final), no solo al terminar.
        assertThat(account.cursorWrites).contains(cloud.rows.values.sortedBy { it.revision }[SYNC_PAGE_SIZE - 1].revision)
        assertThat(db.taskDao().pending(db.profileDao().get()!!.id)).isEmpty()
    }

    @Test
    fun un_proceso_que_muere_antes_del_cursor_repite_la_pagina_y_sigue_tras_reabrir() = runBlocking<Unit> {
        onboard()
        repeat(SYNC_PAGE_SIZE + 1) { cloud.write(remote("t-$it", "Tarea $it")) }
        account.crashCursorWrites = 1
        assertThat(runCatching { sync().run() }.exceptionOrNull()).isInstanceOf(IllegalStateException::class.java)
        assertThat(tasks().observeTasks().first()).hasSize(SYNC_PAGE_SIZE)
        assertThat(account.cursor).isEqualTo(0)
        // Proceso nuevo: la base se cierra y se reabre del archivo; la cuenta guardada sigue igual.
        db.close()
        db = open()
        assertThat(sync().run()).isEqualTo(SyncResult.OK)
        val all = tasks().observeTasks().first()
        assertThat(all).hasSize(SYNC_PAGE_SIZE + 1)
        assertThat(all.map { it.id }.toSet()).hasSize(SYNC_PAGE_SIZE + 1)
        assertThat(account.cursor).isEqualTo(cloud.revision)
    }

    private fun remote(id: String, title: String) = RemoteTask(
        id = id,
        title = title,
        createdOn = DAY,
        dueDate = null,
        dueTime = null,
        completedOn = null,
        completedAtMillis = null,
        alarm = false,
        isDeleted = false,
        createdAtMillis = 5,
        updatedAtMillis = 5,
    )

    /** La nube en memoria: cada escritura lleva una revisión nueva; el más reciente gana. */
    private class MemoryCloud : RemoteTaskStore {
        val rows = mutableMapOf<String, RemoteTask>()
        var revision = 0L

        /** El cursor de cada bajada pedida. */
        val pulls = mutableListOf<Long>()

        @Synchronized
        fun write(task: RemoteTask): RemoteTask? {
            val old = rows[task.id]
            if (old != null && (old.isDeleted || task.updatedAtMillis < old.updatedAtMillis)) return null
            return task.copy(revision = ++revision).also { rows[task.id] = it }
        }

        override suspend fun push(token: String, rows: List<RemoteTask>): Remote<List<RemoteTask>> = synchronized(this) {
            Remote.Ok(rows.mapNotNull { write(it) })
        }

        override suspend fun pull(token: String, since: Long, limit: Int): Remote<List<RemoteTask>> = synchronized(this) {
            pulls += since
            Remote.Ok(rows.values.filter { (it.revision ?: 0) > since }.sortedBy { it.revision }.take(limit))
        }

        override suspend fun fetch(token: String, ids: List<String>): Remote<List<RemoteTask>> = synchronized(this) {
            Remote.Ok(rows.values.filter { it.id in ids })
        }
    }

    /** Cuenta con sesión fija; el cursor «guardado» sobrevive a la base (como DataStore). */
    private class MemoryAccount : AccountRepository {
        override val isConfigured = true
        private val user = Account("u1", "u1@isiteki.test")

        @Volatile var cursor = 0L

        @Volatile var lastSync: Long? = null
        val cursorWrites = mutableListOf<Long>()
        var crashCursorWrites = 0

        override fun observe(): Flow<Account?> = MutableStateFlow(user)

        override fun current() = user

        override suspend fun sendCode(email: String) = AccountResult.CODE_SENT

        override suspend fun verify(email: String, code: String, stillWanted: () -> Boolean) = AccountResult.OK

        override suspend fun signOut() = Unit

        override suspend fun accessToken() = "u1"

        override suspend fun session(): SessionResult = SessionResult.Ok(Session("u1", "u1", 0))

        override fun isCurrent(generation: Long) = true

        override fun tokenRejected() = Unit

        override suspend fun syncCursor() = cursor

        override suspend fun setSyncCursor(revision: Long, atMillis: Long?) = synchronized(this) {
            if (crashCursorWrites > 0) {
                crashCursorWrites--
                error("Proceso terminado")
            }
            cursor = revision
            cursorWrites += revision
            if (atMillis != null) lastSync = atMillis
        }

        override fun observeLastSync(): Flow<Long?> = MutableStateFlow(lastSync)
    }

    private class Dates : DateProvider {
        override val today: StateFlow<LocalDate> = MutableStateFlow(DAY)
        override val timeOfDay: StateFlow<LocalTime> = MutableStateFlow(LocalTime(12, 0))

        override fun currentDate(): LocalDate = DAY

        private var millis = 1_000L

        @Synchronized
        override fun nowMillis(): Long = ++millis
    }

    private companion object {
        const val TEST_DB = "task-sync-room-test.db"
        val DAY = LocalDate(2026, 12, 6)
    }
}
