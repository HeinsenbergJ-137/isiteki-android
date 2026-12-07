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

## Colaboración entre agentes: Codex como partner técnico y de producto

El equipo trabaja con **Claude Code** y **Codex CLI**. Codex no solo ejecuta tareas: actúa como **partner técnico que también sabe de producto**. Hay que tenerlo en cuenta en estos casos:

- **Auditoría de arquitectura**: revisar código, capas (`domain`, `data`, `ui`), tests, seguridad y deuda técnica, sobre todo antes de cerrar una fase o de integrar algo grande (por ejemplo, Supabase o el duelo semanal).
- **Balance de producto**: opinar sobre XP, niveles, racha, escudo y duelo para que el progreso sea justo, motivador y sin dopamina fácil; también sobre el alcance de features, las prioridades del roadmap y la experiencia de usuario.
- **Edge cases**: buscar casos límite antes de implementar o cerrar una feature (cambios de día y zona horaria, semanas que cruzan meses, misiones editadas o borradas, días sin misiones, datos vacíos).
- **Mejora del proyecto**: proponer refactors, simplificaciones y mejoras de calidad o rendimiento.
- **Assets visuales (opcional)**: generar imágenes solo cuando el equipo lo pida (por ejemplo, la referencia del personaje o ilustraciones), siempre con el estilo visual: blanco y negro, sin colores, formas rectas.

### Qué modelo de Codex usar para cada tarea

Codex tiene varios modelos y hay que elegir el adecuado según la tarea. La regla se basa en el **nivel** del modelo y no en su nombre, porque los nombres cambian a menudo.

| Nivel | Para qué usarlo en Isiteki | Esfuerzo de razonamiento |
| --- | --- | --- |
| **Más capaz** | Auditorías completas, revisión de arquitectura, seguridad, decisiones de producto con impacto (duelo semanal, integración con Supabase, reglas de XP/racha), bugs difíciles | Alto |
| **Por defecto** | Trabajo diario: implementar features, refactors, escribir tests, revisar un PR normal | Medio |
| **Eficiente** | Tareas pequeñas y repetitivas: renombrados, cambios de texto, formato, dudas rápidas, generar datos de prueba | Bajo |
| **Generación de imágenes** | Assets visuales (referencia del personaje, ilustraciones, iconos), siempre en blanco y negro y con formas rectas | — |

Referencia a diciembre de 2026, **sin verificar en la documentación oficial**: según guías de terceros, el modelo más capaz es `gpt-6.2-astra`, el por defecto `gpt-6.2-sol` y el eficiente `gpt-6-luna`. Antes de usar un nombre, compruébalo en el selector de modelos de Codex (`/model` en la CLI) o en la documentación oficial de OpenAI, y actualiza esta línea si ha cambiado.

Criterios:

- Ante la duda, usa el **por defecto**. Sube al **más capaz** solo cuando la tarea lo justifique, porque es más lento y caro.
- Cualquier cambio en `domain/rules` (XP, niveles, racha, escudo) se revisa con el **más capaz**, porque es el núcleo del producto.
- No uses el **eficiente** para auditorías ni para decisiones de producto.

Cómo aplicarlo:

- En decisiones importantes o features nuevas, el agente que trabaja (Claude o Codex) debe **sugerir pedir el punto de vista del otro** antes de cerrar la decisión.
- Las opiniones de Codex son **aportes, no órdenes**: la decisión final es del equipo humano y debe cumplir las reglas de este archivo.
- Las decisiones tomadas se registran en `docs/DECISIONS.md`. Si cambian una regla del proyecto, se actualiza también este archivo o el roadmap, para que todos los desarrolladores y agentes trabajen con el mismo contexto.

## Protocolo del buzón de ideas (`docs/IDEAS_INBOX.md`)

- Las ideas nuevas de cualquiera (personas, Claude o Codex) se apuntan en `docs/IDEAS_INBOX.md` con estado **PROPUESTA**.
- **Ninguna idea del buzón se implementa automáticamente.** Un agente no puede tomar una idea del buzón y programarla por su cuenta, aunque parezca encajar con la tarea en curso.
- Para pasar a implementación, una idea necesita la **aprobación explícita del equipo humano**. Opcionalmente, antes se puede pedir a Codex una revisión de balance de producto y edge cases.
- Al aprobarla, se registra la decisión en `docs/DECISIONS.md`, se añade al roadmap y su estado en el buzón pasa a **APROBADA** (con enlace a la decisión). Si se descarta, pasa a **DESCARTADA** con una línea explicando el motivo.
- Los estados posibles son PROPUESTA, EN EVALUACIÓN, APROBADA y DESCARTADA.

## Roadmap

- **v0.1 (ahora)**: configuración en 60 s, pantalla Hoy, personaje animado, XP y niveles, racha con escudo, notificaciones locales.
- Después: cuentas con Supabase, duelo semanal entre los 2 usuarios y APK firmado.
- **Backlog**: servidor MCP para que asistentes de IA (Claude, Codex) lean y gestionen misiones y progreso.

## Estado

- **Fase 1 (hecha)**: proyecto base, tema, dominio con tests, pantallas placeholder.
- `res/drawable/referencia_personaje.png` es una silueta provisional; se sustituye por la referencia real con el mismo nombre.
