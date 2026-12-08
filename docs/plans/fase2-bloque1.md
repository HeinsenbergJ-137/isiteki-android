# Plan técnico · Fase 2 · Bloque 1

> **Documento histórico.** Se conserva como registro del plan del Bloque 1. Partes quedaron sustituidas: el onboarding de 5 pasos (D-006), el «Mes placeholder» (D-008) y las pestañas, el perfil en Room y la migración destructiva temporal (D-009). La estructura de código vigente está en `docs/ARCHITECTURE.md`; las decisiones, en `docs/DECISIONS.md`.

**Alcance**: capa de datos + onboarding de 1 pantalla (< 30 s) + pantalla Hoy + revisión matutina de ayer.
**Estado**: APROBADO con cambios tras la auditoría de Codex CLI (2026-12-07). La sección **«Cambios aprobados tras la auditoría»** manda sobre el resto del documento cuando haya contradicción.
**Fecha**: 2026-12-07

---

## Cambios aprobados tras la auditoría (2026-12-07)

El equipo aprobó las 5 observaciones de Codex. Decisiones en `docs/DECISIONS.md` (D-001 a D-009).

| Obs. | Antes (borrador) | Ahora (aprobado) | Decisión |
| --- | --- | --- | --- |
| 1 · Sync | Columnas comunes sin revisión de servidor | UUID en cliente, `local_date` TEXT, `created_at`/`updated_at` (auditoría), **`server_revision` nullable**, `sync_status`, `is_deleted`. Se documenta el contrato offline-first; **no** hay cliente de red hasta la Fase 3 | D-001 |
| 2 · Programación | `days_of_week` dentro de `habits` | Tabla **`habit_schedules`** versionada por `effective_from`. Editar días crea una versión desde hoy; archivar fija `archived_on` = hoy. El pasado nunca se reescribe. Se puede registrar ayer un hábito archivado hoy si estaba programado y la revisión sigue abierta | D-002 |
| 3 · Ventana | 48 h, edición de ayer toque a toque | Ventana de **2 días calendario**. La fecha objetivo se fija al **abrir** la revisión; correcciones + sueño + momento + confirmación se guardan en **una transacción** que revalida ventana y estado. Si expiró (abierta el domingo/lunes y guardada el martes), se muestra **EXPIRADA** y no se escribe nada | D-003 |
| 4 · Escudo | Se decide al cerrarse ayer | El escudo se imputa a la **semana del día fallado**: un domingo fallado cerrado el lunes gasta el de la semana anterior. Días abiertos con ≥ 1 registro cuentan ya (y se recalculan al desmarcar); días abiertos y programados sin registros son **pendientes**, no fallados | D-004 |
| 5 · XP | Revisión +10 XP | **La revisión no da XP.** No negociable 20, Aspiracional 15, Evitado 15 | D-005 |
| 5 · Onboarding | 5 pasos, 60 s | **1 pantalla, < 30 s**: nombre, hora de revisión, 1 hábito propio obligatorio y plantillas opcionales de 1 toque (incluye Tiempo accionable) | D-006 |
| 5 · Revisión | Solo hábitos | **1 pantalla**: registros de ayer corregibles + horas de sueño + momento memorable (1 línea) | D-007 |

Consecuencias en el resto del documento:

- §1: `Habit` pierde `daysOfWeek` (pasa a `HabitSchedule`); `MorningReview` pierde `xpAwarded` y gana `sleepHours` y `memorableMoment`; `Profile` gana `reviewTime`.
- §2: se añade `habit_schedules` (`id`, `habit_id`, `effective_from`, `days_of_week`, `UNIQUE(habit_id, effective_from)`) y la columna común `server_revision`. `morning_reviews` pierde `xp_awarded`.
- §3: desaparece `MORNING_REVIEW_XP`. Máximo diario con 5 hábitos: 20·k + 15·(5−k). `validateOnboarding` pasa a: nombre 1-24, 1 hábito propio obligatorio, ≤ 5 hábitos, sin títulos repetidos.
- §4: la revisión ya no hace `setDone` toque a toque: `MorningReviewRepository.confirm(draft)` aplica todo en una transacción.
- §6 regla 4: confirmar la revisión **cierra ayer sin dar XP**.
- §7: sustituido por el onboarding de 1 pantalla (D-006).
- Mes (Bloque 2): cuadrícula hábitos × días con gráfico de sueño en el mismo eje y momento memorable al tocar un día (ideas 2 y 5 del buzón, aprobadas, D-008).

