# Arquitectura y estándares de Isiteki

Fecha: 2026-12-08 · Estado: **ADOPTADA** por el equipo el 2026-12-08 (decisiones en §10) · Base: rama `feat/fase2-v01`, commit `ce560d4`.

Este documento define cómo se organiza el código y cómo se trabaja en él. Complementa a `AGENTS.md` (reglas de producto y de dominio) y a `docs/DECISIONS.md`; si hay contradicción, mandan esos dos y se corrige este. El objetivo es uno: **que añadir, quitar o cambiar una feature toque pocos sitios y siempre los mismos**.

Lo que ya está bien y **no se toca**: las reglas puras de `domain/rules` con sus tests, los ids deterministas (`Ids.kt`), las columnas de sync (`SyncColumns`), la revisión atómica y los resultados tipados de los repositorios.

---

## 1. Principios

1. **Una feature es una carpeta.** Todo lo que solo usa una pantalla vive en `feature/<nombre>/`. Borrar la carpeta y una línea del registro elimina la feature.
2. **Las reglas son funciones puras en `domain/rules`, con tests.** Si una decisión de negocio aparece en un repositorio, un ViewModel o un composable, está en el sitio equivocado.
3. **Las dependencias apuntan hacia `domain`.** `domain` no conoce Android, Room ni Compose.
4. **Las features no se conocen entre sí.** Se enlazan por rutas (`navigation/Routes.kt`), nunca por imports.
5. **Un solo reloj.** Solo `DateProvider` lee la hora. Las reglas reciben `today` como parámetro.
6. **Los rechazos de negocio son valores, no excepciones.** Las escrituras devuelven un `sealed interface`.
7. **Nunca se reescribe ni se borra el pasado.** Programación versionada, tombstones, XP y área congeladas en el registro.
8. **Lo mínimo que funcione.** No se añade una capa, una abstracción ni una dependencia sin un problema concreto que resuelva hoy (ver «Descartado» en §3.7).

---

## 2. Estructura de paquetes

Estructura **mixta**: el núcleo se organiza **por capa** (todas las pantallas leen las mismas 5 tablas y las mismas reglas; trocear el dominio por pantalla sería artificial) y la presentación **por feature**.

```
com.isiteki.app/
├── IsitekiApp.kt            Application (elige el contenedor del modo de datos, D-019)
├── MainActivity.kt
├── AppContainer.kt          dependencias manuales
├── AppWatchers.kt           vigilantes del modo activo (avisos e hitos), en appScope
├── Features.kt              REGISTRO: la lista de features activas
│
├── navigation/              cáscara de la app
│   ├── Feature.kt           contrato Feature + Tab + Navigator
│   ├── Routes.kt            todas las rutas y sus argumentos
│   ├── IsitekiNavHost.kt    Scaffold, barra inferior y NavHost (recorren el registro)
│   └── RootViewModel.kt
│
├── domain/                  NÚCLEO. Kotlin puro
│   ├── model/               Models.kt
│   ├── rules/               TimeRules, WeekRules, StreakRules, ScheduleRules, ReviewRules, MonthRules,
│   │                        PlanRules, ReminderRules, CelebrationRules, FocusRules, ToneRules, HabitRules,
│   │                        OnboardingRules, OnboardingDraft, LifeClock, Progress, Ids, RankRules,
│   │                        LeadHabitRules, LifeMarkRules, MonthSummaryRules, WeekOverviewRules,
│   │                        MonthInsightRules, TaskRules, AlarmRules
│   ├── repository/          contratos y resultados tipados (un archivo por repositorio o sistema
│   │                        externo: ReminderScheduler, BatteryOptimization, SoundPlayer,
│   │                        FocusNotificationPoster, DebugTools)
│   ├── usecase/             las excepciones de §3.3 (RescheduleReminders, ReminderActions)
│   └── time/                DateProvider.kt, Ticker.kt (cuenta atrás del enfoque)
│
├── data/                    NÚCLEO. Implementaciones
│   ├── local/               IsitekiDatabase, Entities, Daos, Converters, Migrations, TransactionRunner
│   ├── repository/          Room<Nombre>Repository.kt (un archivo por repositorio)
│   ├── preferences/         PreferencesStore (ajustes locales, no se sincronizan)
│   ├── reminders/           AlarmReminderScheduler, ReminderNotifier (AlarmManager y notificaciones),
│   │                        PowerBatteryOptimization (optimización de batería, D-038)
│   ├── sound/               SoundPoolPlayer (sonidos de las celebraciones)
│   ├── focus/               DataStoreFocusRepository (sesión de enfoque, D-032)
│   ├── mode/                DataMode (base real o de prueba)
│   └── time/                SystemDateProvider
│
├── reminders/               receptores del sistema (avisos, reinicio, hora y zona)
│
├── ui/                      NÚCLEO. Kit visual compartido, sin lógica
│   ├── theme/               Color, Type, Theme (Spacing, BorderWidth)
│   ├── components/          Components, ScreenHeader, SystemWindow, Pickers, HabitEditorSheet…
│   └── Format.kt            formato de fechas, horas y etiquetas
│
└── feature/                 una carpeta por feature (ver la tabla de abajo)
    ├── onboarding/          ├── today/      ├── plan/       ├── review/
    ├── month/               ├── prepare/    ├── character/  ├── settings/
    ├── focus/               └── tasks/
```

Una feature empieza con tres archivos y **se parte por responsabilidad** cuando pasa del límite de §6.3 (300 líneas por archivo). Los nombres siempre empiezan por el de la feature:

| Archivo | Qué lleva | ¿Siempre? |
| --- | --- | --- |
| `XFeature.kt` | registro, rutas y `Factory` del ViewModel (el único que toca `AppContainer`) | sí |
| `XScreen.kt` | punto de entrada de la pantalla: recoge el estado y reenvía eventos (`XActions`) | sí |
| `XViewModel.kt` | estado y eventos; llama al dominio y a los repositorios | sí |
| `XUiState.kt` | `XUiState`, filas `…Ui` y el estado efímero (`Transient`) | al crecer |
| `XRender.kt` | función pura `xUiState(...)`: datos del dominio → estado de la pantalla | al crecer |
| `XParts.kt`, `XPages.kt`, `X<Bloque>.kt` | trozos de la pantalla (cabecera, filas, pestañas, hojas, pasos, celebración) | al crecer |

Ejemplos de hoy: `today/` (`TodayScreen`, `TodayPages`, `TodayParts`, `TodayHabitRow`, `TodayPlanParts`, `TodayCelebration`, `TodayRender`, `TodayUiState`), `onboarding/` (un archivo por grupo de pasos: `OnboardingStepsProfile`, `…Habits`, `…Schedule`, `…Final`) y `settings/` (`SettingsRows`, `SettingsDialogs`, `SettingsDebugSection`). Las partes son `internal` o `private` y no se usan desde otra feature: si dos features necesitan lo mismo, va a `ui/components`.

