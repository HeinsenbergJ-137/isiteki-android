package com.isiteki.app

import com.google.common.truth.Truth.assertWithMessage
import java.io.File
import org.junit.Test

/**
 * Reglas de dependencias entre capas (docs/ARCHITECTURE.md §3.1 y §7.4).
 *
 * Recorre `src/main/java` como texto y falla con el archivo y la línea culpables.
 */
class ArchitectureTest {
    private val root = File("src/main/java/com/isiteki/app")

    private fun sources(dir: String): Sequence<File> = File(root, dir).walkTopDown().filter { it.extension == "kt" }

    private fun assertNone(files: Sequence<File>, forbidden: Regex, rule: String) {
        val hits = files
            .flatMap { file ->
                file.readLines().mapIndexedNotNull { i, line ->
                    if (forbidden.containsMatchIn(line)) "${file.path}:${i + 1}: ${line.trim()}" else null
                }
            }.toList()
        assertWithMessage(rule).that(hits).isEmpty()
    }

    @Test
    fun `el arbol de fuentes existe`() {
        assertWithMessage("El test debe ejecutarse desde el módulo app").that(File(root, "domain").isDirectory).isTrue()
    }

    @Test
    fun `domain no depende de android ni de otras capas`() = assertNone(
        sources("domain"),
        Regex("""^import (android|androidx|com\.isiteki\.app\.(data|ui|feature|navigation))"""),
        "domain solo puede importar Kotlin, kotlinx.datetime, Flow y java.*",
    )

    @Test
    fun `data no depende de la presentacion`() = assertNone(
        sources("data"),
        Regex("""^import com\.isiteki\.app\.(ui|feature|navigation)\b"""),
        "data no puede importar ui, feature ni navigation",
    )

    @Test
    fun `solo data time lee el reloj`() = assertNone(
        root.walkTopDown().filter { it.extension == "kt" && !it.invariantSeparatorsPath.contains("/data/time/") },
        Regex("""Clock\.System|System\.currentTimeMillis|\.now\(\)"""),
        "Solo DateProvider (data/time) lee la hora",
    )
}