---

## 0. Qué cambia respecto a la Fase 1

| Área | Fase 1 (código actual) | Bloque 1 (propuesta) | ¿Cambia una regla de `AGENTS.md`? |
| --- | --- | --- | --- |
| XP | Por dificultad: `EASY 10 / MEDIUM 20 / HARD 30` (`XpRules.kt`) | Por tipo: No negociable 20, Aspiracional 15, Negativo evitado 15, Revisión matutina 10 | Sí → D-001 |
| Modelo | `Mission` + `Difficulty` | `Habit` + `HabitType`; desaparece `Difficulty` | Sí → D-001 |
| IDs | `Long` autoincremental | UUID generado en cliente (`String`) | Sí → D-002 |
| Fechas | `LocalDate` (ya se guarda como ISO `YYYY-MM-DD`) | Igual, columna `local_date` en TEXT; nunca un timestamp UTC para el día | No (se refuerza) |
| Perfil | DataStore | Tabla Room `profiles` (sincronizable); DataStore solo para ajustes locales | Sí → D-003 |
| Pestañas | HOY / PERSONAJE / PROGRESO | **HOY / MES / PERSONAJE** | Sí → D-004 |
| Racha | El día de hoy no rompe | Hoy **y ayer** no rompen mientras la ventana de 48 h siga abierta | Sí → D-005 |
| Fórmula de nivel | `100 * n` para pasar de n a n+1 | **Sin cambios** | No |
| DI | `AppContainer` manual | **Sin cambios** (se amplía) | No |

Cuando el equipo apruebe el plan: se registran D-001 a D-006 en `docs/DECISIONS.md` y se actualiza `AGENTS.md` (sección de reglas de dominio y pestañas) **antes** de escribir código.

---

## 1. Modelo de dominio (`domain/model`)

| Tipo | Campos / valores | Notas |
| --- | --- | --- |
| `Area` | `TIME`, `HEALTH`, `STUDY_WORK`, `HOBBIES` | Sin cambios. Son los 4 atributos del personaje. |
| `HabitType` | `NON_NEGOTIABLE` (20 XP), `ASPIRATIONAL` (15), `AVOID` (15) | `AVOID` = hábito negativo; da XP al **confirmar que se evitó**. |
| `Habit` | `id: String`, `title`, `area`, `type`, `daysOfWeek: Set<DayOfWeek>`, `createdOn: LocalDate`, `archivedOn: LocalDate?` | `createdOn`/`archivedOn` permiten saber qué días estaba programado (racha). |
| `HabitLog` | `id`, `habitId`, `localDate`, `xpAwarded`, `areaAtLog` | Existe = cumplido / evitado. XP y área "congeladas" al registrar. |
| `MorningReview` | `id`, `reviewedDate` (ayer), `xpAwarded` (10) | Una por día revisado. |
| `Profile` | `id`, `name`, `startDate` | |
| `HabitTemplate` | `key`, `title`, `area`, `suggestedType`, `defaultDays` | Catálogo estático en `domain`, no en Room. |

---

## 2. Tablas Room (base de datos versión 2)

### 2.1 Columnas comunes de sincronización (todas las tablas)

| Columna | Tipo SQLite | Regla |
| --- | --- | --- |
| `id` | TEXT PK | UUID generado en cliente. Ver 2.3 para logs y revisiones. |
| `created_at` | INTEGER | Epoch ms UTC. Es un **instante**, no un día: solo auditoría y orden. |
| `updated_at` | INTEGER | Epoch ms UTC. Se actualiza en **cada** escritura local. Base del futuro *last-write-wins*. |
| `sync_status` | TEXT | `PENDING` (cambio local sin subir) o `SYNCED`. Toda escritura local pone `PENDING`. |
| `is_deleted` | INTEGER (0/1) | Borrado lógico (*tombstone*). Nunca se hace `DELETE` físico de filas sincronizables. |