- No hay carpeta envolvente `core/`: el núcleo **son** `domain`, `data` y `ui`. Añadirla obligaría a cambiar todos los imports sin ganar nada.
- Las features futuras siguen el mismo patrón, tengan pantalla o no: `feature/duel/`, `feature/focus/`.
- Los tests replican el árbol en `app/src/test/java/com/isiteki/app/`, más `testing/` para fakes y fixtures compartidos.

---

## 3. Capas: responsabilidades y dependencias

### 3.1 Quién puede importar a quién

| Paquete | Puede importar | No puede importar |
| --- | --- | --- |
| `domain` | Kotlin, `kotlinx.datetime`, `Flow` (solo en `repository/`), `java.util`/`java.security`/`java.text` | `android.*`, `androidx.*`, `data`, `ui`, `feature`, `navigation` |
| `data` | `domain`, Room, DataStore, AlarmManager y notificaciones | `ui`, `feature`, `navigation` |
| `ui` (kit) | Compose, `domain.model`, `domain.rules` (solo tipos, p. ej. `DayStatus`) | `data`, `feature`, `domain.repository` |
| `feature/x` | `domain`, `ui`, `navigation`; `AppContainer` **solo** en `XFeature.kt` | `data.*`, cualquier otra `feature/y` |
| `navigation` y raíz | todo | — |

Estas reglas las comprueba un test (`ArchitectureTest`, §7.4): un agente que las rompa lo ve en rojo sin que nadie tenga que revisarlo.

### 3.2 `domain`: dónde vive la lógica

- **Regla = función pura** de nivel superior en `domain/rules/<Tema>Rules.kt`: sin estado, sin reloj, sin E/S. `today` siempre es parámetro.
- **Toda decisión de negocio**, por pequeña que sea, va aquí: qué se muestra, qué se permite, cuánto vale, qué se escribe. Prueba rápida: *si cambiar ese número o ese `if` cambiaría el comportamiento del producto, es dominio*.
- Los límites y constantes (`ONBOARDING_MAX_HABITS`, `MEMORABLE_MOMENT_MAX`) se definen una vez en `domain/rules` y el resto los importa.
- Excepción aceptada: los nombres de catálogo (`Area.displayName`, `HabitType.displayName`, títulos de `HabitTemplates`) son datos del dominio. Cualquier otro texto de pantalla va en la capa de presentación.
- Cualquier cambio en `domain/rules` se revisa con Codex en el nivel **más capaz** (AGENTS.md).

### 3.3 Casos de uso: no, salvo una excepción

**No hay capa de casos de uso.** Un `class MarcarHabitoUseCase` que solo llama al repositorio es ruido. El reparto es:

- **Decidir** → función pura en `domain/rules` (devuelve un resultado o un *plan*: p. ej. `reviewCorrections(...)` devuelve `ReviewChanges`).
- **Ejecutar de forma atómica** → método del repositorio: carga, llama a la función de dominio, persiste el plan en una transacción y devuelve un resultado tipado.
- **Componer para pantalla** → ViewModel: `combine` de Flows + llamada a una función de dominio + mapeo a `UiState`.

Se crea un caso de uso (`domain/usecase/<Verbo><Cosa>.kt`, una clase con `suspend operator fun invoke`) **solo si se cumplen las dos condiciones**: coordina dos o más repositorios o un repositorio y un sistema externo (red, alarmas), **y** no puede ser una única transacción local. El primero fue `RescheduleReminders` (avisos, D-029); después vendrán la sincronización y el duelo.

### 3.4 Repositorios

- **Contrato en `domain/repository`**, implementación `Room<Nombre>Repository` en `data/repository`. Los ViewModels solo ven la interfaz.
- **Lecturas**: `observeX(): Flow<...>` de modelos de dominio. Un agregado = **una sola consulta observable** (nada de `combine` de dos tablas en el repositorio: emite estados intermedios).
- **Escrituras**: una función `suspend` por operación de negocio (`setDone`, `confirm`, `archive`), atómica, que **revalida las reglas con el hoy vigente dentro de la transacción** y devuelve un `sealed interface` (`LogResult`, `ReviewResult`...).
- El repositorio **no decide**: traduce filas ↔ modelos, aplica el plan que devuelve `domain` y rellena las columnas de sync. Si en un repositorio aparece un `if` de negocio, se extrae a `domain/rules`.
- Lectura común: las pantallas que necesitan «todo el progreso» (Hoy, Mes, Personaje) usan `JournalRepository.observe(): Flow<Journal>` (`today`, `profile`, `habits`, `logs`, `reviews`) en lugar de repetir el mismo `combine` de 5 Flows en cada ViewModel. Se carga todo el historial en memoria: aceptado para 2 usuarios (unas 2 000 filas por año).

### 3.5 Contrato de los ViewModel

```kotlin
data class TodayUiState(          // inmutable, con valores por defecto = estado de carga
    val loading: Boolean = true,
    val habits: List<TodayHabit> = emptyList(),
    val notice: TodayNotice? = null,   // efecto de un solo uso (ver abajo)
)

class TodayViewModel(private val dates: DateProvider, journal: JournalRepository, private val logs: HabitLogRepository) : ViewModel() {
    val state: StateFlow<TodayUiState> = /* combine(...) */ .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TodayUiState())
    fun toggle(habitId: String) { /* evento */ }
    fun onNoticeShown() { /* consume el efecto */ }
}
```

- **Un único `val state: StateFlow<XUiState>`**, `data class` inmutable, solo con tipos listos para pintar. Ni entidades de Room ni `Flow` dentro del estado.
- **Eventos = funciones públicas con nombre de verbo** (`toggle`, `confirm`, `setName`). No hay clase `sealed Event` ni reductor: eso es MVI completo y aquí no compensa.
- **Efectos de un solo uso = campo anulable del estado + función que lo consume** (`notice` + `onNoticeShown()`, `finished` en el onboarding). Sin `Channel` ni `SharedFlow`: el estado sobrevive a la rotación y se puede testear leyendo `state.value`. La navegación se dispara desde la pantalla al observar ese campo.
- El ViewModel **no contiene reglas**: llama a `domain/rules` y mapea. Puede formatear con las funciones puras de `ui/Format.kt`.
- Dependencias por constructor, **solo interfaces de `domain`** (más `SavedStateHandle` si hay argumentos de ruta). Nunca `Context`, `AppContainer` ni DAOs.
- Protección de doble toque: guarda **síncrona** antes de lanzar la corrutina (como `confirm()` en la revisión).
- Toda llamada de escritura captura las excepciones inesperadas, relanza `CancellationException` y deja la pantalla en un estado recuperable (patrón de `MorningReviewViewModel.confirm`).

### 3.6 Fechas y reloj

