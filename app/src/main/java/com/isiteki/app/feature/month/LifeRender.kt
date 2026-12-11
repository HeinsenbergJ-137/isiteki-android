package com.isiteki.app.feature.month

import com.isiteki.app.domain.rules.LIFE_MARKS_MAX
import com.isiteki.app.domain.rules.LifeMarkError
import com.isiteki.app.domain.rules.formatThousands
import com.isiteki.app.domain.rules.lifeHorizonEnd
import com.isiteki.app.domain.rules.lifeMarksByWeek
import com.isiteki.app.domain.rules.lifeWeekFirstDay
import com.isiteki.app.domain.rules.lifeWeeks
import com.isiteki.app.domain.rules.validateLifeMark
import com.isiteki.app.ui.formatNumericDate
import com.isiteki.app.ui.formatTenths

// VIDA (D-031) con sus fechas marcadas (D-039): datos del dominio + estado efímero → lo que se pinta.

internal fun lifeUi(s: MonthSources, t: MonthTransient): LifeUi {
    val profile = s.journal.profile ?: return LifeUi()
    val birth = profile.birthDate ?: return LifeUi()
    val life = lifeWeeks(birth, s.journal.today, profile.lifeHorizonYears) ?: return LifeUi()
    val line = when {
        s.settings.hardMode -> "Esta semana no vuelve."
        life.left == 1 -> "Te queda 1 semana."
        else -> "Te quedan ${formatThousands(life.left)} semanas."
    }
    val byWeek = lifeMarksByWeek(s.lifeMarks, birth, profile.lifeHorizonYears)
    val selected = t.lifeWeek?.takeIf { it in 0 until life.total }
    val draft = t.markDraft
    return LifeUi(
        hasBirth = true,
        total = life.total,
        lived = life.lived,
        current = (life.current - 1).takeIf { life.currentInGrid },
        summary = "SEMANA ${formatThousands(life.current)} DE ${formatThousands(life.total)} · ${formatTenths(life.percentTenths)} %",
        line = line,
        marked = byWeek.keys,
        selected = selected,
        selectedTitle = selected?.let { "SEMANA ${formatThousands(it + 1)} · ${formatNumericDate(lifeWeekFirstDay(birth, it))}" }.orEmpty(),
        selectedMarks = selected?.let { byWeek[it] }.orEmpty().map { LifeMarkUi(it.id, "[${formatNumericDate(it.date)} · ${it.label}]") },
        canMark = s.lifeMarks.size < LIFE_MARKS_MAX,
        outsideMarks = s.lifeMarks.filter { it.date !in birth..lifeHorizonEnd(birth, profile.lifeHorizonYears) }
            .sortedBy { it.date }
            .map { LifeMarkUi(it.id, "[${formatNumericDate(it.date)} · ${it.label}]") },
        editor = draft?.let {
            val others = s.lifeMarks.count { m -> m.id != it.id }
            val errors = validateLifeMark(it.date, it.label, birth, profile.lifeHorizonYears, others)
            LifeMarkEditorUi(
                id = it.id,
                date = it.date,
                dateText = formatNumericDate(it.date),
                label = it.label,
                minDate = birth,
                maxDate = lifeHorizonEnd(birth, profile.lifeHorizonYears),
                pickingDate = it.pickingDate,
                error =
                    it.writeError
                        ?: errors.minByOrNull { e -> e.ordinal }?.takeIf { e -> e != LifeMarkError.EMPTY_LABEL }?.let(::lifeMarkErrorText),
                canSave = errors.isEmpty() && !it.saving,
                confirmDelete = it.confirmDelete,
                saving = it.saving,
            )
        },
    )
}

/** Qué falta para guardar una fecha marcada. Sin culpa: siempre la siguiente acción. */
internal fun lifeMarkErrorText(error: LifeMarkError): String = when (error) {
    LifeMarkError.NO_BIRTH -> "Pon tu fecha de nacimiento."
    LifeMarkError.OUT_OF_HORIZON -> "Elige una fecha dentro de tu vida en semanas."
    LifeMarkError.EMPTY_LABEL -> "Escribe qué pasa ese día."
    LifeMarkError.LABEL_TOO_LONG -> "Como mucho 30 caracteres."
    LifeMarkError.TOO_MANY -> "Ya tienes 100 fechas. Borra una."
}
