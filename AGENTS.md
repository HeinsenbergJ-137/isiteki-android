# Isiteki: contexto para agentes de IA

## Qué es

Isiteki es una app Android nativa de hábitos con estética de videojuego futurista, en blanco y negro, estilo Black Mirror. Un **personaje humanoide sube de nivel solo con progreso real**: cuando el usuario cumple sus misiones (hábitos) del mundo real. Está pensada para **2 personas**, que más adelante competirán en un **duelo semanal**.

## Estilo visual

- **Colores** (`ui/theme/Color.kt`): `Black #000000` (fondo), `Surface #0A0A0A`, `Line #1F1F1F`, `Muted #6B6B6B`, `Secondary #A3A3A3`, `White #FFFFFF`, `Glow` = blanco al 60 %. **Nada de colores**: el único acento es el brillo blanco.
- `darkColorScheme` personalizado y fijo: sin color dinámico ni modo claro. Barras del sistema negras con iconos claros.
- **Tipografía** (`res/font`, licencia OFL en `licenses/`): títulos en **Space Grotesk** (Medium/Bold); números, horas, rachas y etiquetas de sistema en **JetBrains Mono** (Regular/Bold).
- **Formas rectas** (radio 0 a 2 dp), bordes de 1 dp en `Line`, espaciado en múltiplos de 4 dp (`Spacing`).
- Las pantallas llevan título en Space Grotesk, la etiqueta `// SISTEMA ISITEKI v0.1` en mono gris y una línea fina (`ui/components/ScreenHeader.kt`).
- Ventanas de sistema: SystemWindow y SystemNotice; los mensajes del sistema van entre corchetes y en mono.

## Reglas de dominio (`domain/rules/`)

Decisiones de referencia: `docs/DECISIONS.md` (D-001 a D-048). La especificación de cada fase del rediseño es el prompt que el equipo humano pega en la sesión, no un archivo del repo (D-018); lo decidido en cada fase queda en `docs/DECISIONS.md`.

