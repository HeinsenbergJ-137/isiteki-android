package com.isiteki.app.debugtools

import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.Cadence
import com.isiteki.app.domain.model.DayNote
import com.isiteki.app.domain.model.DayPlan
import com.isiteki.app.domain.model.Habit
import com.isiteki.app.domain.model.HabitLog
import com.isiteki.app.domain.model.HabitSchedule
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.model.LifeMark
import com.isiteki.app.domain.model.MonthPlan
import com.isiteki.app.domain.model.MorningReview
import com.isiteki.app.domain.repository.ScenarioInfo
import com.isiteki.app.domain.rules.EVERY_DAY
import com.isiteki.app.domain.rules.previousDay
import com.isiteki.app.domain.rules.weekStart
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.minus
import kotlinx.datetime.plus

// Escenarios del modo prueba (D-019). Solo existen en la compilación debug. Son funciones puras: a
// partir del día real construyen el historial y la fecha simulada; `RoomScenarioWriter` los escribe
// en la base de prueba y `ScenariosTest` comprueba que cada uno deja la racha, el récord, el escudo y
// el % de semana que promete.

/** Perfil de los escenarios. */
data class ScenarioProfile(
    val name: String = "Prueba",
    val birthDate: LocalDate = LocalDate(1995, 6, 15),
    val reviewTime: LocalTime = LocalTime(8, 0),
    val startDate: LocalDate,
)

/**
 * Lo que deja preparado un escenario.
 *
 * @property today fecha simulada: hoy, salvo los escenarios de semana (el domingo de esta semana).
 * @property profile `null` en el escenario vacío (se abre la configuración inicial).
 */
data class ScenarioData(
    val today: LocalDate,
    val profile: ScenarioProfile?,
    val habits: List<HabitWithSchedules> = emptyList(),
    val logs: List<HabitLog> = emptyList(),
    val reviews: List<MorningReview> = emptyList(),
    val dayPlans: List<DayPlan> = emptyList(),
    val dayNotes: List<DayNote> = emptyList(),
    val monthPlans: List<MonthPlan> = emptyList(),
    /** Fechas marcadas en VIDA (D-039). */
    val lifeMarks: List<LifeMark> = emptyList(),
)

class Scenario(val info: ScenarioInfo, val build: (realToday: LocalDate) -> ScenarioData)

object Scenarios {
    const val STREAK_6 = "racha_6"
    const val STREAK_12_SHIELD_USED = "racha_12_escudo_usado"
    const val SHIELD_AVAILABLE = "escudo_disponible"
    const val BROKEN_RECORD_23 = "racha_rota_record_23"
    const val WEEK_69 = "semana_69"
    const val PARTIAL_WEEK = "semana_parcial"
    const val FORGOTTEN_YESTERDAY = "ayer_olvidado"
    const val FULL_MONTH = "mes_lleno"
    const val ABOUT_TO_LEVEL_UP = "a_punto_de_subir"
    const val RANKS_AND_MARKS = "rangos_y_marcas"
    const val EMPTY = "vacio"

    val all: List<Scenario> = listOf(
        Scenario(ScenarioInfo(STREAK_6, "Racha de 6", "Marca 1 hoy: la racha pasa a 7."), ::streakOf6),
        Scenario(
            ScenarioInfo(STREAK_12_SHIELD_USED, "Racha 12 con escudo usado", "No marques nada y pasa 2 días: la racha se rompe."),
            ::streak12ShieldUsed,
        ),
        Scenario(
            ScenarioInfo(SHIELD_AVAILABLE, "Escudo disponible", "No marques nada y pasa 2 días: el escudo salva el día."),
            ::shieldAvailable,
        ),
        Scenario(ScenarioInfo(BROKEN_RECORD_23, "Racha rota, récord 23", "El récord se ve con la racha a 0."), ::brokenRecord23),
        Scenario(ScenarioInfo(WEEK_69, "Semana al 69 %", "Domingo: marca el pendiente y la semana cuenta."), ::weekAt69),
        Scenario(
            ScenarioInfo(PARTIAL_WEEK, "Semana parcial", "Domingo: 6/semana desde el jueves y 2/semana desde el sábado."),
            ::partialWeek,
        ),
        Scenario(
            ScenarioInfo(FORGOTTEN_YESTERDAY, "Ayer olvidado", "Hoy 2 de 4 y ayer 1 de 4: prueba la pestaña AYER."),
            ::forgottenYesterday,
        ),
        Scenario(
            ScenarioInfo(FULL_MONTH, "Mes lleno", "Domingo: 6 hábitos, 5 semanas, sueño y lo mejor del día. Racha 22."),
            ::fullMonth,
        ),
        Scenario(
            ScenarioInfo(ABOUT_TO_LEVEL_UP, "A punto de subir", "Racha 6 y Cuerpo a 10 min del nivel 2: marca Entrenar."),
            ::aboutToLevelUp,
        ),
        Scenario(
            ScenarioInfo(RANKS_AND_MARKS, "Rangos y marcas", "Cuerpo en DOMINIO, Leer protagonista, 3 fechas en VIDA y reflexión."),
            ::ranksAndMarks,
        ),
        Scenario(ScenarioInfo(EMPTY, "Vacío", "Sin perfil: se abre la configuración inicial."), {
            ScenarioData(today = it, profile = null)
        }),
    )