Índice en `sync_status` en todas las tablas, para que el futuro *sync worker* encuentre lo pendiente.

### 2.2 Tablas

**`profiles`**

| Columna | Tipo | Notas |
| --- | --- | --- |
| `id` | TEXT PK | UUIDv4 |
| `name` | TEXT | |
| `start_date` | TEXT `YYYY-MM-DD` | Día local del onboarding |
| `remote_user_id` | TEXT NULL | Vacío hasta que exista cuenta Supabase |
| + columnas comunes | | |

**`habits`**

| Columna | Tipo | Notas |
| --- | --- | --- |
| `id` | TEXT PK | UUIDv4 |
| `profile_id` | TEXT FK → `profiles.id` | Sin `CASCADE` |
| `title` | TEXT | |
| `area` | TEXT | Nombre del enum |
| `type` | TEXT | `NON_NEGOTIABLE` / `ASPIRATIONAL` / `AVOID` |
| `days_of_week` | TEXT | `"1,2,3,4,5,6,7"` (ISO, lunes = 1), como el `Converters` actual |
| `template_key` | TEXT NULL | Plantilla de origen, para analítica y para no duplicar |
| `sort_order` | INTEGER | Orden en Hoy |
| `created_on` | TEXT `YYYY-MM-DD` | Día local de alta |
| `archived_on` | TEXT NULL | Día local de baja. Archivar ≠ borrar: el XP histórico se conserva |
| + columnas comunes | | |

Índices: `profile_id`, `(profile_id, archived_on)`.

**`habit_logs`** (sustituye a `completions`)

| Columna | Tipo | Notas |
| --- | --- | --- |
| `id` | TEXT PK | Determinista (ver 2.3) |
| `habit_id` | TEXT FK → `habits.id` | **Sin `CASCADE`**: si se borra el hábito no se pierde XP |
| `local_date` | TEXT `YYYY-MM-DD` | Día al que pertenece el registro (puede ser ayer) |
| `xp_awarded` | INTEGER | Copia del XP del tipo en el momento de registrar |
| `area_at_log` | TEXT | Copia del área, para que los niveles por área sean estables |
| `logged_from_review` | INTEGER (0/1) | 1 si se marcó dentro de la revisión matutina |
| + columnas comunes | | |

Índices: **`UNIQUE(habit_id, local_date)`**, `local_date`.

**`morning_reviews`**

| Columna | Tipo | Notas |
| --- | --- | --- |
| `id` | TEXT PK | Determinista (ver 2.3) |
| `profile_id` | TEXT FK | |
| `reviewed_date` | TEXT `YYYY-MM-DD` | El día revisado (ayer) |
| `xp_awarded` | INTEGER | 10 |
| + columnas comunes | | |

Índices: **`UNIQUE(profile_id, reviewed_date)`**.

### 2.3 IDs: aleatorios y deterministas

- `profiles`, `habits`: **UUIDv4** aleatorio.
- `habit_logs`: **UUIDv5** (basado en nombre) de `"$habitId|$localDate"`.
- `morning_reviews`: **UUIDv5** de `"$profileId|review|$reviewedDate"`.

Motivo: si el mismo hábito se marca en dos dispositivos (o se desmarca y se vuelve a marcar), ambos generan **el mismo id** y la sincronización no crea duplicados ni choca con la clave única. Siguen siendo UUID generados en cliente.

### 2.4 Desmarcar y volver a marcar

- Desmarcar → `is_deleted = 1`, `sync_status = PENDING`, `updated_at = now`. La fila se queda.
- Volver a marcar → **upsert de la misma fila** (`is_deleted = 0`) con el mismo id determinista. Nunca se inserta una segunda fila.
- Todas las lecturas de dominio filtran `is_deleted = 0`.

### 2.5 Migración desde la versión 1

