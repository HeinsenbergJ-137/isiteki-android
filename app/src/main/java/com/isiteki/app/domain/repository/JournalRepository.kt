package com.isiteki.app.domain.repository

import com.isiteki.app.domain.model.DayNote
import com.isiteki.app.domain.model.HabitLog
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.model.MorningReview
import com.isiteki.app.domain.model.Profile
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalDate

// Contrato de datos. La UI y los ViewModels dependen de esta interfaz, nunca de Room.

/**
 * Todo el progreso del usuario en un único valor: lo que necesitan Hoy, Mes y Personaje para
 * calcular horas, niveles, racha y cuadrícula con `domain/rules`. Se carga todo el historial en
 * memoria: aceptado para 2 usuarios (unas 2 000 filas por año, ARCHITECTURE.md §3.4).
 *
 * @property today día local publicado por `DateProvider.today`.
 * @property profile `null` hasta completar el onboarding.
 * @property habits todos los hábitos, archivados incluidos, con su programación.
 * @property logs registros activos (sin tombstones).
 * @property reviews revisiones matutinas confirmadas.
 * @property notes «lo mejor del día» no vacío, por fecha (D-031).
 */
data class Journal(
    val today: LocalDate,
    val profile: Profile?,
    val habits: List<HabitWithSchedules>,
    val logs: List<HabitLog>,
    val reviews: List<MorningReview>,
    val notes: List<DayNote> = emptyList(),
)

/** Lectura común de solo lectura; las escrituras siguen en su repositorio. */
interface JournalRepository {
    /** Emite de nuevo cuando cambia el día o cualquiera de las tablas. */
    fun observe(): Flow<Journal>
}
