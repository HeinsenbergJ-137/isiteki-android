package com.isiteki.app.data.repository

import com.isiteki.app.data.local.HabitDao
import com.isiteki.app.data.local.HabitLogDao
import com.isiteki.app.data.local.HabitScheduleDao
import com.isiteki.app.data.local.MilestoneDao
import com.isiteki.app.data.local.MilestoneEntity
import com.isiteki.app.data.local.MilestoneSeedEntity
import com.isiteki.app.data.local.MorningReviewDao
import com.isiteki.app.data.local.ProfileDao
import com.isiteki.app.data.local.toDomain
import com.isiteki.app.domain.rules.achievedMilestones
import com.isiteki.app.domain.rules.computeProgress
import com.isiteki.app.domain.rules.milestonesToStore
import com.isiteki.app.domain.time.DateProvider

// Hitos calculados y guardados con una sola generación de datos (D-034). Las reglas las decide
// `domain` (`achievedMilestones`, `milestonesToStore`); aquí solo se leen y se escriben filas.

/**
 * Libro de hitos. [update] **debe llamarse dentro de una transacción**: la del repositorio que escribe
 * progreso (antes y después de escribir) o la de `RoomMilestoneRepository.evaluate`. Así:
 * - el perfil, los hábitos, los registros y las revisiones son del mismo instante (un escenario o un
 *   reinicio a mitad no mezcla el perfil nuevo con registros viejos);
 * - la siembra (hitos celebrados + `milestone_seeds`) se escribe entera o no se escribe, y siempre
 *   antes del primer registro que la transacción aplique: un hito real nunca queda silenciado;
 * - lo que sale nuevo después de escribir es lo que cruzó esa operación (dos niveles de golpe).
 */
class MilestoneLedger(
    private val profileDao: ProfileDao,
    private val habitDao: HabitDao,
    private val scheduleDao: HabitScheduleDao,
    private val logDao: HabitLogDao,
    private val reviewDao: MorningReviewDao,
    private val milestoneDao: MilestoneDao,
    private val dates: DateProvider,
) {
    suspend fun update() {
        val profile = profileDao.get() ?: return
        val today = dates.currentDate()
        val habits = combineHabits(habitDao.getAll(), scheduleDao.getAll())
        val logs = logDao.getActive().map { it.toDomain() }
        val reviews = reviewDao.getAll().map { it.toDomain() }
        val achieved = achievedMilestones(logs, computeProgress(habits, logs, reviews, today).streak, today)
        val seeded = milestoneDao.isSeeded(profile.id)
        val rows = milestonesToStore(achieved, milestoneDao.getAll().map { it.toDomain() }, firstTime = !seeded)
        if (rows.isNotEmpty()) milestoneDao.upsert(rows.map(MilestoneEntity::of))
        if (!seeded) milestoneDao.markSeeded(MilestoneSeedEntity(profile.id))
    }
}
