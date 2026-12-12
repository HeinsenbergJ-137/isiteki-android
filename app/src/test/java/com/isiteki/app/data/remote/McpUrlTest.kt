package com.isiteki.app.data.remote

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class McpUrlTest {
    @Test
    fun `la url del asistente solo acepta un secreto bien formado`() {
        val secret = "isk_" + "a".repeat(64)
        assertThat(mcpUrl("https://p.supabase.co/", secret)).isEqualTo("https://p.supabase.co/functions/v1/mcp?key=$secret")
        assertThat(runCatching { mcpUrl("https://p.supabase.co", "isk_corto") }.isFailure).isTrue()
        assertThat(runCatching { mcpUrl("https://p.supabase.co", "isk_" + "A".repeat(64)) }.isFailure).isTrue()
    }
}
