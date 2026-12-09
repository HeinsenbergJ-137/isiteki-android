package com.isiteki.app.navigation

import com.google.common.truth.Truth.assertThat
import kotlinx.datetime.YearMonth
import org.junit.Test

// Rutas con argumentos de la Fase 6 (D-031).
class RoutesTest {

    @Test
    fun `la fila Habitos de Ajustes abre la pestana Mes bajando a Habitos del mes`() {
        assertThat(Routes.month(Routes.MONTH_FOCUS_HABITS)).isEqualTo("month?focus=habits")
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
}
