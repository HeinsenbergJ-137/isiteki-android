# Isiteki: contexto para agentes de IA

## Qué es

Isiteki es una app Android nativa de hábitos con estética de videojuego futurista, en blanco y negro, estilo Black Mirror. Un **personaje humanoide sube de nivel solo con progreso real**: cuando el usuario cumple sus misiones (hábitos) del mundo real. Está pensada para **2 personas**, que más adelante competirán en un **duelo semanal**.

## Estilo visual

- **Colores** (`ui/theme/Color.kt`): `Black #000000` (fondo), `Surface #0A0A0A`, `Line #1F1F1F`, `Muted #6B6B6B`, `Secondary #A3A3A3`, `White #FFFFFF`, `Glow` = blanco al 60 %. **Nada de colores**: el único acento es el brillo blanco.
- `darkColorScheme` personalizado y fijo: sin color dinámico ni modo claro. Barras del sistema negras con iconos claros.
- **Tipografía** (`res/font`, licencia OFL en `licenses/`): títulos en **Space Grotesk** (Medium/Bold); números, XP, rachas y etiquetas de sistema en **JetBrains Mono** (Regular/Bold).
- **Formas rectas** (radio 0 a 2 dp), bordes de 1 dp en `Line`, espaciado en múltiplos de 4 dp (`Spacing`).
- Las pantallas llevan título en Space Grotesk, la etiqueta `// SISTEMA ISITEKI v0.1` en mono gris y una línea fina (`ui/components/ScreenHeader.kt`).

## Reglas de dominio (`domain/rules/XpRules.kt`)

- Modelos (`domain/model/Models.kt`): `Area` (`TIME` "Tiempo", `HEALTH` "Salud", `STUDY_WORK` "Estudio y trabajo", `HOBBIES` "Hobbies"), `Difficulty` (`EASY`, `MEDIUM`, `HARD`), `Mission`, `Completion`, `Profile`.
- **XP por misión**: fácil 10, media 20, difícil 30.
- **Niveles**: se empieza en el nivel 1; pasar del nivel n al n+1 cuesta `100 * n` XP. `levelFromXp(totalXp)` devuelve `LevelInfo(level, xpIntoLevel, xpForNext)`. Hay nivel global y nivel por área, con la misma fórmula.
- **Racha**: un día cuenta si se completa **al menos 1 misión**. Hay **1 escudo por semana** (lunes a domingo) que salva automáticamente un día fallado si hay racha activa (el día salvado no suma, pero no rompe). Los días sin misiones programadas son neutros. El día de hoy, mientras no termine, no rompe la racha. `computeStreak(completionDates, today)` devuelve `StreakInfo(current, best, shieldUsedThisWeek)`.

## Stack

- Kotlin + Jetpack Compose (Material 3), un solo módulo `app`, Gradle Kotlin DSL y version catalog (`gradle/libs.versions.toml`).
- AGP 9 con Kotlin integrado (no se aplica `org.jetbrains.kotlin.android`).
- Room (con KSP) para misiones y registros; DataStore Preferences para perfil y ajustes; WorkManager para notificaciones locales; `kotlinx-coroutines`, `kotlinx-datetime`.
- Sin framework de DI: `AppContainer` en `IsitekiApp`.
- Más adelante: **Supabase** con `supabase-kt`.
- Tests: JUnit 4, `kotlinx-coroutines-test`, Truth.

## Comandos (Windows, PowerShell)

```powershell
.\gradlew.bat assembleDebug   # compilar APK debug
.\gradlew.bat test            # tests unitarios
.\gradlew.bat installDebug    # instalar en el móvil conectado por USB
```

## Reglas de trabajo

- La lógica de negocio vive en `domain`, como funciones puras y **con tests**.
- La UI no contiene lógica de negocio: solo muestra estado y envía eventos.
- **Sin recompensas aleatorias ni dopamina fácil**: el personaje solo progresa con progreso real.
- Respetar el estilo visual: nada de colores, nada de esquinas redondeadas.

## Roadmap

- **v0.1 (ahora)**: configuración en 60 s, pantalla Hoy, personaje animado, XP y niveles, racha con escudo, notificaciones locales.
- Después: cuentas con Supabase, duelo semanal entre los 2 usuarios y APK firmado.
- **Backlog**: servidor MCP para que asistentes de IA (Claude, Codex) lean y gestionen misiones y progreso.

## Estado

- **Fase 1 (hecha)**: proyecto base, tema, dominio con tests, pantallas placeholder.
- `res/drawable/referencia_personaje.png` es una silueta provisional; se sustituye por la referencia real con el mismo nombre.
