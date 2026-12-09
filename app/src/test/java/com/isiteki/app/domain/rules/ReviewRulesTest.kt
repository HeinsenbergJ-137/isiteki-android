package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.testing.WEEKDAYS
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.habit
import com.isiteki.app.testing.logOf
import org.junit.Test

// Calendario: 2026-12-05 es sábado, 2026-12-06 domingo y 2026-12-07 lunes.
class ReviewRulesTest {

    // ---- checkLog: ventana de registro (D-016) ----

    @Test
    fun `se acepta hoy y ayer abierto, no antes ni el futuro`() {
        val h = habit()
        assertThat(checkLog(h, dec(7), today = dec(7), reviewedDates = emptySet())).isEqualTo(LogCheck.OK)
        assertThat(checkLog(h, dec(6), today = dec(7), reviewedDates = emptySet())).isEqualTo(LogCheck.OK)
        assertThat(checkLog(h, dec(5), today = dec(7), reviewedDates = emptySet())).isEqualTo(LogCheck.OUT_OF_WINDOW)
        assertThat(checkLog(h, dec(8), today = dec(7), reviewedDates = emptySet())).isEqualTo(LogCheck.FUTURE)
    }

    @Test
    fun `toque de las 23 59 59 escrito pasada la medianoche se acepta en su dia`() {
        // Fijado el domingo 6, escrito el lunes 7 a las 00:00:01: el 6 sigue abierto (D-016).
        assertThat(checkLog(habit(), dec(6), today = dec(7), reviewedDates = emptySet())).isEqualTo(LogCheck.OK)
    }

    @Test
    fun `ayer cerrado por la revision ya no se edita`() {
        assertThat(checkLog(habit(), dec(6), today = dec(7), reviewedDates = setOf(dec(6))))
            .isEqualTo(LogCheck.DAY_CLOSED_BY_REVIEW)
        // Cambio de zona que devuelve el reloj a un día ya revisado: el cierre manda (D-010).
        assertThat(checkLog(habit(), dec(6), today = dec(6), reviewedDates = setOf(dec(6))))
            .isEqualTo(LogCheck.DAY_CLOSED_BY_REVIEW)
    }

    @Test
    fun `se aplica la programacion de dias fijos y la semanal`() {
        val weekdays = habit(days = WEEKDAYS)
        assertThat(checkLog(weekdays, dec(6), today = dec(6), reviewedDates = emptySet())).isEqualTo(LogCheck.NOT_SCHEDULED)
        // Un hábito semanal se puede marcar cualquier día de la semana.
        val weekly = habit(timesPerWeek = 2)
        assertThat(checkLog(weekly, dec(6), today = dec(6), reviewedDates = emptySet())).isEqualTo(LogCheck.OK)
        assertThat(checkLog(weekly, dec(5), today = dec(6), reviewedDates = emptySet())).isEqualTo(LogCheck.OK)
    }

    @Test
    fun `la revision da de alta ayer`() {
        val h = habit()
        val writes = planReviewWrites(ReviewChanges(setOf("h1"), emptySet()), listOf(h), emptySet(), target = dec(6), today = dec(7))
        assertThat(writes.toAdd).containsExactly(h)
    }

    // ---- reviewItems ----

    @Test
    fun `la revision muestra los programados ese dia en el orden de Hoy y marca los registrados`() {
        val a = habit(id = "a").let { it.copy(habit = it.habit.copy(sortOrder = 2)) }
        val b = habit(id = "b").let { it.copy(habit = it.habit.copy(sortOrder = 1)) }
        val items = reviewItems(listOf(a, b), listOf(logOf(a, dec(6)), logOf(b, dec(5))), target = dec(6))
        assertThat(items.habits.map { it.habit.id }).containsExactly("b", "a").inOrder()
        assertThat(items.done).containsExactly("a")
    }

    @Test
    fun `la revision omite los no programados sin registro y conserva los archivados con registro`() {
        val weekdays = habit(id = "w", days = WEEKDAYS)
        val archivedLogged = habit(id = "x", archivedOn = dec(6))
        val archivedEmpty = habit(id = "y", archivedOn = dec(6))
        val items = reviewItems(
            habits = listOf(weekdays, archivedLogged, archivedEmpty),
            logs = listOf(logOf(archivedLogged, dec(6))),
            target = dec(6), // domingo
        )
        assertThat(items.habits.map { it.habit.id }).containsExactly("x")
        assertThat(items.done).containsExactly("x")
    }