- `DateProvider` (`domain/time`) es la **única** puerta al reloj: `today: StateFlow<LocalDate>` para pintar, `currentDate()` para decidir en el instante de un toque o dentro de una transacción, `nowMillis()` solo para auditoría (`created_at`, `updated_at`).
- Prohibido fuera de `data/time`: `java.time.*.now()`, `Clock.System`, `System.currentTimeMillis()` (lo comprueba `ArchitectureTest`).
- El «día» es siempre `LocalDate` del dispositivo, guardado como TEXT `YYYY-MM-DD`. Los instantes UTC nunca deciden a qué día pertenece algo (D-001).
- Una pantalla fija la fecha **al tocar** y el repositorio la revalida **al escribir** (D-003, D-010); fuera de la revisión solo se acepta hoy (`checkTodayLog`, D-014).
- En tests se usa siempre `FakeDateProvider`. `SystemDateProvider` lanza un bucle que nunca se cancela: ningún test crea un `AppContainer`.

### 3.7 Descartado de forma explícita

| Opción | Por qué no (ahora) | Cuándo reconsiderar |
| --- | --- | --- |
| Multi-módulo Gradle | Un módulo compila rápido y las fronteras las vigila `ArchitectureTest` | Si el build incremental pasa de ~1 min o entra un tercer desarrollador |
| Hilt o Koin | 4 repositorios y 6 ViewModels: `AppContainer` son 40 líneas legibles; KSP extra y magia que un agente no ve | Más de ~15 dependencias o ámbitos por pantalla |
| MVI completo (intents, reductor, efectos por canal) | Triplica los archivos por pantalla sin evitar ningún bug que tengamos | — |
| Casos de uso de una línea | Ver §3.3 | Sync y duelo |
| Mappers `domain` → modelos de UI en archivos aparte | El `UiState` y su mapeo viven junto al ViewModel | Si un mapeo se reutiliza en 2 features: pasa a `domain/rules` |
| `strings.xml` para toda la UI | App en un solo idioma para 2 personas; ver §6.4 | Segundo idioma |
| detekt | Ver §6.7 | — |
| Navegación con rutas tipadas (serialización) | Añade un plugin y una dependencia para 5 rutas con 1 argumento | Más de ~3 rutas con argumentos |

---

## 4. Recetas

### 4.1 Mecanismo de registro

Cada feature expone **un objeto** con su entrada de navegación y su fábrica de ViewModels. La app solo conoce la lista.

```kotlin
// navigation/Feature.kt
interface Feature {
    /** Pestaña de la barra inferior, o null si no tiene. */
    val tab: Tab? get() = null
    /** Registra sus destinos. Vacío si la feature no tiene pantalla. */
    fun register(graph: NavGraphBuilder, nav: Navigator) {}
    /** Arranque sin pantalla (p. ej. programar un recordatorio). Se llama en IsitekiApp.onCreate. */
    fun onAppStart(container: AppContainer) {}
}

data class Tab(val route: String, val label: String, @DrawableRes val icon: Int)

class Navigator(private val controller: NavHostController) {
    fun open(route: String) = controller.navigate(route) { launchSingleTop = true }
    fun backTo(route: String) { controller.popBackStack(route, inclusive = false) }
    fun replace(from: String, to: String) = controller.navigate(to) { popUpTo(from) { inclusive = true } }
}
```

```kotlin
// navigation/Routes.kt: única fuente de rutas; así las features se enlazan sin importarse
object Routes {
    const val ONBOARDING = "onboarding"
    const val TODAY = "today"
    const val MONTH = "month"
    const val CHARACTER = "character"
    const val REVIEW_DATE_ARG = "date"
    const val REVIEW = "review/{$REVIEW_DATE_ARG}"
    fun review(target: LocalDate) = "review/$target"
}
```

```kotlin
// Features.kt: el orden de la lista es el orden de las pestañas
val Features: List<Feature> = listOf(OnboardingFeature, TodayFeature, ReviewFeature, MonthFeature, CharacterFeature)
```

```kotlin
// feature/today/TodayFeature.kt
object TodayFeature : Feature {
    override val tab = Tab(Routes.TODAY, "HOY", R.drawable.ic_tab_today)

    val Factory = viewModelFactory {
        initializer { val c = container(); TodayViewModel(c.dateProvider, c.journalRepository, c.habitLogRepository) }
    }

    override fun register(graph: NavGraphBuilder, nav: Navigator) {
        graph.composable(Routes.TODAY) { TodayScreen(onOpenReview = { nav.open(Routes.review(it)) }) }
    }
}
```

`container()` es `fun CreationExtras.container(): AppContainer`, definida en `AppContainer.kt`. La pantalla pide su ViewModel con `viewModel(factory = TodayFeature.Factory)`. `IsitekiNavHost` hace `Features.forEach { it.register(this, navigator) }` y pinta las pestañas con `Features.mapNotNull { it.tab }`. **Desaparece `ui/AppViewModelProvider.kt`**: ya no hay un archivo central que todas las features editen.

### 4.2 Cómo añadir una feature

Ejemplo: `habits` (gestión de hábitos).

| # | Qué | Dónde | ¿Siempre? |
| --- | --- | --- | --- |
| 1 | Reglas nuevas como funciones puras **+ tests** | `domain/rules/…Rules.kt`, `test/…/domain/rules/` | Solo si hay reglas nuevas |
| 2 | Operación de datos nueva: método en el contrato + implementación + test | `domain/repository/`, `data/repository/`, `test/…/data/` | Solo si escribe o lee algo nuevo |
| 3 | Tabla nueva: lista de §5.2 y línea en `AppContainer` si hay repositorio nuevo | `data/local/`, `AppContainer.kt` | Solo si hay tabla nueva |
| 4 | Carpeta `feature/habits/` con `HabitsViewModel.kt` (+ `UiState`), `HabitsScreen.kt` y `HabitsFeature.kt` | `feature/habits/` | **Sí** |
| 5 | Ruta | `navigation/Routes.kt` (1 línea) | Si tiene pantalla |
| 6 | Registro | `Features.kt` (1 palabra) | **Sí** |
| 7 | Test del ViewModel | `test/…/feature/habits/HabitsViewModelTest.kt` | **Sí** |
| 8 | Enlace desde otra pantalla: `nav.open(Routes.HABITS)` en el `XFeature.kt` de origen | `feature/<origen>/XFeature.kt` | Si se abre desde otra |

Una feature de solo lectura sobre datos existentes toca **3 sitios**: su carpeta, `Routes.kt` y `Features.kt`. Antes de empezar: si la idea viene del buzón, necesita aprobación humana y su decisión en `DECISIONS.md` (AGENTS.md).

### 4.3 Cómo eliminar una feature

1. Quitarla de `Features.kt`.
2. Borrar `feature/<nombre>/` y `test/…/feature/<nombre>/`.
3. Borrar sus rutas de `Routes.kt`. **El compilador señala** cada pantalla que enlazaba con ella: se quita ese enlace.
4. Borrar de `domain/rules` y de los repositorios lo que solo usaba esa feature (el IDE lo marca como no usado), con sus tests.
5. **Las tablas no se borran con la feature.** Los datos son del usuario y se sincronizan. Una tabla solo se elimina con una decisión en `DECISIONS.md` y una migración (§5.1).
6. Actualizar `AGENTS.md` (roadmap y estado) y registrar la decisión.

---

## 5. Datos

### 5.1 Migraciones de Room

