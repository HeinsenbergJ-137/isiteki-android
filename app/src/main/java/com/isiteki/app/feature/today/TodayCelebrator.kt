package com.isiteki.app.feature.today

import com.isiteki.app.domain.repository.JournalRepository
import com.isiteki.app.domain.repository.LocalSettings
import com.isiteki.app.domain.repository.SettingsRepository
import com.isiteki.app.domain.repository.SoundPlayer
import com.isiteki.app.domain.rules.celebrationFor
import com.isiteki.app.domain.rules.celebrationLine
import com.isiteki.app.domain.rules.dayCompletion
import com.isiteki.app.domain.rules.isFirstOfDay
import com.isiteki.app.domain.rules.isLateMark
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.datetime.LocalDate

/**
 * Celebración de una marca de Hoy (D-030): la de un toque en una fila y la de `HECHO` en el enfoque
 * (D-032). Recuerda los días ya celebrados en esta sesión de la pantalla.
 *
 * @param settings ajustes vistos en el último estado de la pantalla.
 */
internal class TodayCelebrator(
    private val journal: JournalRepository,
    private val settingsRepository: SettingsRepository,
    private val sounds: SoundPlayer,
    private val transient: MutableStateFlow<Transient>,
    private val settings: () -> LocalSettings,
) {
    private var seq = 0L

    /** Días ya celebrados en esta sesión (completo y «DÍA QUE CUENTA»): se reclaman antes de mostrar nada. */
    private val celebratedDays = mutableSetOf<LocalDate>()
    private val countedDays = mutableSetOf<LocalDate>()

    /**
     * Celebra a partir del estado ya escrito, no del que había al tocar: los minutos y el área son
     * los congelados en el registro, y el día completo sale aunque las dos últimas filas se marquen
     * tan seguidas que ninguna viera la otra. El tamaño lo decide el dominio ([celebrationFor], D-030).
     */
    suspend fun celebrate(habitId: String, date: LocalDate, fromYesterdayTab: Boolean) {
        val after = journal.observe().first()
        val log = after.logs.firstOrNull { it.habitId == habitId && it.localDate == date } ?: return
        val prefs = settings()
        val c = celebrationFor(
            late = isLateMark(date, after.today, fromYesterdayTab),
            firstOfDay = isFirstOfDay(after.logs, date) && date !in countedDays,
            completesDay = dayCompletion(after.habits, after.logs, date).isFull &&
                prefs.fullDayCelebratedOn != date &&
                date !in celebratedDays,
            soundOn = prefs.soundsEnabled && sounds.isRingerAudible(),
        )
        // Se reclaman antes de suspender: dos toques seguidos, una sola celebración por día.
        if (c.dayCounts) countedDays.add(date)
        if (c.fullDay) celebratedDays.add(date)
        c.sound?.let(sounds::play)
        val line = celebrationLine(c, after.habits.firstOrNull { it.habit.id == habitId }, after.logs, date)
        transient.value = transient.value.withCelebration(c, log, ++seq, line)
        if (c.fullDay) settingsRepository.markFullDayCelebrated(date)
    }
}
