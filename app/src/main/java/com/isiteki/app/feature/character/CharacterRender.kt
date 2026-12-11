package com.isiteki.app.feature.character

import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.FutureSelf
import com.isiteki.app.domain.model.Milestone
import com.isiteki.app.domain.repository.Journal
import com.isiteki.app.domain.rules.AreaRank
import com.isiteki.app.domain.rules.LevelInfo
import com.isiteki.app.domain.rules.MILESTONE_ORDER
import com.isiteki.app.domain.rules.areaRank
import com.isiteki.app.domain.rules.computeProgress
import com.isiteki.app.domain.rules.formatHoursDone
import com.isiteki.app.domain.rules.futureSelfProgress
import com.isiteki.app.domain.rules.habitMinutesInArea
import com.isiteki.app.domain.rules.levelRemainingText
import com.isiteki.app.domain.rules.milestoneText
import com.isiteki.app.domain.rules.particlesFor
import com.isiteki.app.domain.rules.recentAreaMinutes
import com.isiteki.app.domain.rules.weekRecords
import com.isiteki.app.ui.formatLongDate
import com.isiteki.app.ui.label
import com.isiteki.app.ui.twoDigits

/** Lo que Personaje lee: el diario, el yo futuro y los hitos guardados. */
internal class CharacterSources(val j: Journal, val futureSelf: List<FutureSelf>, val milestones: List<Milestone>)

/** Lo que el usuario abrió: las áreas desplegadas y la lista de hitos. */
internal data class CharacterTransient(val expanded: Set<Area> = emptySet(), val milestonesOpen: Boolean = false)

/** Estado de Personaje (D-033) a partir de [src]: solo progreso real, calculado con `domain/rules`. */
internal fun characterUiState(src: CharacterSources, t: CharacterTransient): CharacterUiState {
    val j = src.j
    val progress = computeProgress(j.habits, j.logs, j.reviews, j.today)
    val areaMinutes = progress.areas.mapValues { (_, info) -> info.totalMinutes }
    val particles = particlesFor(progress.global.level)
    val weeks = j.profile?.let { weekRecords(j.habits, j.logs, it.startDate, j.today) }
    return CharacterUiState(
        loading = false,
        level = progress.global.level,
        particles = particles.count,
        halo = particles.halo,
        future = futureSelfProgress(src.futureSelf, areaMinutes)?.let { FutureUi("${it.percent} %", it.fraction) },
        hoursTitle = "TUS HORAS · ${formatHoursDone(progress.totalMinutes)} en total",
        areas = Area.entries.map { area ->
            areaRow(area, progress.areas.getValue(area), src, area in t.expanded)
        },
        records = "RÉCORD DE RACHA ${progress.streak.best} · " +
            "MEJOR SEMANA ${weeks?.bestPercent?.let { "$it %" } ?: "—"} · " +
            "SEMANAS QUE CONTARON ${weeks?.counted ?: 0}",
        milestones = src.milestones
            .filter { it.celebrated }
            .sortedWith(compareByDescending<Milestone> { it.achievedOn }.then(MILESTONE_ORDER))
            .map { "${milestoneText(it, 0, 0).title} · ${formatLongDate(it.achievedOn)}" },
        milestonesOpen = t.milestonesOpen,
    )
}

private fun areaRow(area: Area, info: LevelInfo, src: CharacterSources, expanded: Boolean): AreaRowUi {
    val j = src.j
    val future = src.futureSelf.firstOrNull { it.area == area && it.phrase.isNotBlank() }
    val toward = future?.let { futureSelfProgress(listOf(it), mapOf(area to info.totalMinutes)) }
    return AreaRowUi(
        area = area,
        label = area.label(),
        level = info.level,
        isMastery = info.isMastery,
        levelLabel = areaRank(info).let { rank ->
            if (rank ==
                AreaRank.DOMINIO
            ) {
                rank.label
            } else {
                "NV ${twoDigits(info.level)} · ${rank.label}"
            }
        },
        progressText = "${formatHoursDone(info.totalMinutes)} · ${levelRemainingText(info)}",
        progress = if (info.isMastery) 1f else info.progress,
        phrase = future?.phrase,
        towardFuture = toward?.let {
            "Hacia tu yo futuro: ${formatHoursDone(it.doneMinutes).removeSuffix(" h")} de ${future.goalHours} h (${it.percent} %)"
        },
        habits = habitMinutesInArea(j.habits, j.logs, area, j.today).map { "${it.title} · ${formatHoursDone(it.minutes)}" },
        recent = "Últimos 30 días: ${formatHoursDone(recentAreaMinutes(j.logs, area, j.today))}",
        expanded = expanded,
    )
}
