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

    @Test
    fun `el kit de ui no depende de data ni de features`() = assertNone(
        sources("ui"),
        Regex("""^import com\.isiteki\.app\.(data|feature|domain\.repository)\b"""),
        "ui (kit visual) no puede importar data, feature ni domain.repository",
    )

    @Test
    fun `las features no importan data ni otras features`() {
        val features = File(root, "feature").listFiles { f -> f.isDirectory }.orEmpty()
        assertWithMessage("Debe haber features en feature/").that(features).isNotEmpty()
        features.forEach { dir ->
            assertNone(
                dir.walkTopDown().filter { it.extension == "kt" },
                Regex("""^import com\.isiteki\.app\.(data\.|feature\.(?!${dir.name}\.))"""),
                "feature/${dir.name} no puede importar data ni otras features: se enlazan por Routes",
            )
        }
    }

    @Test
    fun `solo XFeature usa el contenedor de dependencias`() = assertNone(
        sources("feature").filterNot { it.name.endsWith("Feature.kt") },
        Regex("""^import com\.isiteki\.app\.(AppContainer|IsitekiApp|container)$"""),
        "Solo XFeature.kt puede usar AppContainer; los ViewModels reciben interfaces de domain",
    )

    @Test
    fun `formas redondas y colores literales solo en ui theme`() = assertNone(
        root.walkTopDown().filter { it.extension == "kt" && !it.invariantSeparatorsPath.contains("/ui/theme/") },
        Regex("""Color\(0x|RoundedCornerShape|CircleShape|drawCircle|drawArc|drawOval"""),
        "Fuera de ui/theme: colores solo de IsitekiColors y formas rectas (AGENTS.md, ARCHITECTURE.md §6.6)",
    )

    @Test
    fun `cada feature tiene su XFeature registrado en Features`() {
        val registry = File(root, "Features.kt").readText()
        File(root, "feature").listFiles { f -> f.isDirectory }.orEmpty().forEach { dir ->
            val featureFiles = dir.listFiles { f -> f.name.endsWith("Feature.kt") }.orEmpty()
            assertWithMessage("feature/${dir.name} debe tener un único XFeature.kt").that(featureFiles).hasLength(1)
            val name = featureFiles.single().nameWithoutExtension
            assertWithMessage("$name debe estar en Features.kt").that(registry).containsMatch("""\b$name\b""")
        }
    }

    /**
     * ktlint no avisa de los imports sin usar (O-003). Un import cuenta como usado si su nombre simple
     * (o su alias) aparece como palabra en el resto del archivo. Se salvan los que se usan sin
     * nombrarse: delegados `by` y operadores.
     */
    @Test
    fun `ningun import sin usar`() {
        val sourceSets = File("src").listFiles { f -> f.isDirectory }.orEmpty()
        assertWithMessage("Debe haber source sets en src/ (el test corre desde el módulo app)")
            .that(sourceSets.map { it.name }).containsAtLeast("main", "test")
        val files = sourceSets.asSequence().flatMap { it.walkTopDown().filter { f -> f.extension == "kt" } }.toList()
        assertWithMessage("Debe haber archivos .kt en src/main").that(files.filter { "main" in it.path }).isNotEmpty()
        val hits = files
            .asSequence()
            .flatMap { file -> unusedImports(file).map { "${file.path}: $it" } }
            .toList()
        assertWithMessage("Imports sin usar: bórralos").that(hits).isEmpty()
    }

    private fun unusedImports(file: File): List<String> {
        val lines = file.readLines()
        val imports = lines.filter { it.startsWith("import ") }
        val body = lines.filterNot { it.startsWith("import ") || it.startsWith("package ") }.joinToString("\n")
        return imports.mapNotNull { line ->
            val target = line.removePrefix("import ").trim()
            if (target.endsWith(".*")) return@mapNotNull null
            val name = target.substringAfter(" as ", target.substringAfterLast('.')).trim().removeSurrounding("`")
            if (name in usedWithoutName || name.matches(Regex("component\\d+"))) return@mapNotNull null
            if (Regex("""\b${Regex.escape(name)}\b""").containsMatchIn(body)) null else line.trim()
        }
    }

    private val usedWithoutName = setOf(
        "getValue", "setValue", "provideDelegate",
        "plus", "minus", "times", "div", "rem", "unaryMinus", "unaryPlus", "not", "inc", "dec",
        "plusAssign", "minusAssign", "timesAssign", "divAssign", "remAssign",
        "get", "set", "invoke", "contains", "compareTo", "rangeTo", "rangeUntil", "iterator", "next", "hasNext",
    )

    @Test
    fun `nadie pide la exencion directa de bateria`() = assertNone(
        root.walkTopDown().filter { it.extension == "kt" } + sequenceOf(File("src/main/AndroidManifest.xml")),
        Regex("""ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS|permission\.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS"""),
        "Play restringe la exención directa: se abre la lista general de batería (O-001, D-038)",
    )
}
