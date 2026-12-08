package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.testing.WEEKDAYS
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.habit
import com.isiteki.app.testing.logOf
import org.junit.Test

// Calendario: 2026-12-05 es sábado, 2026-12-06 domingo y 2026-12-07 lunes.
class ReviewRulesTest {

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
}
