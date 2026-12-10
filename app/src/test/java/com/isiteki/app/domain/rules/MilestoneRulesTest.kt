package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.HabitLog
import com.isiteki.app.domain.model.Milestone
import com.isiteki.app.domain.model.MilestoneType
import com.isiteki.app.testing.NOV30
import com.isiteki.app.testing.dec
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import org.junit.Test

class MilestoneRulesTest {

    private fun log(date: LocalDate, minutes: Int, area: Area = Area.BODY, id: String = "h-$area") = HabitLog(id, date, minutes, area)

    /** Un registro diario de [minutes] desde [from] durante [days] días. */
    private fun daily(from: LocalDate, days: Int, minutes: Int = 30, area: Area = Area.BODY) =
        (0 until days).map { log(from.plus(it, DateTimeUnit.DAY), minutes, area) }

    /** Racha con solo hoy abierto, todos los días programados. */
    private fun streakOf(logs: List<HabitLog>, today: LocalDate) =
        computeStreak(logs.map { it.localDate }, today, isOpenDay = { it == today })

    private fun achieved(logs: List<HabitLog>, today: LocalDate) = achievedMilestones(logs, streakOf(logs, today), today)

    private fun ids(list: Collection<Milestone>) = list.map { it.id }

    // ---- Qué hitos hay ----

    @Test
    fun `sin registros no hay ningun hito`() {
        assertThat(achieved(emptyList(), dec(9))).isEmpty()
    }

    @Test
    fun `cruzar el umbral de un area da su nivel con el dia en que se cruzo`() {
        // Cuerpo: 290 min hasta el 5 y +30 el 6 = 320 ≥ 300 (nivel 2 = 5 h).
        val logs = listOf(log(dec(1), 120), log(dec(3), 170), log(dec(6), 30))
        val before = achieved(logs.dropLast(1), dec(5))
        assertThat(before.filter { it.type == MilestoneType.AREA_LEVEL }).isEmpty()
        val after = achieved(logs, dec(6)).single { it.type == MilestoneType.AREA_LEVEL }
        assertThat(after).isEqualTo(Milestone(MilestoneType.AREA_LEVEL, 2, Area.BODY, dec(6)))
        assertThat(after.id).isEqualTo("AREA_LEVEL|2|BODY")
    }

    @Test
    fun `el nivel global y los de area salen todos desde el 2 con su primer dia`() {
        // 20 h el 1 (global 2 = 20 h; área 2 y 3) y 55 h más el 2 (75 h: global 3 = 60 h; área 4 a 6).
        val logs = listOf(log(dec(1), 1200), log(dec(2), 3300))
        val list = achieved(logs, dec(9))
        assertThat(list.filter { it.type == MilestoneType.GLOBAL_LEVEL }.map { it.value to it.achievedOn })
            .containsExactly(2 to dec(1), 3 to dec(2)).inOrder()
        assertThat(list.filter { it.type == MilestoneType.AREA_LEVEL }.map { it.value to it.achievedOn })
            .containsExactly(2 to dec(1), 3 to dec(1), 4 to dec(2), 5 to dec(2), 6 to dec(2)).inOrder()
    }

    @Test
    fun `el area es la congelada en cada registro`() {
        val logs = listOf(log(dec(1), 300, Area.MIND, id = "h"), log(dec(2), 290, Area.BODY, id = "h"))
        val areas = achieved(logs, dec(9)).filter { it.type == MilestoneType.AREA_LEVEL }.map { it.area }
        assertThat(areas).containsExactly(Area.MIND)
    }

    @Test
    fun `los registros con fecha futura no dan hitos hasta su dia`() {
        val logs = listOf(log(dec(10), 300))
        assertThat(achieved(logs, dec(9))).isEmpty()
        assertThat(ids(achieved(logs, dec(10)))).contains("AREA_LEVEL|2|BODY")
    }

    @Test
    fun `dominio al llegar a 1000 h en un area`() {
        val logs = listOf(log(dec(1), 59_990), log(dec(2), 5), log(dec(3), 5))
        val mastery = achieved(logs, dec(9)).filter { it.type == MilestoneType.MASTERY }
        assertThat(mastery).containsExactly(Milestone(MilestoneType.MASTERY, 1000, Area.BODY, dec(3)))
        assertThat(achieved(logs.dropLast(1), dec(9)).none { it.type == MilestoneType.MASTERY }).isTrue()
    }

    @Test
    fun `rachas de 7 30 66 100 y cada 100 hasta 200`() {
        assertThat((1..300).filter(::isStreakMilestone)).containsExactly(7, 30, 66, 100, 200, 300).inOrder()
        val logs = daily(NOV30, 200, minutes = 5)
        val today = NOV30.plus(199, DateTimeUnit.DAY)
        val streak = achieved(logs, today).filter { it.type == MilestoneType.STREAK }
        assertThat(streak.map { it.value }).containsExactly(7, 30, 66, 100, 200).inOrder()
        assertThat(streak.last().achievedOn).isEqualTo(today)
        assertThat(streak.first().achievedOn).isEqualTo(NOV30.plus(6, DateTimeUnit.DAY))
    }