    @Test
    fun `la revision ignora registros de habitos desconocidos`() {
        val h = habit(id = "a")
        val ghost = habit(id = "ghost")
        val items = reviewItems(listOf(h), listOf(logOf(ghost, dec(6))), target = dec(6))
        assertThat(items.habits.map { it.habit.id }).containsExactly("a")
        assertThat(items.done).isEmpty()
    }

    @Test
    fun `revision sin habitos ni registros queda vacia`() {
        val items = reviewItems(emptyList(), emptyList(), target = dec(6))
        assertThat(items.habits).isEmpty()
        assertThat(items.done).isEmpty()
    }

    @Test
    fun `revision de un dia anterior al alta no muestra el habito`() {
        val h = habit(createdOn = dec(7))
        assertThat(reviewItems(listOf(h), emptyList(), target = dec(6)).habits).isEmpty()
    }

    // ---- Momento memorable por grafemas ----

    private val smile = "😀" // 1 grafema, 2 unidades UTF-16
    private val family = "👨‍👩‍👧" // 1 grafema con ZWJ
    private val accented = "é" // é con acento combinado: 1 grafema, 2 caracteres

    @Test
    fun `takeGraphemes corta por lo que se ve y no parte emojis ni acentos combinados`() {
        assertThat(takeGraphemes("abc", 2)).isEqualTo("ab")
        assertThat(takeGraphemes("abc", 3)).isEqualTo("abc")
        assertThat(takeGraphemes("abc", 10)).isEqualTo("abc")
        assertThat(takeGraphemes("abc", 0)).isEmpty()
        assertThat(takeGraphemes("", 5)).isEmpty()
        assertThat(takeGraphemes("a$smile" + "b", 2)).isEqualTo("a$smile")
        assertThat(takeGraphemes("a$family" + "b", 2)).isEqualTo("a$family")
        assertThat(takeGraphemes("a$accented" + "b", 2)).isEqualTo("a$accented")
    }

    @Test(expected = IllegalArgumentException::class)
    fun `takeGraphemes no admite un maximo negativo`() {
        takeGraphemes("abc", -1)
    }

    @Test
    fun `el momento no parte un emoji en el limite`() {
        val text = "x".repeat(MEMORABLE_MOMENT_MAX - 1) + smile + "zzz"
        assertThat(normalizeMoment(text)).isEqualTo("x".repeat(MEMORABLE_MOMENT_MAX - 1) + smile)
        assertThat(limitMoment(text)).isEqualTo("x".repeat(MEMORABLE_MOMENT_MAX - 1) + smile)
        val zwj = "x".repeat(MEMORABLE_MOMENT_MAX - 1) + family + "zzz"
        assertThat(normalizeMoment(zwj)).isEqualTo("x".repeat(MEMORABLE_MOMENT_MAX - 1) + family)
    }

    @Test
    fun `el momento recorta despues de cortar y nunca acaba en espacio`() {
        val text = "x".repeat(MEMORABLE_MOMENT_MAX - 1) + " siguiente"
        assertThat(normalizeMoment(text)).isEqualTo("x".repeat(MEMORABLE_MOMENT_MAX - 1))
        // Los espacios iniciales no gastan el límite.
        assertThat(normalizeMoment("   " + "y".repeat(MEMORABLE_MOMENT_MAX))).hasLength(MEMORABLE_MOMENT_MAX)
        assertThat(normalizeMoment(" \n ")).isNull()
        assertThat(normalizeMoment("")).isNull()
    }

    @Test
    fun `mientras se escribe el momento queda en una linea y conserva el espacio final`() {
        assertThat(limitMoment("Cena\ncon\r\namigos ")).isEqualTo("Cena con  amigos ")
        assertThat(limitMoment("x".repeat(200))).hasLength(MEMORABLE_MOMENT_MAX)
        assertThat(limitMoment("")).isEmpty()
    }

    // ---- planReviewWrites ----

    @Test
    fun `las altas solo se aplican a habitos programados ese dia`() {
        val daily = habit(id = "d")
        val weekdays = habit(id = "w", days = WEEKDAYS)
        val writes = planReviewWrites(
            changes = ReviewChanges(toAdd = setOf("d", "w"), toRemove = emptySet()),
            habits = listOf(daily, weekdays),
            activeLogIds = emptySet(),
            target = dec(6), // domingo
            today = dec(7),
        )
        assertThat(writes.toAdd.map { it.habit.id }).containsExactly("d")
        assertThat(writes.toRemove).isEmpty()
    }

