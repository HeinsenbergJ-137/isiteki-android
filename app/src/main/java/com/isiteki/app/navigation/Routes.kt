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
}