- Modelos (`domain/model/Models.kt`): `Area` (`MIND` "Mente", `BODY` "Cuerpo", `CAREER` "Profesión", `FAMILY` "Familia"), `HabitType` (`NON_NEGOTIABLE` "Cumplir siempre", `ASPIRATIONAL` "Me gustaría", `AVOID` "Evitar"), `Habit` (con `minutes`, `startTime` opcional y un cambio pendiente opcional, `PendingHabitChange`: solo los campos preparados en «Prepara el mes» y desde qué día valen, en columnas `pending_*` de `habits`; D-031), `DayPlan` (cambios de un hábito solo para un día: hora, sin hora, minutos y quitado de hoy; D-028), `Cadence` (`Days` o `TimesPerWeek` de 1 a 6), `HabitSchedule`, `HabitLog`, `MorningReview` (con `mood` 1 a 5, obligatorio al confirmar y privado como el sueño; D-035), `Milestone` (hito `tipo|valor|área` con `achieved_on` y `celebrated`, tabla local `milestones` sin sync, y la marca de siembra por perfil en la tabla local `milestone_seeds`; D-034), `Profile` (con `birthDate` opcional y `lifeHorizonYears`, 80 por defecto; sin nacimiento, Mes > VIDA pide la fecha), `FutureSelf` (frase y meta en horas por área, en la tabla local `future_self`, sin sync: nunca se sube), `MonthPlan` (mantra ≤ 40, hasta 3 objetivos ≤ 60 que no dan horas ni tocan racha ni semana, `preparedAt`, la reflexión `MonthReflection` del mes, Foco, Energía y Avance de 1 a 10 o vacíos, y el hábito protagonista `leadHabitId`; tabla local `month_plans`, sin sync; D-031, D-039), `DayNote` («Lo mejor del día» ≤ 80; tabla local `day_notes`, sin sync; D-031), `LifeMark` (fecha marcada en VIDA con etiqueta de 1 a 30, como mucho 100 por perfil; tabla local `life_marks`, sin sync, borrar deja la etiqueta vacía; D-039) y `Task` (`domain/model/Task.kt`: tarea suelta con `dueDate` y `dueTime` opcionales y `completedOn`; tabla `tasks`, **sincronizable**, con tombstone; D-041).
- **Tiempo invertido, no XP** (D-015, `TimeRules.kt`): cada hábito vale sus minutos (5 a 240, en pasos de 5). Los minutos y el área se congelan en cada registro: cambiar el valor de un hábito no toca el pasado. Los registros con fecha futura no suman hasta su día (D-011). **La revisión matutina no da horas.**
- **Niveles**: área `2,5 h · L · (L − 1)` (nivel 2 = 5 h, 3 = 15 h, 4 = 30 h…); global `10 h · L · (L − 1)`. Desde 1.000 h un área es **DOMINIO**. **Rangos por área** (`RankRules.kt`, D-039): E (niveles 1 a 3), D (4 a 6, desde 30 h), C (7 a 9, 105 h), B (10 a 13, 225 h), A (14 a 17, 455 h) y S (18 en adelante, 765 h); DOMINIO manda sobre la letra. Personaje muestra `NV 07 · C` o solo `DOMINIO`; un rango no es un hito ni se celebra. Las horas hechas se redondean hacia abajo y las que faltan hacia arriba (enteras desde 10 h, con un decimal por debajo).
- **Semana** (`WeekRules.kt`): cuenta si llega al **70 %** (días fijos programados más objetivos semanales, cada semanal topado en su objetivo). Estados: contada, no contada, sin registro, antes de la app, actual y futura.
- **Semana parcial** (D-020, `weeklyTarget`): un hábito «N veces por semana» exige `⌈N × d / 7⌉`, con `d` los días de la semana en que existía, sin archivar y con versión semanal (d = 0: no cuenta). Las marcas de más suman minutos, no %. Hoy muestra el objetivo exigible y `· semana parcial` si es menor que N.
- **Reloj de vida** (`LifeClock.kt`): 52 semanas por año (80 años = 4.160); la semana 1 es la que contiene el nacimiento y sube cada lunes. Se ve en **Mes > VIDA** (D-031: 52 columnas × horizonte en un solo `Canvas`, `lifeWeeks`); ya no sale en Hoy ni en Personaje.
- **Programación versionada** (`ScheduleRules.kt`): la cadencia vive en versiones con `effectiveFrom`; editar o archivar nunca reescribe el pasado.
- **Cambios por fecha** (`PendingRules.kt`, D-031): un cambio preparado nunca reescribe la fila al arrancar; `habitOn(habit, date)` da nombre, área, tipo, minutos y hora vigentes ese día, y lo usa todo lo que depende de un día (registro, avisos, plan, Hoy, revisión y Mes).
- **Plan del mes** (`MonthPlanRules.kt`, `MonthPrepRules.kt`, D-031): Mes ofrece `PREPARA ENERO ›` del día 25 al 7 si el mes objetivo no está preparado (nunca es obligatorio). Preparar el mes siguiente hace que todo valga el día 1 (altas, `FUERA` = archivo, días = versión nueva y el resto pendiente); preparar el mes en curso vale desde hoy. `LISTO` es una transacción que revalida con el hoy vigente, es idempotente en un reintento y rechaza un formulario caducado (`STALE`). Mes es el **único sitio** donde se crean, editan, archivan y reordenan hábitos.
- **Mes de un vistazo** (D-040, sustituye la disposición de D-031, no sus reglas): pestañas SEMANA (se abre aquí) · MES · HÁBITOS · VIDA. Solo lectura y funciones puras: `MonthSummaryRules.kt` (calor del día, semanas S1…S5, resumen de 3 cifras, horas por área y nivel más cercano, tarjetas de hábito), `WeekOverviewRules.kt` (la semana y sus compromisos) y `MonthInsightRules.kt` (línea del sistema, frase de sueño con ≥ 10 noches, ≥ 3 por grupo y ≥ 5 puntos, y la comparación con el mes anterior). Una sola hoja del día: marca hoy y ayer abierto con `checkLog`; el resto, solo lectura. La vista de HÁBITOS (tarjetas o cuadrícula) se guarda en DataStore.
- **Cuadrícula de Mes** (`MonthGridRules.kt`, `MonthViewRules.kt`, D-031, sustituye a D-008; hoy en HÁBITOS > CUADRÍCULA, con leyenda numerada y sin columna de sueño): días en filas y hábitos en columnas agrupadas por tipo; celdas `DONE`, `NOT_DUE`, `SKIPPED`, `MISSED` (en blanco, sin X), `PENDING`, `FUTURE` y `AVAILABLE` (un semanal nunca falla); `% este mes` solo sobre los días fijos; el sueño de la noche de D a D+1 se dibuja en D+1.
- **Plan del día** (`PlanRules.kt`, D-028): hora efectiva (la del día o la del hábito; «sin hora» manda), minutos del día de 5 a `min(240, minutos × 2)`, solo hoy y mañana y solo hábitos que tocan. **Quitar de hoy sigue exigido**: no cambia semana ni racha, y registrarlo lo devuelve. El registro congela los minutos del plan del día. Orden de agenda: primero con hora, por hora; después el orden del usuario.
- **Avisos** (`ReminderRules.kt` y `ReminderTimingRules.kt`, D-029): avisos de las próximas 36 h con id estable: a la hora de cada hábito que toca (no quitado ni registrado), la mañana solo si falta la revisión o el plan y la noche solo si hoy no hay nada cumplido y queda un compromiso pendiente (un fijo de hoy sin marcar o un semanal con su objetivo exigible sin cumplir). Ningún aviso para un día ya cerrado por una revisión. Se programan con AlarmManager (puntuales si hay permiso; si no, ventana de 10 min); al sonar, una alarma solo se muestra si coincide con el aviso vigente (instante y modo de datos, tolerancia de 15 min). `+10 MIN` nunca mueve la hora hacia atrás: pasadas las 23:50, `Ya no se puede aplazar hoy.`
- **Hitos y celebración grande** (`MilestoneRules.kt`, D-034): nivel global, nivel de área, racha de 7, 30, 66, 100 y cada 100, y DOMINIO; cada uno **una sola vez en la vida**, en cola de dominio > nivel global > racha > nivel de área. Lo ya alcanzado la primera vez (por perfil) se guarda celebrado sin mostrarse, con la marca en `milestone_seeds` en la misma transacción. **Cada registro y cada revisión** evalúan los hitos dentro de su transacción, antes y después de escribir (`MilestoneLedger`): una sola generación de datos, la siembra antes del primer registro (también el `HECHO` de un aviso o del enfoque) y «dos niveles de golpe» (solo se celebra el mayor) solo si los cruzó la misma operación. Un registro tardío adelanta `achieved_on` sin repetir la celebración. `CheckMilestones` (`domain/usecase`) vuelve a evaluar con cada cambio del progreso (perfil nuevo, día nuevo) y da la cola. Los textos redondean hacia abajo las horas hechas (`formatHoursDone`). Sonido `hito` y vibración de 3 pulsos.
- **Ánimo, tono y modo sereno** (`MoodRules.kt`, `ToneRules.kt`, D-035 a D-037): la revisión no se confirma sin ánimo. Tono DURO, NORMAL o SERENO solo en los avisos y en la línea tras la revisión (nunca en Hoy). Sereno: ánimo 1 o 2 en dos revisiones seguidas, 3 días naturales desde la segunda, renovable; no cambia ninguna regla. Ánimo bajo sostenido: 10 de 14 días, tarjeta una vez por semana; `ENTENDIDO` guarda la semana en el conjunto de semanas descartadas del perfil (`lowMoodDismissed`), así que no vuelve aunque el reloj regrese a ella. El test de tono recorre todas las plantillas y todos los tipos de hito con las palabras prohibidas (`eres`, `nunca`…).
- **Reflexión, protagonista y fechas marcadas** (D-039): la reflexión se escribe en el mes que se cierra y solo al preparar el siguiente (`reflectionMonth`, del 25 a fin de mes), como primer paso opcional de «Prepara el mes» con `SALTAR`; Mes la muestra bajo el mantra (`[FOCO 7 · ENERGÍA 5 · AVANCE 8]`). El protagonista (`LeadHabitRules.kt`) se elige en «Prepara el mes» o en Mes durante el mes en curso; `leadHabitOn` lo resuelve por día con `isActiveOn` (archivado o fuera del mes, vacío esos días); brilla la cabecera de su columna en Mes y su fila en Hoy lleva un borde blanco de 2 dp, sin texto. Las fechas marcadas (`LifeMarkRules.kt`) van del nacimiento a `lifeHorizonEnd` (nunca después de la cuadrícula) y se ven en VIDA como contorno blanco de 1 dp; tocar una semana muestra sus líneas y `MARCAR FECHA`. Nada de esto da horas ni toca racha, semana ni hitos.
- **Tareas e inbox** (`TaskRules.kt`, D-041): una tarea se hace una vez y **no da horas ni toca racha, semana ni hitos**. Estados derivados: `INBOX` (sin fecha), `SCHEDULED`, `OVERDUE` y `DONE`; **nada se mueve solo** (lo no hecho se queda en ATRASADAS). Título de 1 a 80, 200 abiertas como mucho; no se programa en el pasado y una hora necesita fecha. Atajos `HOY · MAÑANA · sábado · lunes` sin repetir fecha (`quickDates`). Completar guarda hoy y conserva la fecha, con vibración corta, el sonido `marca` (reglas de silencio de D-030) y la línea `3 de 5 hoy.`; solo se desmarca el mismo día. Una tarea con hora avisa por el sistema de D-029 (`task|<id>|<día>`) con `HECHO` y `+10 MIN`, revalidados al escribir. Se ven en la pestaña TAREAS (`INBOX · PRÓXIMO`) y en un bloque de Hoy, bajo los hábitos.
- **Alarmas fuertes** (`AlarmRules.kt`, D-042): cada hábito (hoja del hábito en Mes) y cada tarea con hora eligen `AVISO` o `ALARMA`. Una alarma suena con el sonido de alarma del sistema (también en silencio), en bucle como mucho 3 min (`ALARM_RING_MINUTES`), a pantalla completa (`AlarmActivity`, excepción registrada a «nada de popups») y con `setAlarmClock`. La mañana y la noche nunca son alarma. No toca horas, racha ni semana.
- **Cuentas y sincronización** (`SyncRules.kt`, `SyncTasks`, D-044): cuenta de Supabase con código por correo (Ajustes > CUENTA); **solo se sincronizan las tareas**, con RLS por `auth.uid()`, tombstones definitivos y el último que escribe gana; al cambiar, al abrir la app y cada hora. El modo prueba nunca sincroniza. Esquema y prueba de RLS en `supabase/`.
- **Asistente por MCP** (`supabase/functions/mcp`, D-045): servidor MCP propio en una Edge Function con 5 herramientas sobre las tareas (`list_tasks`, `add_task`, `update_task`, `complete_task`, `delete_task`) y las mismas reglas que `TaskRules.kt` (`rules.ts`). Se entra con un enlace secreto (Ajustes > CUENTA > Asistente > `CREAR ENLACE`): la nube guarda solo su sha256 en `mcp_tokens`, un enlace vivo por usuario y `ANULAR` corta el acceso. El usuario sale siempre del secreto. Prueba en `supabase/tests/mcp_tokens_test.sql`.
- **Personaje frente al yo futuro** (`CharacterRules.kt`, D-033): `futureSelfProgress` = Σ `min(horas, meta)` / Σ metas de las áreas con frase; sin frases, `null`.
- **Celebraciones** (`CelebrationRules.kt`, `ToneRules.kt`, D-030): pequeña (`marca`, vibración y `evidenceLine`: `Entrenar · 9 de 11 este mes.`), mediana (primer hábito del día: `dia_cuenta` y «DÍA QUE CUENTA»; todos los de días fijos, quitados incluidos: `dia_completo`, brillo en la racha y `Día completo. +3 h 45 min.`, una vez por día). Sin sonido en silencio, con `Sonidos` apagado o al marcar tarde; desmarcar nunca suena.
- **Ventana de registro** (`ReviewRules.kt`, D-016, D-022): desde Hoy (pestañas **HOY · AYER**) y Mes se marca hoy y ayer mientras siga abierto, siempre que el hábito tocara ese día (días fijos o semanal activo); lo impone el dominio con `checkLog`. Confirmar la revisión matutina cierra ayer (la pestaña AYER queda en solo lectura), y ese cierre manda sobre el reloj local. Lo marcado tarde (en AYER) da una recompensa menor: sin vibración, `Tarde, pero cuenta.` y nunca «DÍA QUE CUENTA». `isLateLog` dice si un registro se creó un día local posterior al suyo.
- **Onboarding** (`OnboardingRules.kt`, `OnboardingDraft.kt`, D-025): 7 pasos con valor por defecto; nombre y fecha obligatorios, mínimo 3 hábitos (más de 6 solo avisa), 4 plantillas ya marcadas. El borrador se guarda en DataStore a cada cambio. Después, el perfil se cambia en Ajustes y los hábitos en Mes.
- **Racha** (`StreakRules.kt`): un día cuenta si tiene **al menos 1 registro** (también de un hábito semanal). Un día abierto y con compromisos sin registros es **pendiente**, no fallado. Hay **1 escudo por semana** (lunes a domingo) que salva un día fallado si hay racha activa, imputado a la **semana del día fallado**. Los días sin compromisos son neutros. El récord no se pierde nunca.