    @Test
    fun `las bajas solo se aplican a registros activos aunque el habito se archivara despues`() {
        val archived = habit(id = "a", archivedOn = dec(6))
        val notLogged = habit(id = "n")
        val writes = planReviewWrites(
            changes = ReviewChanges(toAdd = emptySet(), toRemove = setOf("a", "n")),
            habits = listOf(archived, notLogged),
            activeLogIds = setOf("a"),
            target = dec(6),
            today = dec(7),
        )
        assertThat(writes.toRemove.map { it.habit.id }).containsExactly("a")
    }

    @Test
    fun `un habito archivado hoy aun se puede dar de alta ayer`() {
        val h = habit(id = "a", archivedOn = dec(7))
        val writes = planReviewWrites(ReviewChanges(setOf("a"), emptySet()), listOf(h), emptySet(), target = dec(6), today = dec(7))
        assertThat(writes.toAdd.map { it.habit.id }).containsExactly("a")
    }

    @Test
    fun `las altas fuera de la ventana o futuras no se aplican`() {
        val h = habit(id = "a")
        val changes = ReviewChanges(setOf("a"), emptySet())
        assertThat(planReviewWrites(changes, listOf(h), emptySet(), target = dec(5), today = dec(7)).toAdd).isEmpty()
        assertThat(planReviewWrites(changes, listOf(h), emptySet(), target = dec(8), today = dec(7)).toAdd).isEmpty()
    }

    @Test
    fun `los ids desconocidos se ignoran y sin cambios no se escribe nada`() {
        val h = habit(id = "a")
        val unknown = planReviewWrites(ReviewChanges(setOf("x"), setOf("y")), listOf(h), setOf("y"), dec(6), dec(7))
        assertThat(unknown).isEqualTo(ReviewWrites(emptyList(), emptyList()))
        val none = planReviewWrites(ReviewChanges(emptySet(), emptySet()), listOf(h), setOf("a"), dec(6), dec(7))
        assertThat(none).isEqualTo(ReviewWrites(emptyList(), emptyList()))
    }

    @Test
    fun `la revision de un dia que cruza de mes aplica las altas`() {
        val nov30 = dec(1).previousDay()
        val h = habit(id = "a", createdOn = nov30.previousDay())
        val writes = planReviewWrites(ReviewChanges(setOf("a"), emptySet()), listOf(h), emptySet(), target = nov30, today = dec(1))
        assertThat(writes.toAdd.map { it.habit.id }).containsExactly("a")
    }

    // ---- Marcado tarde (isLateLog) ----

    private val madrid = kotlinx.datetime.TimeZone.of("Europe/Madrid")

    /** Epoch ms de [date] a la hora [hour]:00 en Madrid. */
    private fun at(date: kotlinx.datetime.LocalDate, hour: Int): Long =
        java.time.ZonedDateTime.of(date.year, date.month.ordinal + 1, date.day, hour, 0, 0, 0, java.time.ZoneId.of("Europe/Madrid"))
            .toInstant().toEpochMilli()

    @Test
    fun `un registro creado su mismo dia no es tarde`() {
        val log = com.isiteki.app.domain.model.HabitLog(
            "h",
            dec(7),
            30,
            com.isiteki.app.domain.model.Area.BODY,
            createdAtMillis = at(dec(7), 23),
        )
        assertThat(isLateLog(log, madrid)).isFalse()
    }

    @Test
    fun `un registro creado al dia siguiente es tarde`() {
        val log = com.isiteki.app.domain.model.HabitLog(
            "h",
            dec(6),
            30,
            com.isiteki.app.domain.model.Area.BODY,
            createdAtMillis = at(dec(7), 0),
        )
        assertThat(isLateLog(log, madrid)).isTrue()
    }

    @Test
    fun `tarde depende de la zona del dia local`() {
        // 23:30 en Madrid del día 6 son las 22:30 UTC del 6, pero las 07:30 del 7 en Tokio.
        val millis = at(dec(6), 23) + 30 * 60_000
        val log = com.isiteki.app.domain.model.HabitLog("h", dec(6), 30, com.isiteki.app.domain.model.Area.BODY, createdAtMillis = millis)
        assertThat(isLateLog(log, madrid)).isFalse()
        assertThat(isLateLog(log, kotlinx.datetime.TimeZone.of("Asia/Tokyo"))).isTrue()
    }

    @Test
    fun `un registro sin fecha de creacion no se considera tarde`() {
        val log = com.isiteki.app.domain.model.HabitLog("h", dec(6), 30, com.isiteki.app.domain.model.Area.BODY)
        assertThat(isLateLog(log, madrid)).isFalse()
    }
}
