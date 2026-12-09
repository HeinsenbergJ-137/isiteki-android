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
}