## Stack

- Kotlin + Jetpack Compose (Material 3), un solo módulo `app`, Gradle Kotlin DSL y version catalog (`gradle/libs.versions.toml`).
- AGP 9 con Kotlin integrado (no se aplica `org.jetbrains.kotlin.android`).
- Room (con KSP) para perfil, hábitos, programación, registros y revisiones (preparado para sync, D-001), con **migraciones reales desde 2026-12-08** (D-012, sin excepciones desde D-021: no hay ningún `fallbackToDestructiveMigration`): toda subida de versión exige migración en `data/local/Migrations.kt` + caso en `MigrationTest`; DataStore Preferences solo para ajustes locales; AlarmManager para los avisos locales (D-029, `data/reminders` y `reminders/`); `kotlinx-coroutines`, `kotlinx-datetime`.
- Sin framework de DI: `AppContainer` (`AppContainer.kt`, creado en `IsitekiApp`); cada feature crea sus ViewModels con la `Factory` de su `feature/<x>/XFeature.kt`, registrado en `Features.kt` (navegación en `navigation/`, rutas en `navigation/Routes.kt`).
- **Supabase** (D-044): cliente HTTP propio en `data/remote` (sin `supabase-kt`), esquema en `supabase/migrations`, servidor MCP en `supabase/functions/mcp` (Deno, tests con `deno test`), proyecto en `supabase.properties`.
- Tests: JUnit 4, `kotlinx-coroutines-test`, Truth. Instrumentados (Room real y migraciones) en `app/src/androidTest`, con `.\gradlew.bat connectedDebugAndroidTest "-Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true"` y el móvil conectado: sin esa opción, Gradle desinstala la app al terminar y **borra sus datos**. Antes, copia de la base; después, borrar `databases/migration-test.db*` (lo deja `MigrationTest`) y desinstalar `com.isiteki.app.test`.

