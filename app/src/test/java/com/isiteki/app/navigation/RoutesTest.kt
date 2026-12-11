package com.isiteki.app.navigation

import com.google.common.truth.Truth.assertThat
import kotlinx.datetime.YearMonth
import org.junit.Test

// Rutas con argumentos de la Fase 6 (D-031).
class RoutesTest {

    @Test
    fun `la fila Habitos de Ajustes abre la pestana Mes bajando a Habitos del mes`() {
        assertThat(Routes.month(Routes.MONTH_FOCUS_HABITS)).isEqualTo("month?focus=habits")
        assertThat(Routes.monthHabits()).isEqualTo("month?focus=habits") // Hoy y Ajustes abren HÁBITOS
        // La pestaña MES se reconoce por la base de la ruta, sin el argumento opcional.
        assertThat(Routes.MONTH_PATTERN.substringBefore('?')).isEqualTo(Routes.MONTH)
    }

    @Test
    fun `Prepara el mes lleva el mes en ISO y se lee igual`() {
        val route = Routes.prepareMonth(YearMonth(2027, 1))
        assertThat(route).isEqualTo("prepare/2027-01")
        assertThat(YearMonth.parse(route.substringAfter('/'))).isEqualTo(YearMonth(2027, 1))
    }

    @Test
    fun `el resultado de HECHO en el enfoque lleva habito y dia y se lee igual`() {
        val value = Routes.focusDone("abc-1", kotlinx.datetime.LocalDate(2026, 12, 9))
        assertThat(Routes.parseFocusDone(value)).isEqualTo("abc-1" to kotlinx.datetime.LocalDate(2026, 12, 9))
        assertThat(Routes.parseFocusDone("sin-dia")).isNull()
        assertThat(Routes.parseFocusDone("|2026-12-09")).isNull()
    }

    @Test
    fun `Personaje abre la frase de un area en Ajustes y se lee igual`() {
        val route = Routes.settingsFuture(com.isiteki.app.domain.model.Area.BODY)
        assertThat(route).isEqualTo("settings?focus=future:BODY")
        assertThat(Routes.futureAreaOf(route.substringAfter("focus="))).isEqualTo(com.isiteki.app.domain.model.Area.BODY)
        assertThat(Routes.futureAreaOf(Routes.SETTINGS_FOCUS_FUTURE)).isNull()
        assertThat(Routes.futureAreaOf(null)).isNull()
    }
}