- La app no se ha distribuido. Propuesta: subir a **versión 2** con `fallbackToDestructiveMigration(dropAllTables = true)` **solo hasta el primer APK firmado**. Desde ahí, migraciones reales y obligatorias.
- Los datos de perfil en DataStore (`profile_name`, `profile_start_date`) se ignoran y se borran al arrancar.
- El esquema exportado `app/schemas/.../2.json` se versiona en git.

### 2.6 Qué queda en DataStore

Solo ajustes locales del dispositivo, que no se sincronizan: `notifications_enabled` (ya existe). El perfil y el estado del onboarding salen de Room (onboarding hecho = existe un perfil).

---

## 3. Reglas de dominio nuevas o modificadas (funciones puras, con tests)

| Función / constante | Regla |
| --- | --- |
| `xpFor(HabitType)` | 20 / 15 / 15 |
| `MORNING_REVIEW_XP` | 10 |
| `levelFromXp` | Sin cambios. Nivel global = Σ `habit_logs.xp_awarded` + Σ `morning_reviews.xp_awarded` |
| `areaLevels` | Solo con `habit_logs` (por `area_at_log`). **La revisión no suma a ningún área**, solo al global |
| `isScheduled(habit, date)` | `date.dayOfWeek ∈ daysOfWeek` y `createdOn ≤ date` y (`archivedOn == null` o `date < archivedOn`) |
| `editableDates(today)` | `{ today, today − 1 }` (ventana de 48 h, ver §6) |
| `canLog(habit, date, today, yesterdayReviewed)` | Fecha en la ventana, hábito programado ese día y, si `date == ayer`, que la revisión de ayer **no** esté cerrada |
| `reviewAvailability(today, profile, existingReview, yesterdayHabits)` | `Available` / `AlreadyDone` / `NotApplicable` (ayer < `startDate` o ayer sin hábitos programados) |
| `computeStreak(...)` | Se añade `openDays: Set<LocalDate>` (hoy y ayer si su revisión no está cerrada): no suman ni rompen mientras estén abiertos. La revisión **no** cuenta como día cumplido |
| `validateOnboarding(selection)` | ≥ 1 no negociable, ≤ 3 no negociables, ≤ 1 aspiracional, ≤ 1 a evitar, ≤ 5 en total, sin títulos vacíos ni repetidos |
| `logId(habitId, date)`, `reviewId(profileId, date)` | UUIDv5, deterministas |

**Balance para que Codex lo valide**: el máximo diario es 3·20 + 15 + 15 + 10 = **100 XP**. Con la fórmula actual, el XP acumulado para el nivel n es 50·n·(n−1): nivel 2 el primer día perfecto, nivel 10 a los 45 días perfectos y nivel 20 a los 190.

---

## 4. Contratos de repositorios (`data/repository`)

Todos son interfaces, con implementación Room y *fake* para tests. Las escrituras devuelven un resultado tipado y no lanzan excepciones de negocio.

| Repositorio | Lectura (`Flow`) | Escritura (`suspend`) |
| --- | --- | --- |
| `ProfileRepository` | `observeProfile(): Flow<Profile?>` | — (se crea en `SetupRepository`) |
| `HabitRepository` | `observeActiveHabits(): Flow<List<Habit>>`; `observeAllHabits()` (incluye archivados, para racha e historial) | `archive(habitId, today): HabitWriteResult` |
| `HabitLogRepository` | `observeLogsOn(date): Flow<List<HabitLog>>`; `observeAllLogs(): Flow<List<HabitLog>>` | `setDone(habitId, date, done, fromReview = false): LogResult` |
| `MorningReviewRepository` | `observeReview(reviewedDate): Flow<MorningReview?>`; `observeAllReviews()` | `complete(reviewedDate, today): ReviewResult` |
| `SetupRepository` | — | `completeOnboarding(name, selection, today): SetupResult`. Crea perfil y hábitos en **una transacción** (`withTransaction`) |
| `ProgressRepository` (solo lectura) | `observeProgress(today): Flow<Progress>` = `combine(logs, reviews, habits)` → `globalLevel`, `areaLevels`, `StreakInfo` | — |

Resultados tipados:

- `LogResult`: `Ok`, `OutOfWindow`, `DayClosedByReview`, `NotScheduled`, `HabitArchived`.
- `ReviewResult`: `Ok`, `AlreadyDone`, `NotApplicable`, `OutOfWindow`.
- `SetupResult`: `Ok(profileId)`, `Invalid(reasons)`, `AlreadySetUp`.

Las reglas de negocio (ventana, programación, límites) **las decide `domain`**. El repositorio solo las aplica antes de escribir, y la UI no las conoce.

### Infraestructura nueva en `AppContainer`

| Pieza | Responsabilidad |
| --- | --- |
| `DateProvider` | `today(): LocalDate` y `todayFlow: StateFlow<LocalDate>` con `TimeZone.currentSystemDefault()`. Emite al cruzar la medianoche y al volver a primer plano (`ON_RESUME`). Inyectable en tests con un reloj falso |
| `IdGenerator` | `randomId()` (v4) y `logId` / `reviewId` (v5) |
| `Clock` | `kotlinx.datetime.Clock` para `created_at` / `updated_at` |
| `AppViewModelProvider` | `viewModelFactory { initializer { ... } }` que coge las dependencias de `AppContainer`. Sin Hilt ni Koin |

---

## 5. ViewModels y pantallas

| ViewModel | Estado (`StateFlow<UiState>`) | Eventos | Depende de |
| --- | --- | --- | --- |
| `RootViewModel` | `Loading` / `NeedsOnboarding` / `Ready` | — | `ProfileRepository` |
| `OnboardingViewModel` | paso actual, nombre, catálogo por área, selección por tipo, `canContinue`, errores de validación | `setName`, `toggleTemplate`, `next`, `back`, `finish` | `SetupRepository`, `DateProvider`, catálogo |
| `TodayViewModel` | fecha, hábitos de hoy agrupados por tipo (con `done` y XP), cabecera (nivel, barra de XP, racha, escudo), aviso de revisión (`Available` / `Done` / `Hidden`) | `toggle(habitId)`, `openReview()` | `HabitRepository`, `HabitLogRepository`, `ProgressRepository`, `MorningReviewRepository`, `DateProvider` |
| `MorningReviewViewModel` | fecha de ayer, hábitos programados ayer con `done`, XP de la revisión, `canConfirm`, estado cerrado | `toggle(habitId)`, `confirm()` | `HabitRepository`, `HabitLogRepository`, `MorningReviewRepository`, `DateProvider` |
| `CharacterViewModel` | nivel global, niveles por área | — | `ProgressRepository` |

- **Mes**: en este bloque es solo un placeholder ("// MES EN CONSTRUCCIÓN"). Las ideas del buzón (cuadrícula mensual, eje X con sueño, etc.) **no** se implementan aquí.
- **Personaje**: solo se conectan los números. La animación queda fuera de este bloque.

### Navegación

- Pestañas en este orden: **HOY** (`today`) · **MES** (`month`) · **PERSONAJE** (`character`). Se elimina la ruta `progress`.
- `onboarding`: sin barra inferior. La ruta de inicio la decide `RootViewModel`, para que no aparezca un parpadeo de la pantalla equivocada.
- `review`: pantalla completa que se abre desde el aviso en Hoy. Al confirmar, vuelve a Hoy.

---

## 6. Flujo de la ventana de 48 h y revisión matutina

### Reglas

1. **El día D se puede editar durante D y D+1** (de 00:00 de D a 23:59:59 de D+1, hora local). A las 00:00 de D+2 queda cerrado para siempre.
2. En la pantalla Hoy solo se edita **hoy**. **Ayer** se edita únicamente desde la revisión matutina.
3. La revisión de ayer está disponible durante todo el día de hoy (el nombre "matutina" indica cuándo se sugiere hacerla; la notificación de la mañana llegará en otro bloque).
4. Al **confirmar** la revisión: se otorgan 10 XP y **ayer queda cerrado** aunque la ventana siga abierta. Esto evita volver después a cambiar ayer.
5. Si no se confirma la revisión, ayer se cierra igualmente a las 00:00 y no hay XP de revisión.
6. No hay revisión si ayer fue antes del onboarding o si ayer no había ningún hábito programado.