## Modo prueba y DEPURACIÓN (D-019)

- Solo en la compilación **debug**: el código vive en `app/src/debug` (en `app/src/release` la fábrica devuelve `null`) y Ajustes muestra la sección DEPURACIÓN solo si existe.
- **Modo prueba**: base `isiteki-prueba.db` y DataStore `isiteki_prefs_prueba`; los datos reales no se leen ni se escriben mientras está activo. Franja fija `MODO PRUEBA · fecha simulada …` (fondo blanco, texto negro: la única inversión de color permitida).
- **Fecha simulada**: desplazamiento de días en `SystemDateProvider`; con la base real lanza un error.
- **Escenarios** (`Scenarios.kt`, con test en `app/src/testDebug`): escriben directamente en Room, solo contra la base de prueba. Un escenario nuevo lleva su test con la racha, el récord, el escudo y el % de semana que promete.
- **Reiniciar mis datos**: el único botón que toca la base real, solo con el modo prueba apagado.
- Por D-004, un día abierto sin registros es pendiente: para ver un fallo cerrado se pasan 2 días (o 1 y se confirma la revisión de ayer).

## Arquitectura

La estructura del código, las capas, las recetas para añadir o quitar una feature y los estándares de código, tests y Git están en **`docs/ARCHITECTURE.md`** (adoptado el 2026-12-08). Es de lectura obligatoria antes de tocar código. Si contradice a este archivo o a `docs/DECISIONS.md`, mandan estos y se corrige aquel.