Situación: versión 2 (`IsitekiDatabase.VERSION`), esquemas exportados en `app/schemas/` y **migraciones reales desde 2026-12-08** (D-012, que precisa D-009): ya no hay `fallbackToDestructiveMigration`; una versión sin migración hace fallar la apertura en lugar de borrar los datos.

**Reglas:**

- Todo cambio de entidad sube `version` en 1 y el JSON generado en `app/schemas/` **se commitea en el mismo commit**.
- Las migraciones viven en `data/local/Migrations.kt`: `val ALL_MIGRATIONS: Array<Migration>` y la base se construye con `.addMigrations(*ALL_MIGRATIONS)`. Se prefiere `AutoMigration` si el cambio es solo aditivo; `Migration` manual si hay que transformar datos.
- Una migración publicada **no se edita**: se corrige con otra.

**Andamiaje** (hecho en el paso 18 del plan):

- `androidTest` con `room-testing`; el plugin de Room copia `app/schemas` a sus assets.
- `MigrationTest`: con `MigrationTestHelper` crea la base en la versión 2 con datos de ejemplo, migra hasta la última y valida el esquema. Con `ALL_MIGRATIONS` vacío el test ya existe y pasa; cada migración nueva añade su caso.

**Congelación** (momento en que se quita el fallback destructivo y toda subida de versión exige migración + test): **aplicada el 2026-12-08** (paso 20, D-012), adelantando la del primer APK firmado que fijaba D-009.

### 5.2 Entidades

Lista de comprobación para una tabla sincronizable nueva:

- `id` TEXT como clave primaria. UUIDv5 determinista (`Ids.kt`) si la fila tiene clave natural (hábito + día); UUIDv4 si no.
- `@Embedded val sync: SyncColumns` e `Index("sync_status")`.
- Índice **único** sobre la clave natural. Claves foráneas **sin CASCADE**.
- Días como `LocalDate` → TEXT `YYYY-MM-DD`; nombres de columna en `snake_case` con `@ColumnInfo`.
- Función `toDomain()` junto a la entidad. Los modelos de dominio **no** llevan columnas de sync.
- Añadirla al orden de subida del contrato de sync (D-001, punto 3) y decidir su regla de conflicto.
- Los ajustes solo locales (que no deben viajar al otro dispositivo) van en `PreferencesStore`, no en Room.

`Entities.kt` y `Daos.kt` siguen siendo un archivo cada uno mientras no pasen de 300 líneas; al superarlas se parten por tabla.

### 5.3 DAOs

- Interfaces (los tests las sustituyen por fakes). Sin lógica: una consulta por método.
- Convención de nombres ya en uso: `observe*` devuelve `Flow`; `get*` es `suspend` y **filtra** `is_deleted = 0`; `find*` es `suspend` e **incluye tombstones** (para reutilizar la fila); `upsert`/`insert` para escribir.
- **Nunca `@Delete` ni `DELETE FROM`.**
- Un agregado con varias tablas (hábito + programaciones) se lee con una sola consulta `@Transaction` + `@Relation`.

### 5.4 Transacciones

- Toda operación que **lee y después escribe**, o que escribe **más de una fila**, va dentro de `TransactionRunner.inTransaction { }`. Los DAOs no abren transacciones por su cuenta.
- Dentro de la transacción: se lee el reloj **una vez** al principio (`today`, `now`), se revalidan las reglas, se escribe. Nada de red ni esperas.
- Un rechazo de negocio **devuelve** un resultado (`return@inTransaction LogResult.Rejected(...)`) antes de escribir nada. Lanzar una excepción queda para errores reales, y deshace todo.
- **`IMMEDIATE`**: `inTransaction` debe tomar el bloqueo de escritura al empezar, para que dos «comprobar y escribir» simultáneos no se pisen (doble onboarding, doble confirmación). **Verificado el 2026-12-08 en el código fuente de Room 2.8.5** (`room-runtime-android-2.8.5-sources.jar`, `androidMain/androidx/room/RoomDatabase.android.kt`): `withTransaction` llama a `beginTransaction()` → `internalBeginTransaction()`, que con WAL (el modo por defecto, `JournalMode.AUTOMATIC`) usa `beginTransactionNonExclusive()` (`BEGIN IMMEDIATE`) y sin WAL `beginTransaction()` (`BEGIN EXCLUSIVE`); en los dos casos el bloqueo de escritura se toma al empezar. Además, su KDoc garantiza que «Room will only perform at most one transaction at a time»: las demás esperan en cola en el ejecutor de transacciones. Por eso **el paso 19 no se aplica** y `RoomTransactionRunner` sigue usando `withTransaction`. Vale mientras la base no se configure con un `SQLiteDriver` (`setDriver`), que cambia esa ruta: si algún día se añade, se revisa. `RoomContractTest` (doble onboarding y doble confirmación) lo comprueba en el dispositivo.

### 5.5 Tombstones y sync

- Toda escritura local usa `SyncColumns.new(now)` o `sync.touched(now)`: deja `sync_status = PENDING` y actualiza `updated_at`. Nunca se construyen esas columnas a mano.
- Borrar = `touched(now, deleted = true)`. Volver a crear lo mismo = reutilizar la fila (`find*` + `touched(now, deleted = false)`), nunca insertar otra.
- `server_revision` y `SYNCED` solo los escribirá el cliente de sync (Fase 3), que vivirá en `data/sync/` y se lanzará desde un caso de uso.
- El servidor no guarda nivel ni racha: siempre se recalculan en el cliente con `domain/rules` (D-001, punto 6).

---

## 6. Estándares de código

### 6.1 Idioma (lo que ya se hace)

| Qué | Idioma |
| --- | --- |
| Identificadores (clases, funciones, variables, columnas, rutas) | Inglés |
| Comentarios y KDoc | Español |
| Textos de pantalla | Español |
| Nombres de tests | Español, entre comillas invertidas |
| Documentación (`docs/`, `AGENTS.md`) | Español |
| Commits | Inglés, convencionales |

### 6.2 Nombres

- Feature `x`: `XFeature`, `XScreen`, `XContent` (privado), `XViewModel`, `XUiState`.
- Reglas: `<Tema>Rules.kt` con funciones en minúscula (`checkLog`, `computeStreak`). Predicados `is…`/`can…`/`any…`.
- Resultados: `<Cosa>Result` con casos `Ok`, `Rejected(reason)`, etc. Motivos como `enum`.
- Datos: `<Nombre>Entity`, `<Nombre>Dao`, `Room<Nombre>Repository`. Fakes: `Fake<Nombre>`.
- Constantes `UPPER_SNAKE`; valores privados de nivel superior en `PascalCase` (`QuickSleep`), como ya se hace.

### 6.3 Tamaño y comentarios

- Archivo: máximo orientativo **300 líneas**. Función: **40 líneas**; composable: **60**. Línea: **140 caracteres**. Si se supera, se parte; no se pide permiso para partir.
- Un archivo puede agrupar tipos pequeños del mismo tema (`Models.kt`, `Components.kt`). Un repositorio, un ViewModel o una pantalla van en su propio archivo.
- Comentarios: explican **por qué** y citan la decisión (`D-003`). KDoc en toda función pública de `domain` y en todo contrato de repositorio. No se comenta lo que el código ya dice.