### Estados del día de ayer, vistos desde hoy

```
              hoy 00:00                         hoy 23:59:59
ayer ─────────────┬──────────────────────────────────┬─────────────►
                  │  ABIERTO (editable en la         │  CERRADO
                  │  revisión, neutro para la racha) │  (cuenta o rompe la racha;
                  │            │                     │   puede gastar el escudo)
                  │            └─ confirmar revisión ──►  CERRADO + 10 XP
```

### Secuencia: abrir la app por la mañana

1. `DateProvider.todayFlow` emite D+1.
2. `TodayViewModel` combina `reviewAvailability(...)` → `Available` → muestra el aviso "REVISIÓN DE AYER · +10 XP".
3. El usuario entra en `review`. `MorningReviewViewModel` muestra los hábitos programados ayer con su estado.
4. Marca lo que olvidó registrar → `HabitLogRepository.setDone(id, ayer, true, fromReview = true)` → el dominio valida `canLog` → `Ok`.
5. Pulsa "CONFIRMAR" → `MorningReviewRepository.complete(ayer, hoy)` → inserta la revisión (id determinista, `UNIQUE`) → `Ok`.
6. `ProgressRepository` recalcula nivel y racha (ayer pasa de "abierto" a "cerrado").

### Casos límite que debe cubrir el plan de tests

| Caso | Comportamiento esperado |
| --- | --- |
| La app está abierta al cruzar la medianoche | `todayFlow` emite; Hoy cambia de día; aparece el aviso de revisión |
| Se marca un hábito a las 23:59:59 y se guarda a las 00:00:01 | La fecha se fija **al tocar** (en el ViewModel), no al escribir; el dominio revalida contra el `today` vigente |
| Doble toque rápido o dos dispositivos | Upsert con id determinista: una sola fila |
| Desmarcar y volver a marcar | Misma fila, `is_deleted` alterna, el XP no se duplica |
| Hábito archivado hoy | Desde hoy deja de estar programado; su XP histórico se mantiene |
| Primer día (onboarding hoy) | No hay revisión; racha 0, hoy abierto |
| Día sin hábitos programados | Neutro para la racha; sin revisión al día siguiente |
| Cambio de zona horaria o de la hora del sistema | Se acepta el día local del dispositivo. Riesgo de manipulación asumido (2 usuarios de confianza); se documenta |
| Semana que cruza un mes o un año | La racha y el escudo usan el lunes ISO (`weekStart`), ya cubierto por los tests |
| Escudo y ayer abierto | Mientras ayer esté abierto no se gasta el escudo; se decide al cerrarse |

---

## 7. Onboarding de 60 s

### Pasos (objetivo: unos 10-15 s cada uno; se puede avanzar sin cambiar nada)

| Paso | Contenido | Por defecto |
| --- | --- | --- |
| 1. Identidad | Nombre del operador | Campo vacío; obligatorio |
| 2. No negociables | Hasta 3, por área | 3 preseleccionados |
| 3. Aspiracional | Hasta 1 | 1 preseleccionado |
| 4. A evitar | Hasta 1 | 1 preseleccionado |
| 5. Confirmar | Resumen de los 5 hábitos y del XP máximo diario | "INICIAR SISTEMA" |

- Todos los hábitos empiezan **diarios** (los 7 días). Elegir días se deja para después, para cumplir los 60 s.
- Se puede editar el título de una plantilla, pero **no** crear hábitos desde cero en el onboarding (decisión abierta, ver §9).
- Una misma plantilla solo puede elegirse una vez.

### Catálogo de plantillas (`domain/catalog/HabitTemplates`)

Regla del catálogo, cubierta por tests: cada área tiene al menos 1 plantilla de cada tipo, y los títulos son accionables y verificables en un día.

