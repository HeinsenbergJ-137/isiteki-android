package com.isiteki.app.navigation

import com.isiteki.app.domain.model.Area
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth

/** Única fuente de rutas: así las features se enlazan sin importarse entre sí. */
object Routes {
    const val ONBOARDING = "onboarding"
    const val TODAY = "today"

    /** Tareas sueltas e inbox (D-041). */
    const val TASKS = "tasks"
    const val MONTH = "month"

    /** Argumento opcional de Mes: el bloque al que se baja al llegar (p. ej. desde Ajustes). */
    const val MONTH_FOCUS_ARG = "focus"
    const val MONTH_PATTERN = "month?$MONTH_FOCUS_ARG={$MONTH_FOCUS_ARG}"

    /** Baja hasta «Hábitos del mes». */
    const val MONTH_FOCUS_HABITS = "habits"

    fun month(focus: String) = "month?$MONTH_FOCUS_ARG=$focus"

    /** Mes abierto en HÁBITOS: desde Hoy sin hábitos (`IR A MES`) y desde Ajustes > Hábitos. */
    fun monthHabits() = month(MONTH_FOCUS_HABITS)
    const val CHARACTER = "character"
    const val SETTINGS = "settings"

    /** Argumento opcional de Ajustes: la fila que se abre al llegar (p. ej. desde VIDA). */
    const val SETTINGS_FOCUS_ARG = "focus"
    const val SETTINGS_PATTERN = "settings?$SETTINGS_FOCUS_ARG={$SETTINGS_FOCUS_ARG}"

    /** Abre la fila «Fecha de nacimiento». */
    const val SETTINGS_FOCUS_BIRTH = "birth"

    /** Baja hasta la sección «Yo futuro» (desde Personaje: `EMPEZAR`). */
    const val SETTINGS_FOCUS_FUTURE = "future"

    fun settings(focus: String) = "settings?$SETTINGS_FOCUS_ARG=$focus"

    /** Baja hasta «Yo futuro» y abre la frase de [area] (desde Personaje: `Sin frase · añadir ›`). */
    fun settingsFuture(area: Area) = settings("$SETTINGS_FOCUS_FUTURE:${area.name}")

    /** Área de un foco de [settingsFuture], o `null` si el foco no es de un área. */
    fun futureAreaOf(focus: String?): Area? =
        focus?.substringAfter("$SETTINGS_FOCUS_FUTURE:", "")?.let { name -> Area.entries.firstOrNull { it.name == name } }

    /** Argumento de la revisión con el día revisado, en ISO `YYYY-MM-DD`. */
    const val REVIEW_DATE_ARG = "date"
    const val REVIEW = "review/{$REVIEW_DATE_ARG}"

    fun review(target: LocalDate) = "review/$target"

    /** Argumento del plan del día con el día planificado (hoy o mañana), en ISO `YYYY-MM-DD`. */
    const val PLAN_DATE_ARG = "date"
    const val PLAN = "plan/{$PLAN_DATE_ARG}"

    fun plan(date: LocalDate) = "plan/$date"

    /** Argumento de «Prepara el mes» con el mes que se prepara, en ISO `YYYY-MM`. */
    const val PREPARE_MONTH_ARG = "month"
    const val PREPARE_MONTH = "prepare/{$PREPARE_MONTH_ARG}"

    fun prepareMonth(month: YearMonth) = "prepare/$month"

    /** Pantalla de enfoque (D-032): sin sesión en el argumento, solo hay una a la vez. */
    const val FOCUS = "focus"

    /** Argumento opcional del enfoque: abre la hoja de `TERMINAR` (desde la notificación). */
    const val FOCUS_FINISH_ARG = "finish"
    const val FOCUS_PATTERN = "focus?$FOCUS_FINISH_ARG={$FOCUS_FINISH_ARG}"

    /** El enfoque con la hoja `Llevas N min. ¿Lo marcas como hecho?` abierta. */
    const val FOCUS_FINISH = "focus?$FOCUS_FINISH_ARG=true"

    /**
     * Clave del resultado que el enfoque deja a Hoy al registrar con `HECHO` (`<hábito>|<día>`): Hoy
     * celebra como si se hubiera marcado allí.
     */
    const val FOCUS_DONE_RESULT = "focusDone"

    fun focusDone(habitId: String, date: LocalDate) = "$habitId|$date"

    /** Hábito y día de un resultado de [focusDone], o `null` si no se entiende. */
    fun parseFocusDone(value: String): Pair<String, LocalDate>? {
        val habitId = value.substringBefore('|', "").takeIf { it.isNotEmpty() } ?: return null
        val date = runCatching { LocalDate.parse(value.substringAfter('|')) }.getOrNull() ?: return null
        return habitId to date
    }

    /** Clave del aviso de sistema que una pantalla deja a la anterior al volver ([Navigator.backTo]). */
    const val NOTICE_RESULT = "notice"
}