### 6.4 Textos de UI

- **No se migra a `strings.xml`**: un solo idioma, 2 usuarios, y los literales junto al composable son más fáciles de leer y de cambiar por un agente. En `strings.xml` va solo lo que Android necesita fuera de Compose: `app_name` y, cuando lleguen, los textos de notificaciones y canales.
- Los literales viven en la capa de presentación: en la pantalla, o en `ui/Format.kt` si se repiten. Nunca en `data`. En `domain`, solo la excepción de §3.2.
- Los mensajes derivados de un resultado de dominio (`LogCheck`, `OnboardingError`) se resuelven con una función `when` exhaustiva y sin `else`, para que añadir un caso obligue a escribir su texto.
- Convenciones de tono ya en uso: etiquetas de sistema en mayúsculas con prefijo `// `; números y unidades en mono.

### 6.5 Errores

- **Esperado** (regla de negocio, validación) → valor: `sealed interface` o `Set<Error>`. La UI lo traduce con un `when` exhaustivo.
- **Bug del programador** → `require`/`check` en `domain` (p. ej. XP negativa). No se capturan.
- **Inesperado** (E/S, base de datos) → excepción. Se captura **una vez**, en el ViewModel que lanzó la escritura; se relanza `CancellationException`; se muestra un aviso y la pantalla queda reintentable.
- Prohibido: `catch` vacío, `runCatching` que se trague la cancelación, `!!` fuera de tests (se admite justo después de una comprobación explícita y visible).

### 6.6 Corrutinas, Flows y Compose

Corrutinas y Flows:

- Los ViewModels usan `viewModelScope`. `appScope` solo en `AppContainer`, para lo que vive con el proceso. Prohibido `GlobalScope` y `runBlocking` (salvo tests).
- Las funciones `suspend` de los repositorios son seguras desde el hilo principal (Room ya cambia de hilo). Los ViewModels no eligen `Dispatchers`.
- Estado: `combine(...)` + `stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), inicial)`. La UI recoge con `collectAsStateWithLifecycle()`.
- `first()` sobre un Flow de datos solo para cargar a propósito una foto fija (el borrador de la revisión), con un comentario que lo diga.

Compose:

- **Dos niveles por pantalla**: `XScreen(…, viewModel)` obtiene el ViewModel, recoge el estado y conecta la navegación; `XContent(state, onEvento…)` es privado y **sin estado**: no recibe el ViewModel ni lo pasa a sus hijos.
- Estado elevado: `remember` solo para estado puramente visual (scroll, foco, animación).
- Todo composable público acepta `modifier: Modifier = Modifier`.
- **Sin lógica**: nada de `if` de negocio, sumas de XP ni comparaciones de fechas en un composable.
- Estilo (AGENTS.md): colores solo de `IsitekiColors`, tamaños de `Spacing` y `BorderWidth`, tipografía de `MaterialTheme.typography`. Fuera de `ui/theme` están prohibidos `Color(0x…)`, `RoundedCornerShape`, `CircleShape`, `drawCircle`, `drawArc` y `drawOval` (lo comprueba `ArchitectureTest`). Los números van en JetBrains Mono.
- **Previews: opcionales.** Se permite un `@Preview` privado por `XContent` con un estado de ejemplo. No se exigen: los agentes no los ven y se quedan obsoletos.

### 6.7 Lint y formato

- **ktlint: sí.** Da formato automático y resuelve discusiones de estilo sin reglas que mantener. Configuración mínima en `.editorconfig`:

  ```ini
  root = true
  [*.{kt,kts}]
  ktlint_code_style = android_studio
  max_line_length = 140
  ij_kotlin_allow_trailing_comma = true
  ij_kotlin_allow_trailing_comma_on_call_site = true
  ktlint_function_naming_ignore_when_annotated_with = Composable
  ```

  Más cuatro reglas desactivadas porque chocan con el estilo existente: `filename`, `blank-line-between-when-conditions`, `class-signature` y `function-signature` (ver el propio `.editorconfig`).

  Integrado en Gradle con el plugin `org.jlleitschuh.gradle.ktlint` 15.0.0 y ktlint 1.8.0, comprobado con Kotlin 2.5 y AGP 9.5 (`ktlintCheck` dentro de `check`, `ktlintFormat` para arreglar).
- **detekt: no.** Sus reglas de complejidad dan falsos positivos con Compose, exige mantener un archivo de configuración largo y lo que nos importa de verdad (dependencias entre capas, reloj, estilo visual) lo cubre mejor `ArchitectureTest`, que son ~60 líneas sin dependencias nuevas.
- **Android Lint** (`lintDebug`): se ejecuta al cerrar cada hito, no en cada commit.

---

## 7. Estándares de tests

### 7.1 Qué es obligatorio por capa

| Capa | Obligatorio | Tipo |
| --- | --- | --- |
| `domain/rules` | **Toda** función pública: caso normal, límites y los casos de AGENTS.md (cambio de día y de zona, semanas que cruzan mes y año, hábito editado o archivado, días sin hábitos, datos vacíos) | JVM puro |
| `data/repository` | Cada escritura: camino feliz, cada rechazo, **que un rechazo no escribe nada**, columnas de sync (`PENDING`, tombstone, fila reutilizada) | JVM con `FakeDatabase` |
| `feature/*` (ViewModel) | Estado inicial, cada evento, cada efecto de un solo uso, doble toque y cambio de día | JVM con fakes y `FakeDateProvider` |
| Composables | Nada obligatorio | — |
| Arquitectura | `ArchitectureTest` en verde | JVM |

Regla de oro: **todo bug arreglado deja un test** con el caso que fallaba.

### 7.2 Nombres y organización

- Un archivo `<Sujeto>Test.kt` por archivo de producción, en el mismo paquete (`feature/today/TodayViewModelTest.kt`). Así, borrar una feature borra sus tests sin tocar otros.
- Nombre del test: frase en español entre comillas invertidas que describe el comportamiento (`` `un domingo fallado cerrado el lunes gasta el escudo de la semana anterior` ``).
- Aserciones con Truth. Corrutinas con `runTest`. Fechas fijas de `Fixtures.kt`; nunca la fecha real.
- Fakes y fixtures compartidos en `test/…/testing/` (`FakeDateProvider`, `FakeDatabase`, `Fixtures`).

### 7.3 Fakes frente a Room real

