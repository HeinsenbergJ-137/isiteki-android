package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.testing.dec
import kotlinx.datetime.Month
import org.junit.Test

class MonthRulesTest {

    @Test
    fun `dias del mes incluidos febrero bisiesto`() {
        assertThat(daysOfMonth(2026, Month.DECEMBER)).hasSize(31)
        assertThat(daysOfMonth(2027, Month.FEBRUARY)).hasSize(28)
        assertThat(daysOfMonth(2028, Month.FEBRUARY)).hasSize(29)
        assertThat(daysOfMonth(2026, Month.DECEMBER).first()).isEqualTo(dec(1))
    }
}
