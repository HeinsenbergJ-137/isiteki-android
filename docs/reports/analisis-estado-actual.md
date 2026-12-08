# Análisis del estado actual de Isiteki

Fecha: 2026-12-08 · Rama: `feat/fase2-v01` (último commit `ce560d4`) · Solo lectura: no se ha tocado código.

**Método.** Tres agentes con Haiku leyeron el código en paralelo, cada uno una parte: dominio con sus tests, datos, y UI con build y docs. Después revisé a mano en el código los hallazgos importantes. Algunas rutas:línea que dio Haiku para el dominio estaban mal; las de este documento las he comprobado. Si un punto está **sin verificar**, se indica.

---

## 1. Resumen

| Bloque | Estado |
|---|---|
| Dominio (XP, niveles, racha, escudo, ventana, programación versionada, Mes) | **Sólido.** Cumple AGENTS.md y D-001 a D-010. 59 tests de dominio. |
| Datos (Room v2, repositorios, revisión atómica) | **Sólido y preparado para sync.** Falta la estrategia de migraciones. |
| UI (Onboarding, Hoy, Revisión, Mes, Personaje) | **Las 5 pantallas son reales**, no maquetas. Respetan el estilo con 2 matices leves. |
| Notificaciones | **No existe nada** (ni WorkManager, ni canal, ni permiso). |
| Animación del personaje | **No existe.** Es una imagen estática con halo. |
| Gestión de hábitos tras el onboarding | **No hay UI** para dar de alta, editar ni archivar, aunque el dominio y el repositorio sí lo permiten. |

Del roadmap v0.1 faltan: **personaje animado** y **notificaciones locales**. Fuera de esa lista, lo que más falta para el uso diario es poder **gestionar los hábitos** después del onboarding.

---

## 2. Lo que está construido

### 2.1 Dominio (`domain/`)
- `model/Models.kt`: `Area`, `HabitType`, `Habit` (con `createdOn` y `archivedOn`), `HabitSchedule` (con `effectiveFrom`), `HabitLog` (con `xpAwarded` y `areaAtLog` congelados), `MorningReview`, `Profile`, `HabitWithSchedules`.
- `rules/XpRules.kt`: `xpFor` (20/15/15, línea 18), `levelFromXp` (100·n), niveles global y por área, `computeStreak` con escudo semanal ISO.
- `rules/ScheduleRules.kt`: `scheduleOn`, `isScheduled`, `scheduledOn`, `reschedule` (línea 40).
- `rules/ReviewRules.kt`: ventana de 2 días, `isDayOpen` (el cierre persistido manda), `checkLog`, `reviewAvailability`, normalización de sueño y momento, `reviewCorrections`.
- `rules/Progress.kt`, `MonthRules.kt`, `OnboardingRules.kt`, `Ids.kt` (UUIDv4 y UUIDv5 deterministas para registros, revisiones y programaciones).

Todas las reglas de AGENTS.md están implementadas tal cual: XP 20/15/15, revisión sin XP, niveles 100·n, programación versionada, ventana de 2 días, racha con ≥1 registro, pendiente frente a fallado, escudo imputado a la semana del día fallado y días neutros.

### 2.2 Datos (`data/`)
- **Room v2** (`IsitekiDatabase.kt`), esquemas exportados en `app/schemas/` (v1 y v2).
- Tablas: `profiles`, `habits`, `habit_schedules` (única por `habit_id` + `effective_from`), `habit_logs` (única por `habit_id` + `local_date`), `morning_reviews` (única por `profile_id` + `local_date`).
- Columnas de sync en todas las tablas (`SyncColumns`): `created_at`, `updated_at`, `server_revision`, `sync_status`, `is_deleted` (tombstone).
- Repositorios (`RoomRepositories.kt`):
  - `completeOnboarding` (74) en transacción.
  - `archive` (132) y `reschedule` (140).
  - `setDone` (207): revalida contra el reloj con `checkLog`.
  - `confirm` (235): **una sola transacción** que solo aplica correcciones explícitas y no da XP.
  - Marcar y desmarcar reutilizan la misma fila (id determinista), así que nunca se duplica la XP.
- DataStore: solo `notifications_enabled`, y **nadie lo lee**.
- `AppContainer` manual en `IsitekiApp.kt`. `SystemDateProvider` refresca la fecha cada 30 s y en `onResume`.