    @Test
    fun `una racha rota no borra el hito y repetir 7 no cambia su primer dia`() {
        // 7 días (1 a 7), fallos el 8 (lo salva el escudo) y el 9 (rompe), otros 7 (10 a 16).
        val logs = daily(dec(1), 7) + daily(dec(10), 7)
        assertThat(streakOf(logs, dec(16)).current).isEqualTo(7)
        val streak = achieved(logs, dec(20)).filter { it.type == MilestoneType.STREAK }
        assertThat(streak).containsExactly(Milestone(MilestoneType.STREAK, 7, null, dec(7)))
    }

    // ---- Qué se guarda ----

    @Test
    fun `la primera vez todo lo ya alcanzado se guarda celebrado y no se muestra`() {
        val logs = daily(NOV30, 10, minutes = 60)
        val list = achieved(logs, dec(9))
        val stored = milestonesToStore(list, stored = emptyList(), firstTime = true)
        assertThat(stored).isNotEmpty()
        assertThat(stored.all { it.celebrated }).isTrue()
        assertThat(celebrationQueue(stored, ids(list).toSet())).isEmpty()
    }

    @Test
    fun `despues de sembrar solo lo nuevo se guarda sin celebrar y un hito no se repite`() {
        val logs = daily(NOV30, 6)
        val seeded = milestonesToStore(achieved(logs, dec(5)), emptyList(), firstTime = true)
        val now = achieved(logs + log(dec(6), 30), dec(6))
        val fresh = milestonesToStore(now, seeded, firstTime = false)
        assertThat(fresh).containsExactly(Milestone(MilestoneType.STREAK, 7, null, dec(6)))
        // Celebrado, desmarcado y vuelto a marcar: ya está guardado, no sale otra vez.
        val celebrated = seeded + fresh.map { it.copy(celebrated = true) }
        assertThat(milestonesToStore(now, celebrated, firstTime = false)).isEmpty()
        assertThat(celebrationQueue(celebrated, ids(now).toSet())).isEmpty()
    }

    @Test
    fun `dos niveles de golpe solo celebran el mayor`() {
        val now = listOf(
            Milestone(MilestoneType.AREA_LEVEL, 2, Area.BODY, dec(1)),
            Milestone(MilestoneType.AREA_LEVEL, 3, Area.BODY, dec(1)),
            Milestone(MilestoneType.AREA_LEVEL, 2, Area.MIND, dec(1)),
        )
        val stored = milestonesToStore(now, emptyList(), firstTime = false, collapseLevels = true)
        assertThat(stored.filter { !it.celebrated }.map { it.id }).containsExactly("AREA_LEVEL|3|BODY", "AREA_LEVEL|2|MIND")
    }

    @Test
    fun `una reevaluacion por fecha conserva los dos niveles aunque lleguen juntos`() {
        // Registros futuros que pasan a contar (D-011): el 2 cruzado el martes y el 3 el jueves.
        val now = listOf(
            Milestone(MilestoneType.AREA_LEVEL, 2, Area.BODY, dec(1)),
            Milestone(MilestoneType.AREA_LEVEL, 3, Area.BODY, dec(3)),
        )
        val stored = milestonesToStore(now, emptyList(), firstTime = false)
        assertThat(stored.none { it.celebrated }).isTrue()
        assertThat(ids(celebrationQueue(stored, ids(now).toSet())))
            .containsExactly("AREA_LEVEL|3|BODY", "AREA_LEVEL|2|BODY").inOrder()
    }

    @Test
    fun `un nivel ya guardado no se suprime por otro nuevo de una evaluacion posterior`() {
        // El 2 de Cuerpo llegó en una operación y está guardado sin ver; el 3 llega en otra.
        val level2 = Milestone(MilestoneType.AREA_LEVEL, 2, Area.BODY, dec(1))
        val level3 = Milestone(MilestoneType.AREA_LEVEL, 3, Area.BODY, dec(3))
        val stored = milestonesToStore(listOf(level2, level3), listOf(level2), firstTime = false)
        assertThat(stored).containsExactly(level3)
        assertThat(ids(celebrationQueue(listOf(level2) + stored, setOf(level2.id, level3.id))))
            .containsExactly("AREA_LEVEL|3|BODY", "AREA_LEVEL|2|BODY").inOrder()
    }