    fun byId(id: String): Scenario = all.firstOrNull { it.info.id == id } ?: error("Escenario desconocido: $id")
}

// --- Escenarios ---------------------------------------------------------------------------------

/** 4 hábitos diarios, 6 días seguidos cumplidos hasta ayer, hoy sin marcar. */
private fun streakOf6(realToday: LocalDate): ScenarioData {
    val today = realToday
    val habits = fourDaily(createdOn = today.minusDays(6))
    return ScenarioData(
        today = today,
        profile = ScenarioProfile(startDate = today.minusDays(6)),
        habits = habits,
        logs = allDone(habits, today.minusDays(6)..today.minusDays(1)),
    )
}

/**
 * Fase 8 (D-034): como [streakOf6], pero «Entrenar» se alargó a 65 min anteayer (plan del día), así que
 * Cuerpo lleva 4 h 50 min, a 10 min del nivel 2 (5 h). Marcar «Entrenar» hoy da en cola `7 DÍAS` y
 * `CUERPO · NIVEL 2`; cualquier otro hábito, solo `7 DÍAS`. Lo ya alcanzado (nivel 2 de Profesión) se
 * guarda sin mostrarse al cargar.
 */
private fun aboutToLevelUp(realToday: LocalDate): ScenarioData {
    val base = streakOf6(realToday)
    val train = base.habits.first { it.habit.area == Area.BODY }
    val longer = realToday.minusDays(2)
    return base.copy(logs = base.logs.map { if (it.habitId == train.habit.id && it.localDate == longer) it.copy(minutes = 65) else it })
}

/**
 * 12 días de racha y ayer fallado, ya cerrado por su revisión y salvado por el escudo de esta semana.
 * Para que ayer caiga en la semana de hoy, si hoy es lunes la fecha simulada es el martes.
 */
private fun streak12ShieldUsed(realToday: LocalDate): ScenarioData {
    val today = if (realToday.dayOfWeek == DayOfWeek.MONDAY) realToday.plusDays(1) else realToday
    val missed = today.previousDay()
    val start = missed.minusDays(12)
    val habits = fourDaily(createdOn = start)
    return ScenarioData(
        today = today,
        profile = ScenarioProfile(startDate = start),
        habits = habits,
        logs = allDone(habits, start..missed.minusDays(1)),
        reviews = listOf(MorningReview(reviewedDate = missed, sleepHours = null)),
    )
}

/** Racha de 5 hasta ayer, ningún fallo esta semana (escudo libre), hoy sin marcar. */
private fun shieldAvailable(realToday: LocalDate): ScenarioData {
    val today = realToday
    val habits = fourDaily(createdOn = today.minusDays(5))
    return ScenarioData(
        today = today,
        profile = ScenarioProfile(startDate = today.minusDays(5)),
        habits = habits,
        logs = allDone(habits, today.minusDays(5)..today.minusDays(1)),
    )
}

/** Récord de 23 días que acabó hace un mes; desde entonces, nada: racha actual 0. */
private fun brokenRecord23(realToday: LocalDate): ScenarioData {
    val today = realToday
    val start = today.minusDays(53)
    val habits = fourDaily(createdOn = start)
    return ScenarioData(
        today = today,
        profile = ScenarioProfile(startDate = start),
        habits = habits,
        logs = allDone(habits, start..today.minusDays(31)),
    )
}