### 2.3 UI (`ui/`)
| Pantalla | Qué hace |
|---|---|
| Onboarding | Nombre, hora de revisión (pasos de 30 min), 1 hábito obligatorio más plantillas, máximo 5 hábitos. |
| Hoy | HUD con nivel, racha, escudo ■/□ y XP de hoy; lista de hábitos de hoy con toggle; banner «REVISIÓN DE AYER». |
| Revisión matutina | Corrige los registros de ayer, horas de sueño (0–16 h, pasos de 0,5) y momento memorable (80 caracteres). Estados: EDITING, SAVING, CONFIRMED, EXPIRED, ALREADY_DONE, NOT_APPLICABLE. |
| Mes | Cuadrícula de hábitos × días en Canvas, % por hábito, línea de sueño en el mismo eje y pie con el momento del día tocado. |
| Personaje | Nivel, XP total, racha y 4 atributos con barras. La figura es la imagen estática `referencia_personaje.png`. |

Navegación: `IsitekiNavHost.kt` con pestañas HOY · MES · PERSONAJE. Onboarding y revisión van sin barra inferior.

### 2.4 Build
AGP 9.5.3 · Kotlin 2.5.0 · Compose BOM 2026.12.00 · Room 2.8.5 (KSP) · WorkManager 2.12.0 (declarado, sin uso) · minSdk 26 · targetSdk 37 · versión 0.1.0.

### 2.5 Tests
| Archivo | Tests |
|---|---|
| `domain/rules/XpRulesTest.kt` | 20 |
| `domain/rules/ScheduleAndReviewRulesTest.kt` | 18 |
| `domain/rules/CodexEdgeCasesTest.kt` | 16 |
| `domain/rules/MonthRulesTest.kt` | 5 |
| `data/RepositoryTest.kt` (sobre `FakeDatabase` en memoria, **no Room real**) | 17 |
| `ui/ViewModelTest.kt` y `ui/MonthCharacterViewModelTest.kt` | 11 + 2 |

**Total: unos 89.** No hay tests instrumentados (`androidTest`) ni de UI Compose. La ejecución de hoy está en la sección 6.

---

## 3. Hallazgos (por prioridad)

### Alta: hay que resolverlos antes de dar el APK a otra persona
1. **Migración destructiva activa.** `IsitekiDatabase.kt:33` usa `fallbackToDestructiveMigration(dropAllTables = true)`. Cualquier cambio de esquema **borra todos los datos** del usuario. D-009 lo acepta solo hasta el primer APK firmado, pero nada obliga a cumplirlo. Antes de que la otra persona use la app de verdad, hay que escribir migraciones reales y quitar ese fallback.
2. **`allowBackup="true"`** (`AndroidManifest.xml:6`). La base de datos con datos personales (sueño, momentos) puede subir a la copia de seguridad de Google. Hay que decidirlo de forma explícita: con `dataExtractionRules` o con `allowBackup=false`.

### Media
3. **«En Hoy solo se edita hoy» solo lo impone la UI.** `checkLog` (`ReviewRules.kt:49-60`) devuelve OK para ayer mientras su revisión siga abierta, y `setDone` (`RoomRepositories.kt:207`) acepta cualquier fecha que pase esa comprobación. Hoy no hay fallo, porque `TodayViewModel.toggle` (línea 126) solo envía la fecha mostrada y comprueba el reloj. Aun así, la regla no está en el dominio: cualquier pantalla futura que llame a `setDone(ayer)` escribiría en ayer sin pasar por la revisión. D-002 solo recoge el caso del hábito archivado. **Hace falta una decisión**: ¿se cierra en el dominio o se documenta como intencionado?
4. **Lógica de negocio fuera de `domain`** (va contra las reglas de AGENTS.md):
   - `RoomHabitRepository.reschedule` (`RoomRepositories.kt:140-160`) **reimplementa** `reschedule` del dominio (`ScheduleRules.kt:40`) en vez de usarlo. Son dos copias de la misma regla que pueden divergir.
   - `confirm` (`RoomRepositories.kt:255-267`) decide qué altas y bajas aplicar; `setDone` (210-214) calcula qué días cerró la revisión.
   - `TodayViewModel.kt:99` suma la XP de hoy; `:102` invierte el flag del escudo; `MorningReviewViewModel.kt:~104-111` decide qué hábitos aparecen en la revisión; `OnboardingViewModel.kt:~112` duplica el límite de 5 de `validateOnboarding`.