    @Test
    fun `un primer cruce anterior adelanta la fecha y conserva celebrated`() {
        val saved = Milestone(MilestoneType.AREA_LEVEL, 2, Area.BODY, dec(2), celebrated = true)
        val earlier = saved.copy(achievedOn = dec(1), celebrated = false)
        assertThat(milestonesToStore(listOf(earlier), listOf(saved), firstTime = false))
            .containsExactly(saved.copy(achievedOn = dec(1)))
        // Nunca se atrasa: un cruce recalculado posterior no cambia nada.
        assertThat(milestonesToStore(listOf(saved.copy(achievedOn = dec(5))), listOf(saved), firstTime = false)).isEmpty()
        // Con logs: 4 h el 1 y 1 h el 2 dan el nivel 2 el 2; 1 h más el 1 lo adelanta al 1.
        val logs = listOf(log(dec(1), 240, id = "a"), log(dec(2), 60, id = "b"))
        val stored = milestonesToStore(achieved(logs, dec(2)), emptyList(), firstTime = false)
        assertThat(stored.single { it.id == saved.id }.achievedOn).isEqualTo(dec(2))
        val late = milestonesToStore(achieved(logs + log(dec(1), 60, id = "b"), dec(2)), stored, firstTime = false)
        assertThat(late.single { it.id == saved.id }.achievedOn).isEqualTo(dec(1))
    }

    // ---- Cola ----

    @Test
    fun `la cola va del mas grande al mas pequeno`() {
        val stored = listOf(
            Milestone(MilestoneType.AREA_LEVEL, 5, Area.BODY, dec(9)),
            Milestone(MilestoneType.STREAK, 7, null, dec(9)),
            Milestone(MilestoneType.GLOBAL_LEVEL, 3, null, dec(9)),
            Milestone(MilestoneType.MASTERY, 1000, Area.MIND, dec(9)),
            Milestone(MilestoneType.AREA_LEVEL, 2, Area.MIND, dec(9)),
        )
        val queue = celebrationQueue(stored, ids(stored).toSet())
        assertThat(ids(queue))
            .containsExactly("MASTERY|1000|MIND", "GLOBAL_LEVEL|3", "STREAK|7", "AREA_LEVEL|5|BODY", "AREA_LEVEL|2|MIND")
            .inOrder()
    }

    @Test
    fun `un hito deshecho antes de verlo no sale hasta volver a alcanzarlo`() {
        val pending = Milestone(MilestoneType.STREAK, 7, null, dec(9))
        assertThat(celebrationQueue(listOf(pending), emptySet())).isEmpty()
        assertThat(celebrationQueue(listOf(pending), setOf(pending.id))).containsExactly(pending)
        assertThat(celebrationQueue(listOf(pending.copy(celebrated = true)), setOf(pending.id))).isEmpty()
    }

    // ---- Textos ----

    @Test
    fun `textos de la celebracion grande`() {
        fun text(type: MilestoneType, value: Int, area: Area? = null, total: Long = 0, areaMinutes: Long = 0) =
            milestoneText(Milestone(type, value, area, dec(9)), total, areaMinutes)
        assertThat(text(MilestoneType.GLOBAL_LEVEL, 8, total = 186 * 60L))
            .isEqualTo(MilestoneText("NIVEL 8", "186 horas invertidas en tu vida."))
        assertThat(text(MilestoneType.AREA_LEVEL, 5, Area.BODY, areaMinutes = 50 * 60L))
            .isEqualTo(MilestoneText("CUERPO · NIVEL 5", "50 h. Te faltan 25 h para el 6."))
        assertThat(text(MilestoneType.STREAK, 7)).isEqualTo(MilestoneText("7 DÍAS", "Una semana entera. Ya no es suerte."))
        assertThat(text(MilestoneType.STREAK, 30).detail).isEqualTo("Un mes sin romper la cadena.")
        assertThat(text(MilestoneType.STREAK, 66).detail).isEqualTo("La media para que un hábito sea automático. Lo has hecho.")
        assertThat(text(MilestoneType.STREAK, 100).detail).isEqualTo("Tres cifras.")
        assertThat(text(MilestoneType.STREAK, 200)).isEqualTo(MilestoneText("200 DÍAS", "Sigues."))
        assertThat(text(MilestoneType.MASTERY, 1000, Area.MIND))
            .isEqualTo(MilestoneText("DOMINIO · MENTE", "1.000 horas. Esto ya es parte de ti."))
    }

    @Test
    fun `las horas hechas se redondean hacia abajo y las que faltan hacia arriba`() {
        fun text(type: MilestoneType, value: Int, area: Area? = null, total: Long = 0, areaMinutes: Long = 0) =
            milestoneText(Milestone(type, value, area, dec(9)), total, areaMinutes).detail
        // 20 h 35 min: nivel global 2 con 20 horas, nunca 21.
        assertThat(text(MilestoneType.GLOBAL_LEVEL, 2, total = 20 * 60L + 35)).isEqualTo("20 horas invertidas en tu vida.")
        // Cuerpo con 14 h 50 min (nivel 2): 14 h hechas y faltan 10 min, que suben a 0,2 h.
        assertThat(text(MilestoneType.AREA_LEVEL, 2, Area.BODY, areaMinutes = 14 * 60L + 50))
            .isEqualTo("14 h. Te faltan 0,2 h para el 3.")
        // Por debajo de 10 h, con un decimal hacia abajo: 5 h 59 min es 5,9 h.
        assertThat(text(MilestoneType.AREA_LEVEL, 2, Area.BODY, areaMinutes = 5 * 60L + 59))
            .isEqualTo("5,9 h. Te faltan 9,1 h para el 3.")
    }
}