## Comandos (Windows, PowerShell)

Gradle necesita JDK 17+. Si `java -version` da 1.8, usa la JBR de Android Studio en la sesión:
`$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"`.

```powershell
.\gradlew.bat testDebugUnitTest assembleDebug   # tests + APK (verificación de cada hito)
.\gradlew.bat assembleDebug   # compilar APK debug
.\gradlew.bat test            # tests unitarios
.\gradlew.bat installDebug    # instalar en el móvil conectado por USB
.\gradlew.bat assembleRelease # APK firmado (D-043): necesita keystore.properties en la raíz, fuera de Git
```

## Reglas de trabajo

- La lógica de negocio vive en `domain`, como funciones puras y **con tests**.
- La UI no contiene lógica de negocio: solo muestra estado y envía eventos.
- **Sin recompensas aleatorias ni dopamina fácil**: el personaje solo progresa con progreso real.
- Respetar el estilo visual: nada de colores, nada de esquinas redondeadas.

### Reglas de interfaz

Una acción principal por pantalla; cada pantalla se entiende en 3 segundos sin leer instrucciones; nada de popups que haya que cerrar salvo en hitos grandes; recompensas solo al cumplir algo real, nunca por abrir la app; textos cortos, secos y en segunda persona; tras un fallo nunca culpa, siempre la siguiente acción.

## Colaboración entre agentes: Codex como partner técnico y de producto