- **`FakeDatabase` se mantiene** para los tests de repositorio y de ViewModel: son rápidos, no necesitan dispositivo y los agentes los ejecutan en cada cambio. Regla: cuando cambia un DAO, `FakeDatabase` cambia en el mismo commit.
- **Tests instrumentados: sí, pocos**, para lo que un fake no puede demostrar. Se ejecutan con `connectedDebugAndroidTest` en el móvil **al cerrar un hito o al tocar `data/local`**, no en cada commit, siempre con `-Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true` para que Gradle no desinstale la app ni borre sus datos (comandos de limpieza en `AGENTS.md`, Stack). Primera ejecución en el dispositivo: 2026-12-11, 14 de 14 (D-038):
  1. `MigrationTest` (§5.1).
  2. `RoomContractTest`, con Room real en memoria: índices únicos y claves foráneas, vuelta atrás real de `confirm` si falla a mitad, dos `completeOnboarding` simultáneos crean **un** perfil, dos `confirm` simultáneos dan un `Ok` y un `Rejected`, y `observeHabits` no emite hábitos sin programación.
- **Sin tests de UI Compose** por ahora: las pantallas no tienen lógica. Se reconsidera si aparece un bug de UI que se repita.

### 7.4 `ArchitectureTest`

Test JVM que recorre `src/main/java` como texto y falla con el archivo y la línea culpables. Esqueleto:

```kotlin
class ArchitectureTest {
    private val root = File("src/main/java/com/isiteki/app")
    private fun sources(dir: String) = File(root, dir).walkTopDown().filter { it.extension == "kt" }
    private fun assertNone(files: Sequence<File>, forbidden: Regex) {
        val hits = files.flatMap { f -> f.readLines().mapIndexedNotNull { i, l -> if (forbidden.containsMatchIn(l)) "${f.path}:${i + 1}" else null } }.toList()
        assertThat(hits).isEmpty()
    }

    @Test fun `domain no depende de android ni de otras capas`() =
        assertNone(sources("domain"), Regex("""^import (android|androidx|com\.isiteki\.app\.(data|ui|feature|navigation))"""))

    @Test fun `las features no importan data ni otras features`() =
        File(root, "feature").listFiles()!!.forEach { dir ->
            assertNone(dir.walkTopDown().filter { it.extension == "kt" },
                Regex("""^import com\.isiteki\.app\.(data\.|feature\.(?!${dir.name}\.))"""))
        }
    // + data no importa ui/feature · solo data/time lee el reloj · formas y colores prohibidos fuera de ui/theme
}
```

---

## 8. Definition of Done

### 8.1 Por cada commit

- [ ] Compila y `.\gradlew.bat testDebugUnitTest` pasa (incluye `ArchitectureTest`).
- [ ] `ktlintCheck` en verde.
- [ ] Un solo propósito por commit; el mensaje dice qué y por qué.

### 8.2 Por cada PR o hito

- [ ] `.\gradlew.bat testDebugUnitTest assembleDebug` en verde (verificación oficial de AGENTS.md) y `lintDebug` sin errores nuevos.
- [ ] Tests nuevos según §7.1. Si se tocó `data/local`: versión subida, esquema exportado y commiteado, y tests instrumentados ejecutados en el móvil.
- [ ] Ninguna regla de negocio fuera de `domain/rules`.
- [ ] Estilo visual respetado y probado en el dispositivo si cambió una pantalla.
- [ ] Sin `TODO` sin dueño, sin código muerto, sin dependencias nuevas no justificadas en el PR.
- [ ] Documentación al día: `DECISIONS.md` si hubo una decisión; `AGENTS.md` (roadmap, estado) si cambió el contexto; este archivo si cambió una convención.
- [ ] Nada del buzón de ideas implementado sin aprobación.
- [ ] El PR enumera qué no se pudo verificar (p. ej. «no probado en dispositivo»).

### 8.3 Git

- Ramas desde `main`: `feat/…`, `fix/…`, `refactor/…`, `docs/…`, `chore/…`, `test/…`. No se commitea directamente en `main`; se entra por PR.
- Commits convencionales en inglés, en imperativo: `tipo(ámbito): resumen`. Tipos: `feat`, `fix`, `refactor`, `test`, `docs`, `chore`. Ámbitos: `domain`, `data`, `ui`, `nav`, `build` o el nombre de la feature (`today`, `review`…).
- Un refactor que mueve archivos no cambia comportamiento en el mismo commit.

### 8.4 Cuándo pedir revisión a Codex

| Situación | Nivel de modelo (AGENTS.md) |
| --- | --- |
| Cualquier cambio en `domain/rules` | Más capaz, esfuerzo alto |
| Cambio de esquema, de migraciones, de transacciones o del contrato de sync | Más capaz |
| Cierre de fase o de bloque; integración grande (Supabase, duelo) | Más capaz (auditoría completa) |
| Feature nueva antes de implementarla: casos límite y balance | Más capaz si afecta a XP, racha o duelo; por defecto si no |
| PR normal de UI, refactor o tests | Por defecto |
| Renombrados, textos, formato | No hace falta; eficiente si se quiere una segunda lectura |

La opinión de Codex es un aporte; decide el equipo humano.

---

## 9. Plan de migración

> **Estado: COMPLETADO el 2026-12-08** en la rama `refactor/arquitectura`. Se aplicaron los 27 pasos salvo el 19 (no necesario, ver §5.4). Adaptaciones: en el paso 25 un test destapó un bug de la cuadrícula del mes (un hábito archivado el mismo día del alta y sin registros ocupaba fila), arreglado en un commit `fix(month)` aparte; en el paso 26 `checkLog` se mantiene como regla general de la ventana de 2 días, que la revisión sigue usando para ayer en `planReviewWrites`, y Hoy (`setDone`) valida con la función nueva `checkTodayLog` (D-014). La tabla se conserva como registro.

27 pasos. Cada uno es **un commit** que compila y pasa los tests. Salvo que se indique una dependencia, son independientes dentro de su bloque; el orden recomendado es el de la lista. Las referencias «H-n» son los hallazgos de `docs/reports/analisis-estado-actual.md`, sección 3.

Marcas: **◆** toca `domain/rules` → revisión de Codex en el nivel más capaz. **⛔ D-n** bloqueado hasta la decisión humana n de §10.

### Bloque A · Andamiaje (sin cambios de comportamiento)

