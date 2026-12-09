package com.isiteki.app.ui

import com.google.common.truth.Truth.assertThat
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import org.junit.Test

class FormatTest {

    @Test
    fun `textos de Mes`() {
        assertThat(monthName(Month.JANUARY)).isEqualTo("Enero")
        assertThat(dayLetter(DayOfWeek.WEDNESDAY)).isEqualTo("X")
        assertThat(dayLetter(DayOfWeek.SUNDAY)).isEqualTo("D")
        assertThat(formatPendingFrom(LocalDate(2027, 1, 1))).isEqualTo("desde el 1 ENE")
        assertThat(formatTenths(338)).isEqualTo("33,8")
        assertThat(formatTenths(1000)).isEqualTo("100,0")
        assertThat(formatTenths(5)).isEqualTo("0,5")
    }

    @Test
    fun `cuenta atras del enfoque`() {
        assertThat(formatCountdown(45 * 60_000L)).isEqualTo("45:00")
        assertThat(formatCountdown(24 * 60_000L + 13_000)).isEqualTo("24:13")
        // Los segundos redondean hacia arriba: 00:00 solo al cumplirse.
        assertThat(formatCountdown(1)).isEqualTo("00:01")
        assertThat(formatCountdown(0)).isEqualTo("00:00")
        assertThat(formatCountdown(-5)).isEqualTo("00:00")
        assertThat(formatCountdown(65 * 60_000L)).isEqualTo("1:05:00")
    }

    @Test
    fun `hora local de un instante`() {
        // 1_800_000_000_000 ms = 2027-01-15T08:00:00Z.
        assertThat(formatClock(1_800_000_000_000L, kotlinx.datetime.TimeZone.UTC)).isEqualTo("08:00")
        assertThat(formatClock(1_800_000_000_000L, kotlinx.datetime.TimeZone.of("Europe/Madrid"))).isEqualTo("09:00")
    }
}