El equipo trabaja con **Claude Code** y **Codex CLI**. Codex no solo ejecuta tareas: actúa como **partner técnico que también sabe de producto**. Hay que tenerlo en cuenta en estos casos:

- **Auditoría de arquitectura**: revisar código, capas (`domain`, `data`, `ui`), tests, seguridad y deuda técnica, sobre todo antes de cerrar una fase o de integrar algo grande (por ejemplo, Supabase o el duelo semanal).
- **Balance de producto**: opinar sobre horas, niveles, racha, escudo y duelo para que el progreso sea justo, motivador y sin dopamina fácil; también sobre el alcance de features, las prioridades del roadmap y la experiencia de usuario.
- **Edge cases**: buscar casos límite antes de implementar o cerrar una feature (cambios de día y zona horaria, semanas que cruzan meses, misiones editadas o borradas, días sin misiones, datos vacíos).
- **Mejora del proyecto**: proponer refactors, simplificaciones y mejoras de calidad o rendimiento.
- **Assets visuales (opcional)**: generar imágenes solo cuando el equipo lo pida (por ejemplo, la referencia del personaje o ilustraciones), siempre con el estilo visual: blanco y negro, sin colores, formas rectas.

### Qué modelo de Codex usar para cada tarea

Codex tiene varios modelos y hay que elegir el adecuado según la tarea. La regla se basa en el **nivel** del modelo y no en su nombre, porque los nombres cambian a menudo.

| Nivel | Para qué usarlo en Isiteki | Esfuerzo de razonamiento |
| --- | --- | --- |
| **Más capaz** | Auditorías completas, revisión de arquitectura, seguridad, decisiones de producto con impacto (duelo semanal, integración con Supabase, reglas de horas/racha), bugs difíciles | Alto |
| **Por defecto** | Trabajo diario: implementar features, refactors, escribir tests, revisar un PR normal | Medio |
| **Eficiente** | Tareas pequeñas y repetitivas: renombrados, cambios de texto, formato, dudas rápidas, generar datos de prueba | Bajo |
| **Generación de imágenes** | Assets visuales (referencia del personaje, ilustraciones, iconos), siempre en blanco y negro y con formas rectas | — |

Referencia **verificada el 2026-12-08** en el catálogo de Codex CLI 0.174.0 (`codex debug models`): el modelo más capaz es `gpt-6.2-astra`, el por defecto `gpt-6.2-sol` y el eficiente `gpt-6-luna`. Antes de usar un nombre, compruébalo otra vez con `codex debug models` o con `/model` en la CLI, y actualiza esta línea si ha cambiado.

Criterios:

- Ante la duda, usa el **por defecto**. Sube al **más capaz** solo cuando la tarea lo justifique, porque es más lento y caro.
- Cualquier cambio en `domain/rules` (horas, niveles, semana, racha, escudo) se revisa con el **más capaz**, porque es el núcleo del producto.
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

- **v0.1 (ahora)**: onboarding de 7 pasos (< 3 min) y Ajustes, pestañas **HOY · TAREAS · MES · PERSONAJE**, revisión matutina, horas y niveles (D-015), racha con escudo, avisos locales.
- **Orden de las fases** (priorización del pulido, 2026-12-09): **5 Programar el día** (hora por hábito, plan del día, «Solo hoy», avisos, Hoy limpio y sonido) · **6 Mes al estilo del método** (hábitos definidos en Mes, «Prepara el mes» y VIDA) · **7 Enfoque** (temporizador fijado en las notificaciones) · **8 Personaje y celebración grande** (con el ánimo y el tono) · **9 Tareas e inbox** (D-041) · **10 Alarmas fuertes** (opción `AVISO` o `ALARMA` por tarea y por hábito, idea 18) · **APK firmado**, antes de que el segundo usuario instale la app · **11 Cuentas** (Supabase y sincronización) · **12 MCP** (servidor propio y remoto para que un asistente organice el día conversando) · después **Amigos** (hasta 5 amigos: racha con cada amigo, compromiso de la semana, empujón, reacciones, hábito privado y avatar o foto; sustituye a «Dúo», y el duelo semanal se aparca en el buzón), **Respirar** (30 s de respiración, saltable, antes de cada enfoque) y el **onboarding pulido** (orden del 2026-12-12, quinta versión, D-041).
- **Backlog**: que el servidor MCP (Fase 12) lea también hábitos y progreso, no solo tareas.
- **Observaciones técnicas pendientes**: `docs/OBSERVACIONES.md` (O-001 a O-015). Se revisan antes de cerrar cada fase. Abiertas el 2026-12-13: O-002 (se ve en la prueba), O-011, O-012 y O-015.9 (al desplegar Supabase).