| # | Commit | Qué | Archivos |
| --- | --- | --- | --- |
| 1 | `docs: adopt architecture standards` ⛔ D-6 | Enlazar este documento desde `AGENTS.md` y `CLAUDE.md`; marcar `docs/plans/fase2-bloque1.md` como **histórico** (onboarding de 5 pasos y «Mes placeholder» sustituidos por D-006, D-008 y D-009) | `AGENTS.md`, `CLAUDE.md`, `docs/plans/fase2-bloque1.md` |
| 2 | `chore(build): add ktlint and editorconfig` ⛔ D-7 | `.editorconfig` de §6.7, ktlint en Gradle y formateo único (hoy hay 11 líneas de más de 140 caracteres en 10 archivos) | `.editorconfig`, `gradle/libs.versions.toml`, `build.gradle.kts`, `app/build.gradle.kts`, archivos reformateados |
| 3 | `test: add architecture test` | `ArchitectureTest` con las reglas que **ya** se cumplen: pureza de `domain`, `data` sin `ui`, reloj solo en `data/time` | `app/src/test/…/ArchitectureTest.kt` |
| 4 | `refactor: extract AppContainer and DateProvider` | `AppContainer` a su archivo, con `CreationExtras.container()`; `DateProvider` a `domain/time/`; contratos de `Repositories.kt` a un archivo por repositorio | `IsitekiApp.kt`, `AppContainer.kt`, `domain/time/DateProvider.kt`, `domain/repository/*`, imports |
| 5 | `refactor(data): split Room repositories by file` | Un archivo por repositorio; los ayudantes compartidos (`combineHabits`, `loadHabit`, `writeLog`) a `data/repository/Shared.kt` | `data/repository/*` |
| 6 | `refactor(ui): move screens to feature packages` | `ui/screens/<x>` → `feature/<x>` con `git mv`; solo cambian paquetes e imports. Borrar `notifications/.gitkeep` | `feature/**`, `IsitekiNavHost.kt`, `AppViewModelProvider.kt`, tests de `ui/` |
| 7 | `refactor(nav): add feature registry` (tras 4 y 6) | `Feature`, `Tab`, `Navigator`, `Routes`, `Features.kt`; un `XFeature.kt` por feature con su `Factory`; `IsitekiNavHost` recorre el registro; se borra `AppViewModelProvider.kt`; `TARGET_ARG` pasa a `Routes`. Ampliar `ArchitectureTest` con las reglas de `feature`. Actualizar las rutas que cita `AGENTS.md` | `navigation/*`, `Features.kt`, `feature/*/XFeature.kt`, `feature/*/XScreen.kt`, `ArchitectureTest.kt`, `AGENTS.md` |
| 8 | `test: split view model tests by feature` (tras 6) | `ViewModelTest.kt` y `MonthCharacterViewModelTest.kt` → un test por ViewModel; `FakeDatabase`, `FakeDateProvider` y `Fixtures` a `testing/` | `app/src/test/**` |

### Bloque B · Lógica de negocio a `domain` (H-4, H-5, H-8, H-9, H-10)

| # | Commit | Qué | Archivos |
| --- | --- | --- | --- |
| 9 | `refactor(data): reuse domain reschedule` ◆ | `RoomHabitRepository.reschedule` carga las versiones, llama a `reschedule(...)` de `ScheduleRules.kt` y persiste la versión resultante de hoy. Una sola copia de la regla (H-4) | `RoomHabitRepository.kt`, `ScheduleRules.kt`, tests |
| 10 | `refactor(domain): move review decisions to rules` ◆ | Nuevas funciones puras: `reviewItems(habits, logs, target)` (programados ∪ con registro activo; hoy en `MorningReviewViewModel:103-111`) y `planReviewWrites(changes, habits, activeLogIds, target, today)` (qué altas y bajas se aplican; hoy en `confirm:255-267`). El cálculo de «día cerrado por revisión» de `setDone:210-214` pasa a un ayudante compartido (H-4) | `ReviewRules.kt`, `RoomMorningReviewRepository.kt`, `RoomHabitLogRepository.kt`, `MorningReviewViewModel.kt`, tests |
| 11 | `fix(today): show frozen xp and move sums to domain` ◆ | `xpOn(logs, date)` en `XpRules.kt`; `StreakInfo.shieldAvailable`; cada hábito cumplido muestra el `xpAwarded` de su registro, y `xpFor(type)` solo si aún no está hecho (H-4, H-5) | `XpRules.kt`, `TodayViewModel.kt`, tests |
| 12 | `fix(onboarding): single habit limit and whitespace duplicates` ◆ | `canAddTemplate(selectedCount)` en `OnboardingRules.kt`, usado por el ViewModel (adiós al límite duplicado); `normalizeTitle` (espacios colapsados + `trim`) para comparar duplicados y para guardar: «Leer  10» = «Leer 10» (H-4, H-10) | `OnboardingRules.kt`, `OnboardingViewModel.kt`, tests |
| 13 | `fix(domain): normalize moment without breaking characters` ◆ | `normalizeMoment` corta por grafemas (`java.text.BreakIterator`), no parte emojis y hace `trim` después de cortar; `MorningReviewViewModel.setMoment` usa la misma función en vez de `take(80)` (H-9) | `ReviewRules.kt`, `MorningReviewViewModel.kt`, tests |
| 14 | `fix(domain): ignore future-dated logs in progress` ◆ ⛔ D-5 | `computeProgress` descarta registros con fecha posterior a `today`, igual que ya hacen la racha y la cuadrícula; test del reloj que retrocede (H-8) | `Progress.kt`, tests |

### Bloque C · Datos (H-1, H-6, H-7)

| # | Commit | Qué | Archivos |
| --- | --- | --- | --- |
| 15 | `fix(data): observe habits with a single query` | `HabitDao.observeWithSchedules()` con `@Transaction` + `@Relation`; se elimina el `combine` de dos Flows; `FakeDatabase` lo imita con un único estado. No cambia el esquema (H-7) | `Daos.kt`, `Entities.kt`, `RoomHabitRepository.kt`, `FakeDatabase.kt`, tests |
| 16 | `refactor(data): add JournalRepository` (tras 7) | `Journal` y `JournalRepository.observe()`; Hoy, Mes y Personaje lo usan en lugar de 4 o 5 dependencias | `domain/repository/JournalRepository.kt`, `data/repository/RoomJournalRepository.kt`, `AppContainer.kt`, 3 ViewModels y sus `XFeature.kt`, tests |
| 17 | `fix(ui): handle unexpected write failures` | `TodayViewModel.toggle` y `OnboardingViewModel.start` capturan errores inesperados como ya hace `confirm` (hoy un fallo de base de datos deja el onboarding en `saving` para siempre); tests con un repositorio que lanza | `TodayViewModel.kt`, `OnboardingViewModel.kt`, tests |
| 18 | `test(data): add instrumented Room and migration tests` | Dependencias y runner de `androidTest`, esquemas como assets, `Migrations.kt` con `ALL_MIGRATIONS` vacío y enlazado, `MigrationTest` y `RoomContractTest` (§7.3) | `gradle/libs.versions.toml`, `app/build.gradle.kts`, `data/local/Migrations.kt`, `IsitekiDatabase.kt`, `app/src/androidTest/**` |
| 19 | `fix(data): take the write lock at transaction start` (tras 18; **solo si** falla el test de concurrencia) | `RoomTransactionRunner` pasa a transacción `IMMEDIATE` (H-6). **No aplicado**: Room ya toma el bloqueo al empezar (ver §5.4) | `IsitekiDatabase.kt` |
| 20 | `feat(data): require real migrations` (tras 18) ⛔ D-3 | Quitar `fallbackToDestructiveMigration`; nueva decisión en `DECISIONS.md` que precisa D-009 (H-1) | `IsitekiDatabase.kt`, `docs/DECISIONS.md`, `AGENTS.md` |
| 21 | `fix(build): restrict backups of personal data` ⛔ D-1 | Según lo decidido: `dataExtractionRules` + `fullBackupContent`, o `allowBackup="false"` (H-2) | `AndroidManifest.xml`, `res/xml/data_extraction_rules.xml`, `res/xml/backup_rules.xml` |