5. **La XP de cada hábito en Hoy no usa el valor congelado.** `TodayViewModel.kt:91` muestra `xpFor(type)` en lugar del `xpAwarded` del registro. Hoy coinciden, pero se separarán si algún día cambian los valores de XP.
6. **Transacciones *deferred* y onboarding sin unicidad.** `profiles` no tiene restricción de unicidad, y la comprobación `profileDao.get() != null` (`RoomRepositories.kt:78`) va dentro de una transacción por defecto. Un doble toque en INICIAR podría crear dos perfiles (poco probable: **sin verificar**). Mitigación barata: transacción `IMMEDIATE`.
7. **`observeHabits` combina dos Flows** (`RoomRepositories.kt:130`). Durante una escritura puede emitir un estado intermedio: hábitos sin su programación.

### Baja
8. **Registros con fecha futura** (reloj que retrocede o cambio de zona horaria): `totalXp` los suma, pero la racha, la cuadrícula y `checkLog` los ignoran o los bloquean. Es un caso raro y no tiene test.
9. **`normalizeMoment`** (`ReviewRules.kt:100`) hace `trim()` antes de `take(80)`, así que el texto puede acabar en espacio o partir un emoji por la mitad.
10. **Duplicados en onboarding**: «Leer  10» (con dos espacios) no se detecta como duplicado de «Leer 10».
11. **Estilo**: `MonthScreen.kt:220` dibuja un punto circular de 1 dp para «no programado» (casi invisible, pero es un círculo). En `OnboardingScreen.kt:~89` la hora usa Space Grotesk, cuando los números deben ir en JetBrains Mono.
12. **`SystemDateProvider`** lanza un bucle infinito en `appScope` que nunca se cancela. Es aceptable en la app, pero hay que tenerlo en cuenta para los tests instrumentados.

### Descartado al verificar
- *«El Mes no refleja el escudo»*: no es un fallo. La cuadrícula es por hábito y día, y el escudo es por día. Un hábito no hecho sigue sin estar hecho aunque el escudo salve la racha.

---

## 4. Proceso y documentación
- **Ideas 2 y 5 del buzón**: están marcadas APROBADAS (D-008), pero el informe de sesión (`docs/reports/fase2-session-report.md`, §4) dice que se decidieron «en tu ausencia». AGENTS.md exige aprobación explícita del equipo humano. **Conviene que las confirméis** o que las volváis a poner en EN EVALUACIÓN.
- El mismo informe pide revisar otras decisiones tomadas en autonomía: revisión en días sin hábitos, sueño asignado de D a D+1, máximo de 5 hábitos y migración destructiva.
- `docs/plans/fase2-bloque1.md` aún describe el onboarding de 5 pasos / 60 s y el «Mes placeholder» sin marcarlos como sustituidos (D-006).
- Pendientes que la resolución de la auditoría de Codex reconoce y siguen sin hacer: tests con Room real, test de toques con emisiones retrasadas, medir los < 30 s del onboarding en el HONOR 400, y que las marcas sin guardar de la revisión se pierden si muere el proceso.
- Las ideas 1, 3 y 4 siguen en PROPUESTA y no hay rastro de ellas en el código (correcto).

---

## 5. Siguientes pasos sugeridos (para decidir, no implementados)
1. **Notificación de la revisión matutina**: WorkManager, canal, `POST_NOTIFICATIONS` (API 33+) y el ajuste `notificationsEnabled` conectado. La hora ya está en `profiles.review_time`.
2. **Animación del personaje** (cuando llegue la referencia real).
3. **Pantalla para gestionar hábitos** (alta, cambio de días, archivo): el backend ya existe.
4. **Antes del APK para la segunda persona**: migraciones reales, decisión sobre `allowBackup` y transacciones `IMMEDIATE`.
5. **Deuda**: llevar a `domain` la lógica de los puntos 3 y 4, y añadir tests de lo que no está cubierto (datos vacíos, nivel 4 o más, semanas que cruzan el año en la racha y la cuadrícula, archivar el mismo día del alta).

Según AGENTS.md, los puntos 3 y 4 de la sección de hallazgos (regla de ayer y lógica fuera de dominio) tocan el núcleo de `domain/rules`. **Sugerencia**: pedir una revisión a Codex con el modelo más capaz antes de cerrarlos.

---

## 6. Verificación
- `.\gradlew.bat testDebugUnitTest` (2026-12-08): **BUILD SUCCESSFUL, 89 tests, 0 fallos, 0 errores, 0 omitidos.** Gradle no volvió a ejecutarlos porque nada había cambiado desde la última vez (*UP-TO-DATE*): estos son los resultados de esa ejecución, sobre el mismo código.
