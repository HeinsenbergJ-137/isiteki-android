package com.isiteki.app

import com.google.common.truth.Truth.assertWithMessage
import java.io.File
import org.junit.Test

/**
 * Los enlaces de las auditorías se abren en GitHub (D-038): nunca una ruta absoluta de un ordenador
 * (`C:/Users/...`), que solo funciona en ese ordenador. Se ejecuta desde el módulo `app`.
 */
class DocsLinksTest {
    private val audit = File("../docs/audit")

    @Test
    fun `los enlaces de docs audit no usan rutas absolutas locales`() {
        assertWithMessage("El test debe ejecutarse desde el módulo app").that(audit.isDirectory).isTrue()
        val absolute = Regex("""\]\(<?(?:file:/+)?[A-Za-z]:[/\\]""")
        val hits = audit.walkTopDown().filter { it.extension == "md" }.flatMap { file ->
            file.readLines().mapIndexedNotNull { i, line -> if (absolute.containsMatchIn(line)) "${file.name}:${i + 1}" else null }
        }.toList()
        assertWithMessage("Enlaces con ruta absoluta local").that(hits).isEmpty()
    }
}
