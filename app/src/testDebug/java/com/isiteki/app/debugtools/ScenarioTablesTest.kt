package com.isiteki.app.debugtools

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.data.local.IsitekiDatabase
import java.io.File
import org.junit.Test

/** Cargar un escenario vacía todas las tablas del esquema vigente, también las nuevas (Codex 8.2, hallazgo 8). */
class ScenarioTablesTest {

    @Test
    fun `la limpieza de escenarios cubre cada tabla del esquema exportado`() {
        val schema = File("schemas/com.isiteki.app.data.local.IsitekiDatabase/${IsitekiDatabase.VERSION}.json").readText()
        val tables = Regex("\"tableName\":\\s*\"([a-z_]+)\"").findAll(schema).map { it.groupValues[1] }.toSet()
        assertThat(tables).contains("life_marks")
        assertThat(SCENARIO_TABLES.toSet()).isEqualTo(tables)
        assertThat(SCENARIO_TABLES).containsNoDuplicates()
    }
}