## Estado

- **En `main`: Fases 1, 2, 3, 3.1, 4, 5, 6, 7 y 8.**
  - **Fase 1**: proyecto base, tema, dominio con tests.
  - **Fase 2**: Room preparado para sync, onboarding de 1 pantalla, Hoy, revisión matutina atómica, Mes (cuadrícula, sueño, momento memorable) y Personaje con datos reales; refactor de arquitectura completo (`docs/ARCHITECTURE.md` §9, D-012 a D-014) y revisión de Codex de `domain/rules` (`docs/audit/`).
  - **Fase 3**: tiempo invertido en vez de XP, 4 áreas, cadencia semanal, semana al 70 %, reloj de vida y nueva pantalla Hoy (D-015 a D-018, `docs/audit/codex-fase3-review-2026-12-08.md`).
  - **Fase 3.1**: fuera el perfil de prueba, modo prueba y escenarios en debug (D-019), semana parcial (D-020), migración 2 → 3 explícita (D-021), pestaña AYER (D-022) y decisiones confirmadas (D-023); revisión de Codex en `docs/audit/codex-fase3b-review-2026-12-08.md`.
  - **Fase 4**: onboarding de 7 pasos, Ajustes completos, lenguaje SISTEMA y Room v5 con `future_self` (D-025 a D-027; revisión de Codex en `docs/audit/codex-fase4-review-2026-12-09.md`).
  - **Fase 5**: hora por hábito y plan del día con Room v6, «Solo hoy», avisos con AlarmManager, Hoy limpio y celebraciones con sonido (D-028 a D-030; revisión de Codex en `docs/audit/codex-fase5-review-2026-12-09.md`).
  - **Fase 6**: Mes al estilo del método con Room v7: hábitos del mes, cuadrícula días × hábitos, sueño en vertical, lo mejor del día, mantra y tres objetivos, «Prepara el mes», VIDA; Ajustes y Hoy enlazan a Mes; escenario de DEPURACIÓN «Mes lleno»; D-031, revisión de Codex en `docs/audit/codex-fase6-review-2026-12-09.md`.
  - **Fase 7**: Enfoque: `FocusRules.kt`, sesión con id y revisión en DataStore, pantalla de enfoque, `EMPEZAR ENFOQUE` en «Solo hoy» y en el aviso de hábito, franja en Hoy, notificación fijada sin servicio (`FocusSync`, actualización en vivo en Android 16+), alarma de fin con `HECHO` y `+5 MIN`, y `Enfoque de 1 minuto` en DEPURACIÓN; D-032, revisión de Codex en `docs/audit/codex-fase7-review-2026-12-09.md`.
  - **Fase 8** (Personaje y celebración grande, PR #10): Personaje frente al yo futuro con siluetas y partículas (D-033), hitos y celebración grande con sonido `hito` y Room v8 (`mood`, `milestones`, `milestone_seeds`; D-034), ánimo obligatorio en la revisión (D-035), tono por momento (D-036), modo sereno y tarjeta de ánimo bajo (D-037), y escenario de DEPURACIÓN «A punto de subir» y `Simular hito`. Revisión de Codex en `docs/audit/codex-fase8-review-2026-12-09.md`, con sus 7 hallazgos corregidos.
- **En la rama `feat/cierre-publicacion` (apilada sobre la 12), pendiente de la «Prueba en el móvil» única (`docs/PRUEBA_MOVIL_PUBLICACION.md`) y del despliegue de Supabase: cierre de observaciones** (D-046 a D-048): copia de todos los datos (`EXPORTAR` / `RESTAURAR` en Ajustes > DATOS y en el onboarding), sincronización de fondo con WorkManager (`SyncDriver`, resultado `STUCK`), alarmas fuertes tras reiniciar sin desbloquear (`LockedBootReceiver`), avisos en la hora repetida, batería del onboarding sin permiso restringido, tope e idempotencia de altas del asistente (`mcp_add_task`), script e2e del MCP (`supabase/tests/mcp_e2e.ts`, pasos en `supabase/README.md`) y regla de imports sin usar. `AppContainer` partido en `CloudContainer` y `ReminderContainer`. Sin cambios en Room.
- **En la rama `feat/fase12-mcp` (apilada sobre la 11), pendiente de desplegar en Supabase y de la «Prueba en el móvil» con Claude: Fase 12** (MCP, D-045): Edge Function `mcp` con 5 herramientas de tareas, enlace secreto del asistente (`mcp_tokens`, migración `20261212130000_mcp_tokens.sql`) y `CREAR ENLACE` / `ANULAR` en Ajustes > CUENTA. Sin cambios en Room. Revisión de Codex en `docs/audit/codex-fase12-review.md`.
- **En la rama `feat/fase11-cuentas` (apilada sobre el APK firmado), pendiente de crear el proyecto de Supabase y de la «Prueba en el móvil»: Fase 11** (Cuentas, D-044): cuenta con código por correo, sincronización de tareas con la tabla `tasks` (RLS), sincronización de fondo cada hora. Sin cambios en Room. Revisión de Codex en `docs/audit/codex-pila-review.md` (auditoría de toda la pila sin fusionar, Fase 11 incluida).
- **En la rama `feat/apk-firmado`**: firma de release (D-043).
- **En la rama `feat/fase10-alarmas` (apilada sobre la 9), pendiente de la «Prueba en el móvil»: Fase 10** (Alarmas fuertes, D-042): `AVISO` o `ALARMA` por hábito y por tarea, canal `alarmas`, pantalla completa, Room v11 (`MIGRATION_10_11`: columna `alarm` en `habits` y `tasks`). Revisión de Codex en `docs/audit/codex-fase10-review.md`. Sin ejecutar aún en el móvil: `MigrationTest` (caso 10 → 11).
- **En la rama `feat/fase9-tareas` (apilada sobre la 8.3), pendiente de la «Prueba en el móvil»: Fase 9** (Tareas e inbox, D-041): modelo `Task`, `TaskRules.kt`, Room v10 (`MIGRATION_9_10`: tabla sincronizable `tasks`), `TaskRepository`, avisos de tarea con `HECHO` y `+10 MIN`, pestaña TAREAS (`INBOX · PRÓXIMO`, hoja para programar) y bloque de tareas en Hoy. Revisión de Codex del diseño en `docs/audit/codex-fase9-plan-review.md` y del código en `docs/audit/codex-fase9-review.md`. Sin ejecutar aún en el móvil: `MigrationTest` (caso 9 → 10).
- **En la rama `feat/fase8d-mes` (apilada sobre la 8.2), pendiente de la «Prueba en el móvil»: Fase 8.3** (Mes de un vistazo, D-040): pestañas SEMANA · MES · HÁBITOS · VIDA, resumen de 3 cifras, calendario de calor, hoja del día única, tarjetas de hábitos, reglas de solo lectura nuevas y «Mes lleno» con la frase de sueño y FRENTE A NOVIEMBRE. Sin cambios en Room. Revisión de Codex en `docs/audit/codex-fase8d-review.md`.
- **En la rama `feat/fase8c-buzon` (apilada sobre la 8.1), pendiente de la «Prueba en el móvil»: Fase 8.2** (buzón de ideas, D-039): revisión del buzón (4 aprobadas, 3 aplazadas hasta Amigos y 6 en evaluación), rangos por área, reflexión del mes, hábito protagonista, fechas marcadas en VIDA, Room v9 (`MIGRATION_8_9`: `reflection_*` y `lead_habit_id` en `month_plans` y la tabla local `life_marks`) y escenario de DEPURACIÓN «Rangos y marcas». Revisión de Codex en `docs/audit/codex-fase8c-review.md`.
- **En la rama `feat/fase8b-observaciones`, pendiente de la «Prueba en el móvil»: Fase 8.1** (observaciones, D-038): `MigrationTest` y `RoomContractTest` en verde en el HONOR 400 (14 de 14), enlaces relativos en `docs/audit`, `MorningReviewScreen.kt` partido, vigilantes del modo activo en `AppWatchers.kt` y el aviso de optimización de batería en Ajustes > Avisos (`BatteryOptimization`). Revisión de Codex en `docs/audit/codex-fase8b-review-2026-12-11.md`.

### Ramas y fusión

- Cada fase sale de `main` en una rama `feat/faseN-nombre` y vuelve a `main` por petición de fusión **solo cuando el equipo humano aprueba su «Prueba en el móvil»**. Nunca se empuja directamente a `main`.
- Antes de fusionar: `.\gradlew.bat test` en verde y `assembleDebug` sin errores; los cambios en `domain/rules` pasan la revisión de Codex (nivel más capaz).

- `res/drawable/referencia_personaje.png` es una silueta provisional; se sustituye por la referencia real con el mismo nombre.