### Bloque D · UI y estilo (H-11)

| # | Commit | Qué | Archivos |
| --- | --- | --- | --- |
| 22 | `fix(month): draw not-scheduled cells with straight shapes` | Sustituir `drawCircle` (`MonthScreen.kt:220`) por un cuadrado de 2 dp; activar en `ArchitectureTest` la regla de formas y colores | `MonthScreen.kt`, `ArchitectureTest.kt` |
| 23 | `fix(onboarding): show review time in mono` | La hora (`OnboardingScreen.kt:89`) usa un estilo JetBrains Mono de `Type.kt` (se añade uno de ese tamaño si no existe) | `OnboardingScreen.kt`, `ui/theme/Type.kt` |
| 24 | `refactor(ui): make screen content stateless` | `OnboardingScreen` y `MorningReviewScreen` (`Editor` recibe hoy el ViewModel) se parten en `XScreen` + `XContent(state, callbacks)`; `notice` de Hoy pasa a `onNoticeShown()` | `OnboardingScreen.kt`, `MorningReviewScreen.kt`, `TodayScreen.kt`, `TodayViewModel.kt` |

### Bloque E · Tests que faltan y decisiones pendientes

| # | Commit | Qué | Archivos |
| --- | --- | --- | --- |
| 25 | `test: cover missing edge cases` | Datos vacíos; nivel 4 o más; racha y cuadrícula en semanas que cruzan el año; archivar el mismo día del alta; toques rápidos con emisiones retrasadas (`StandardTestDispatcher`), pendiente de la auditoría de Codex | `app/src/test/**` |
| 26 | `feat(domain): enforce today-only edits outside the review` ◆ ⛔ D-2 | Si se aprueba: `setDone` rechaza toda fecha distinta de `currentDate()` con un `LogCheck` nuevo, y `checkLog` deja de ser el camino de la revisión para ayer; decisión nueva que precisa D-003 y D-010. Si no se aprueba: solo KDoc en `setDone` y un test que fije el comportamiento actual (H-3) | `ReviewRules.kt`, `RoomHabitLogRepository.kt`, `TodayViewModel.kt`, `docs/DECISIONS.md`, `AGENTS.md`, tests |
| 27 | `docs: record human confirmation of ideas 2 and 5` ⛔ D-4 | Anotar en D-008 y en el buzón la confirmación explícita del equipo (o devolverlas a EN EVALUACIÓN) y el resto de decisiones tomadas en autonomía que lista `fase2-session-report.md` §4 | `docs/DECISIONS.md`, `docs/IDEAS_INBOX.md` |

**No se arregla a propósito:** `SystemDateProvider` con su bucle sin cancelar (H-12) se queda como está; la regla es que ningún test crea un `AppContainer` (§3.6). `PreferencesStore.notificationsEnabled` y WorkManager siguen sin uso hasta que se haga `feature/reminder`, que ya nacerá con la receta de §4.2 y el gancho `onAppStart`.

**Después del plan**, las tres features pendientes (recordatorio, animación del personaje, gestión de hábitos) se hacen con la receta de §4.2 sin tocar la estructura.

---

## 10. Decisiones que requieren aprobación humana

**Resueltas por el equipo el 2026-12-08** (se registran en `DECISIONS.md` en los pasos que las aplican):

| # | Resolución |
| --- | --- |
| D-1 | Solo traspaso entre dispositivos, sin copia en la nube (`dataExtractionRules` + `fullBackupContent`). |
| D-2 | Sí: «en Hoy solo se edita hoy» se impone en el dominio. |
| D-3 | Migraciones reales desde ya: se quita el fallback destructivo en cuanto exista el andamiaje (paso 18). |
| D-4 | Ideas 2 y 5 confirmadas de forma explícita. |
| D-5 | Los registros con fecha futura no dan XP hasta su día. |
| D-6 | Documento adoptado. |
| D-7 | Sí a ktlint (previa comprobación de compatibilidad), no a detekt. |

Propuesta original, para contexto:

| # | Decisión | Recomendación | Bloquea |
| --- | --- | --- | --- |
| D-1 | **`allowBackup`**: ¿los datos (sueño, momentos) pueden ir a la copia en la nube de Google? | **Nube no, traspaso entre dispositivos sí** (`dataExtractionRules` + `fullBackupContent`). Excluye los datos personales de la nube, pero cambiar de móvil no borra el progreso mientras no exista Supabase. `allowBackup="false"` es más simple, pero hasta que haya sync perder el móvil sería perderlo todo | Paso 21 |
| D-2 | **«En Hoy solo se edita hoy»**: ¿se impone en el dominio? | **Sí.** Hoy cualquier pantalla futura puede escribir en ayer saltándose la revisión. **Contradice en parte D-003 y D-010 (1)**: un toque a las 23:59:59 cuya escritura termine pasada la medianoche dejaría de aceptarse y se vería el aviso de «nuevo día». El coste es mínimo: esa marca se recupera en la revisión matutina, que existe para eso. Pedir antes la revisión de Codex (nivel más capaz) | Paso 26 |
| D-3 | **Migraciones reales frente a destructivas** | **Adelantar la congelación de D-009**: quitar el fallback en cuanto exista el paso 18 y, en todo caso, **antes de que la segunda persona instale la app**, sin esperar al APK firmado. Un APK de depuración con datos reales merece la misma protección. **Modifica D-009** | Paso 20 |
| D-4 | **Ideas 2 y 5** (aprobadas «en ausencia» según el informe de sesión) | **Confirmarlas.** Ya están implementadas, probadas y encajan con D-007 y D-008; revertirlas cuesta más que mantenerlas. Hace falta el sí explícito del equipo para cumplir el protocolo del buzón | Paso 27 |
| D-5 | **Registros con fecha futura** (reloj que retrocede): ¿cuentan para la XP? | **No hasta que llegue su día**, coherente con la racha y la cuadrícula. Es una regla de dominio nueva: se registra en `DECISIONS.md` | Paso 14 |
| D-6 | **Adoptar este documento**: estructura `feature/` + registro, y las convenciones de §6 a §8 | **Adoptarlo.** Cambia rutas que cita `AGENTS.md` (`ui/AppViewModelProvider` desaparece), por eso se pide el visto bueno antes del paso 1 | Pasos 1 y 7 |
| D-7 | **Añadir ktlint** (dependencia de build nueva) y no añadir detekt | **Sí a ktlint, no a detekt** (§6.7), previa comprobación de compatibilidad | Paso 2 |

Además, y fuera del alcance de la arquitectura, `fase2-session-report.md` §4 pide confirmar otras decisiones tomadas en autonomía (revisión en días sin hábitos, sueño asignado de D a D+1, máximo de 5 hábitos). Se recogen en el paso 27.

Los pasos 3 a 6, 8 a 13, 15 a 19 y 22 a 25 **no dependen de ninguna decisión** y pueden empezar ya; por coherencia conviene tener antes el visto bueno de D-6.