| Área | No negociable (20 XP) | Aspiracional (15 XP) | A evitar (15 XP) |
| --- | --- | --- | --- |
| **Tiempo** | ★ Planificar el día en 5 min antes de empezar · Definir las 3 tareas clave del día · Cerrar el día: revisar y preparar mañana (5 min) | Bloque de 50 min de foco sin interrupciones | ★ Nada de móvil la primera hora del día · Nada de redes sociales antes de las 12:00 |
| **Salud** | ★ Caminar 20 min · Beber 2 L de agua · Acostarse antes de las 23:30 | Entrenar fuerza 30 min | Nada de azúcar añadido · Nada de pantallas en la cama |
| **Estudio y trabajo** | ★ Leer 10 páginas · 1 bloque de trabajo profundo de 60 min | Estudiar 30 min de un curso | No abrir el correo antes del primer bloque de foco |
| **Hobbies** | Practicar el hobby 15 min | ★ Crear algo durante 30 min (dibujar, escribir, tocar) | Nada de series o vídeos más de 1 h al día |

★ = preselección por defecto: 3 no negociables de 3 áreas distintas (Tiempo, Salud y Estudio), aspiracional de Hobbies y hábito a evitar de Tiempo. Así los 4 atributos arrancan con algo, y Tiempo, con dos hábitos accionables.

---

## 8. Estrategia de tests

| Capa | Qué | Herramienta |
| --- | --- | --- |
| `domain` | XP por tipo, `isScheduled`, ventana, `canLog`, `reviewAvailability`, racha con `openDays`, validación del onboarding, reglas del catálogo, ids deterministas | JUnit 4 + Truth (obligatorio, según `AGENTS.md`) |
| Repositorios | Lógica de upsert / tombstone y resultados tipados, con DAOs falsos | JUnit + coroutines-test |
| ViewModels | Estados y eventos con repositorios falsos y `DateProvider` falso (incluido el cruce de medianoche) | JUnit + coroutines-test |
| DAOs | Claves únicas y filtros de `is_deleted` | Test instrumentado (opcional en este bloque; decisión abierta) |

---

## 9. Decisiones que este plan proponía (borrador; la numeración y el texto final están en `DECISIONS.md`)

| Id | Decisión |
| --- | --- |
| D-001 | XP por tipo de hábito (20 / 15 / 15 / revisión 10). Se elimina `Difficulty`. `Mission` pasa a llamarse `Habit` en código; en la UI se puede seguir diciendo "misión" |
| D-002 | Room preparado para sincronización offline-first: UUID en cliente (v4 / v5), `local_date` TEXT, `created_at` / `updated_at`, `sync_status`, `is_deleted` |
| D-003 | El perfil pasa de DataStore a Room |
| D-004 | Pestañas HOY / MES / PERSONAJE |
| D-005 | Ventana de 48 h; la revisión matutina cierra ayer; racha con días abiertos |
| D-006 | Migración destructiva hasta el primer APK firmado |

## 10. Preguntas concretas para la auditoría de Codex

1. **Balance**: con 100 XP diarios como máximo y `100·n` por nivel, ¿la curva es adecuada (nivel 10 en 45 días perfectos)? ¿El aspiracional debería valer más que el evitado?
2. **Hábitos a evitar**: ¿confirmar manualmente "lo evité" es suficiente, o invita a marcar sin pensar? (Marcarlo automáticamente al cerrar el día se descartó por dar XP sin acción real.)
3. **La revisión cierra ayer**: ¿es demasiado rígido? ¿Debería la revisión contar para la racha?
4. **UUIDv5 deterministas** para logs y revisiones frente a v4 + resolución por clave natural en el servidor: ¿riesgos?
5. **Snapshot de XP y área en `habit_logs`**: ¿necesario o sobreingeniería?
6. **FK sin `CASCADE` + borrado lógico**: ¿algún problema con Room y la futura sincronización con Supabase?
7. **`DateProvider`**: ¿basta con recalcular al volver a primer plano y en la medianoche, o hay que escuchar `ACTION_TIME_CHANGED` / `ACTION_TIMEZONE_CHANGED`?
8. **Onboarding**: ¿permitir hábitos propios desde el principio, o solo editar plantillas?
9. **Edge cases** no cubiertos en la tabla de §6.
