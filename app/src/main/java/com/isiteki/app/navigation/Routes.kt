package com.isiteki.app.navigation

import kotlinx.datetime.LocalDate

/** Única fuente de rutas: así las features se enlazan sin importarse entre sí. */
object Routes {
    const val ONBOARDING = "onboarding"
    const val TODAY = "today"
    const val MONTH = "month"
    const val CHARACTER = "character"
    const val SETTINGS = "settings"

    /** Argumento de la revisión con el día revisado, en ISO `YYYY-MM-DD`. */
    const val REVIEW_DATE_ARG = "date"
    const val REVIEW = "review/{$REVIEW_DATE_ARG}"

    fun review(target: LocalDate) = "review/$target"

    /** Argumento del plan del día con el día planificado (hoy o mañana), en ISO `YYYY-MM-DD`. */
    const val PLAN_DATE_ARG = "date"
    const val PLAN = "plan/{$PLAN_DATE_ARG}"

    fun plan(date: LocalDate) = "plan/$date"

    /** Clave del aviso de sistema que una pantalla deja a la anterior al volver ([Navigator.backTo]). */
    const val NOTICE_RESULT = "notice"
}