/**
 * Domingo. «Planificar el día» diario y «Entrenar» de lunes a sábado: 13 esperados, 9 hechos (69 %).
 * Hoy solo queda «Planificar el día»: al marcarlo, 10 de 13 (76 %) y la semana cuenta.
 */
private fun weekAt69(realToday: LocalDate): ScenarioData {
    val today = sundayOf(realToday)
    val monday = weekStart(today)
    val plan = habit("Planificar el día", Area.MIND, 10, monday, EVERY_DAY, order = 0)
    val train = habit("Entrenar", Area.BODY, 45, monday, MONDAY_TO_SATURDAY, order = 1)
    val logs = (0..3).map { log(plan, monday.plusDays(it)) } + (1..5).map { log(train, monday.plusDays(it)) }
    return ScenarioData(today = today, profile = ScenarioProfile(startDate = monday), habits = listOf(plan, train), logs = logs)
}

/** Domingo. «6 veces por semana» creado el jueves (exige 4) y «2 veces por semana» creado el sábado (exige 1). */
private fun partialWeek(realToday: LocalDate): ScenarioData {
    val today = sundayOf(realToday)
    val monday = weekStart(today)
    val six = habit("Caminar", Area.BODY, 30, monday.plusDays(3), Cadence.TimesPerWeek(6), order = 0)
    val two = habit("Cena sin móvil", Area.FAMILY, 60, monday.plusDays(5), Cadence.TimesPerWeek(2), order = 1)
    return ScenarioData(today = today, profile = ScenarioProfile(startDate = monday), habits = listOf(six, two))
}

/** 4 hábitos diarios: hoy 2 de 4 marcados y ayer 1 de 4 (ayer sigue abierto). */
private fun forgottenYesterday(realToday: LocalDate): ScenarioData {
    val today = realToday
    val yesterday = today.previousDay()
    val habits = fourDaily(createdOn = yesterday)
    return ScenarioData(
        today = today,
        profile = ScenarioProfile(startDate = yesterday),
        habits = habits,
        logs = listOf(log(habits[0], yesterday), log(habits[0], today), log(habits[1], today)),
    )
}

// --- Piezas -------------------------------------------------------------------------------------

internal val MONDAY_TO_SATURDAY: Cadence = Cadence.Days(DayOfWeek.entries.toSet() - DayOfWeek.SUNDAY)

private fun fourDaily(createdOn: LocalDate): List<HabitWithSchedules> = listOf(
    habit("Planificar el día", Area.MIND, 10, createdOn, EVERY_DAY, order = 0),
    habit("Entrenar", Area.BODY, 45, createdOn, EVERY_DAY, order = 1),
    habit("Trabajo profundo", Area.CAREER, 60, createdOn, EVERY_DAY, order = 2),
    habit("Llamar a casa", Area.FAMILY, 15, createdOn, EVERY_DAY, order = 3),
)

internal fun habit(
    title: String,
    area: Area,
    minutes: Int,
    createdOn: LocalDate,
    cadence: Cadence,
    order: Int,
    type: HabitType = HabitType.NON_NEGOTIABLE,
): HabitWithSchedules {
    // Id estable por escenario: el escenario se reconstruye siempre igual.
    val id = "escenario-$order-${title.lowercase().replace(' ', '-')}"
    return HabitWithSchedules(
        habit = Habit(
            id = id,
            title = title,
            area = area,
            type = type,
            minutes = minutes,
            createdOn = createdOn,
            sortOrder = order,
        ),
        schedules = listOf(HabitSchedule(habitId = id, effectiveFrom = createdOn, cadence = cadence)),
    )
}

internal fun log(item: HabitWithSchedules, date: LocalDate) =
    HabitLog(habitId = item.habit.id, localDate = date, minutes = item.habit.minutes, areaAtLog = item.habit.area)

private fun allDone(habits: List<HabitWithSchedules>, days: ClosedRange<LocalDate>): List<HabitLog> {
    val logs = mutableListOf<HabitLog>()
    var day = days.start
    while (day <= days.endInclusive) {
        habits.forEach { logs += log(it, day) }
        day = day.plusDays(1)
    }
    return logs
}

internal fun sundayOf(date: LocalDate): LocalDate = weekStart(date).plusDays(6)

internal fun LocalDate.plusDays(n: Int): LocalDate = plus(n, DateTimeUnit.DAY)

internal fun LocalDate.minusDays(n: Int): LocalDate = minus(n, DateTimeUnit.DAY)
