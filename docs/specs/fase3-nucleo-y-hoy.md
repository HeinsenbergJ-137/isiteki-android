# Prompt: isiteki · Fase 3 · Núcleo nuevo (horas, áreas, racha) y pantalla Hoy

Pega todo lo que hay debajo de la línea en el agente de tu IDE, dentro del repositorio `isiteki-android`. Tu agente ya ejecutó la Fase 2 (confirmado el 8 de diciembre): esta fase reutiliza lo que hizo y cambia lo que el rediseño sustituye.

Al terminar, prueba tú mismo la sección "Prueba en el móvil" del final.

---

Seguimos con **isiteki** (lee `AGENTS.md` primero). Esta fase cambia el corazón de la app: **el XP desaparece y la moneda pasa a ser el tiempo invertido** (horas por área, que solo suben). También cambian las áreas y se rehace la pantalla Hoy. Mi prioridad absoluta: **interfaces simples y fáciles de entender**. Si dudas entre dos diseños, elige el que tenga menos elementos en pantalla.

## Paso 0 · Inventario (antes de tocar nada)
1. Lee el código y dime en 5 a 10 líneas qué existe hoy: entidades Room, pantallas, ViewModels, notificaciones, animaciones y tests. La Fase 2 ya se ejecutó: dime qué bloques de ella (A a H: datos, onboarding de 4 pantallas, Hoy, revisión matutina, cuadrícula del mes, personaje animado, notificaciones, logros) quedaron hechos y cuáles a medias.
2. Reutiliza todo lo que encaje con esta especificación (sobre todo animaciones del personaje y componentes visuales). Lo que la contradiga, cámbialo. No borres pantallas que funcionen y que una fase posterior vaya a rehacer: déjalas como están.
3. Datos: solo hay datos de prueba en mi móvil, así que puedes usar `fallbackToDestructiveMigration()` en Room hasta que lleguemos a la Fase 8 (cuentas). Avísame en el resumen si mis datos de prueba se borraron.

## 1. Dominio nuevo (`domain/`, Kotlin puro, sin Android, todo con tests)

### 1.1 Áreas (sustituyen a Tiempo, Salud, Estudio y trabajo, Hobbies)
`enum class Area { MIND, BODY, CAREER, FAMILY }` con nombres visibles **"Mente"**, **"Cuerpo"**, **"Profesión"**, **"Familia"**, y un icono de línea fino para cada una (Mente: cerebro o círculo con punto; Cuerpo: figura; Profesión: maletín o terminal; Familia: dos siluetas). Si el código antiguo usa `Attribute`, renómbralo a `Area` en todo el proyecto.

### 1.2 Hábito
```kotlin
data class Habit(
  val id: Long,
  val name: String,            // 1 a 40 caracteres
  val area: Area,
  val kind: HabitKind,         // NON_NEGOTIABLE (relleno), ASPIRATIONAL (contorno), NEGATIVE (X): igual que antes
  val minutes: Int,            // 5 a 240; lo que suma al cumplirlo
  val schedule: Schedule,      // ver abajo
  val order: Int,
  val archived: Boolean,
  val createdOn: LocalDate
)
sealed interface Schedule {
  data class Days(val days: Set<DayOfWeek>) : Schedule        // "L M X J V S D"
  data class TimesPerWeek(val times: Int) : Schedule           // 1 a 6 veces por semana, cualquier día
}
```
- **Minutos:** al crear un hábito se elige su duración real (5 a 240 min) o un tamaño si no tiene duración: **Pequeño = 10 min, Medio = 30 min, Grande = 60 min**.
- `TimesPerWeek` existe para hábitos de Familia como "Llamar a mamá, 2 veces por semana", que no son diarios.
- `HabitLog(habitId, date, done: Boolean, minutes: Int)`: **los minutos se copian al marcar**. Así, cambiar el valor de un hábito solo cuenta desde ese día y nadie se infla horas hacia atrás. En `NEGATIVE`, `done = true` significa "lo evité" y suma sus minutos igual.

### 1.3 Horas y niveles (`TimeRules.kt`, sustituye a `XpRules.kt`)
- Horas de un área = suma de `minutes` de sus logs con `done = true`, dividida entre 60. **Nunca bajan** (desmarcar hoy o ayer sí resta lo que se marcó por error; eso es una corrección, no un castigo).
- Nivel de área por horas acumuladas: para llegar al nivel L hacen falta `2.5 * L * (L - 1)` horas. Es decir: nivel 1 = 0 h, nivel 2 = 5 h, nivel 3 = 15 h, nivel 4 = 30 h, nivel 5 = 50 h, nivel 6 = 75 h…
- A partir de **1.000 h** en un área, su nivel se muestra como **"DOMINIO"**.
- Nivel global (el del personaje): con las horas totales de las 4 áreas, para llegar al nivel L hacen falta `10 * L * (L - 1)` horas.
- `levelFor(hours, curve): LevelInfo(level, hoursIntoLevel, hoursForNext, isMastery)`.
- Texto de progreso, siempre en este formato: **"Cuerpo 42 h · nivel 4 · te faltan 8 h para el 5"**. Redondea horas a enteros si son ≥10 y a 1 decimal si son <10 ("2,5 h"). Usa coma decimal.

### 1.4 Cumplimiento del día y de la semana
- Hábitos **programados un día** = los `Days` que incluyen ese día de la semana. Los `TimesPerWeek` no están programados ningún día concreto.
- **% del día** = programados cumplidos / programados (si no hay programados, el día no tiene %).
- **Día completo ("Día que cuenta")** = todos los programados de ese día cumplidos (y al menos 1 programado).
- **% de la semana** (lunes a domingo) = (cumplimientos de `Days` en la semana + para cada `TimesPerWeek`, `min(veces hechas, objetivo)`) / (programaciones de `Days` en la semana + suma de objetivos de `TimesPerWeek`). Cuenta solo hábitos que existían ese día (`createdOn`) y no archivados en esa fecha.
- **Una semana cuenta si su % es ≥ 70 %.** Estados de semana: `COUNTED`, `NOT_COUNTED`, `UNLOGGED` (ningún registro en toda la semana), `BEFORE_APP` (antes de la fecha de inicio), `CURRENT`, `FUTURE`.

### 1.5 Racha individual (se mantiene la regla actual)
- Un día suma a la racha si hay **al menos 1 hábito cumplido** ese día (de cualquier tipo de programación).
- **1 escudo por semana** (lunes a domingo) salva automáticamente un día fallado. Se repone cada lunes.
- Hoy todavía no fallado: la racha no se rompe hasta que acaba el día.
- **Récord** = racha más larga de la historia. Siempre visible, sobrevive a una racha rota.
- `computeStreak(logs, today): StreakInfo(current, best, shieldAvailable, shieldUsedOn: LocalDate?)`.

### 1.6 Reloj de vida (`LifeClock.kt`)
- Entradas: fecha de nacimiento y horizonte en años (por defecto **80**, editable de 50 a 100).
- Semanas totales = horizonte × 52 (80 años = **4.160**).
- La semana 1 es la semana (lunes a domingo) que contiene tu nacimiento. **Semana actual** = número de lunes entre el lunes de tu semana de nacimiento y el lunes de esta semana, más 1. Así el número avanza cada lunes.
- `% del año gastado` = día del año / días del año, sin decimales.
- Texto: **"Semana 1.534 de 4.160"** (separador de miles con punto).

### 1.7 Ventana de registro (se mantiene)
Solo se pueden marcar o desmarcar **hoy y ayer**. Cualquier día anterior es de solo lectura.

### 1.8 Tests mínimos
Niveles en los límites (0; 4,99; 5; 14,99; 15; 1.000 h), cambio de minutos que no afecta a logs antiguos, % de semana con `Days` + `TimesPerWeek`, semana justo en 69 % y 70 %, racha con escudo, racha rota sin escudo, récord que sobrevive, semana actual de vida para un nacimiento en domingo y otro en lunes, año bisiesto, ventana de registro.

## 2. Datos
- Room: `Habit` (con `schedule` serializado: tipo + días o veces), `HabitLog` (clave única `habitId + date`), `DayEntry` (fecha, ánimo 1 a 5 opcional, horas de sueño opcional, momento memorable opcional, `reviewed: Boolean`). Todo expuesto como `Flow`.
- DataStore `Profile`: nombre, fecha de nacimiento, horizonte (80), fecha de inicio en la app, hora de revisión matutina (08:00), hora de aviso nocturno (21:00), modo duro (true), `onboardingDone`.
- Mientras no exista el onboarding nuevo (Fase 4): si el perfil está vacío, crea uno de prueba con nombre "Jesús", nacimiento 2000-01-01 y estos 4 hábitos, para poder probar Hoy:
  - "Planificar el día" · Mente · no negociable · 10 min · L a D
  - "Entrenar" · Cuerpo · aspiracional · 45 min · L M X J V
  - "Trabajo profundo 2 h" · Profesión · no negociable · 120 min · L M X J V
  - "Llamar a mamá" · Familia · aspiracional · 30 min · 2 veces por semana

## 3. Pantalla Hoy (pestaña 1) · especificación exacta
Una sola columna, scroll vertical, márgenes laterales 20 dp. De arriba abajo:

**3.1 Cabecera (sin tarjeta, texto directo sobre negro)**
- Línea 1, JetBrains Mono 12 sp gris `Muted`: `MAR 08 DIC · SEMANA 1.534 DE 4.160`. Si `modo duro` está activo, añade debajo en 12 sp `Secondary`: `Esta semana no vuelve.`
- A la derecha, icono de ajustes (engranaje de línea, área táctil 48 dp). Por ahora abre una pantalla vacía con el título "AJUSTES" (se hace en la Fase 4).

**3.2 Bloque de racha (lo más grande de la pantalla)**
- Número de racha en JetBrains Mono Bold **72 sp** blanco, y a su lado `DÍAS` en 14 sp gris.
- Debajo, una sola línea en 12 sp: `RÉCORD 23  ·  ESCUDO ◆` (◆ relleno si el escudo está disponible esta semana, ◇ si ya se usó). Tocar esta línea abre una hoja inferior de 3 líneas que explica: "Tu racha sube cada día que cumples al menos 1 hábito." / "Tienes 1 escudo por semana: salva un día fallado él solo." / "Tu récord no se pierde nunca."
- Si hoy aún no hay nada marcado, debajo en 12 sp `Secondary`: `Un hábito basta para que hoy cuente.`

**3.3 Lista "HOY"**
- Título de sección: `HOY  3/5` en JetBrains Mono 12 sp, y a la derecha `+ AÑADIR` (texto, no icono suelto).
- Una fila por hábito programado hoy, en el orden del usuario. Alto 64 dp, borde inferior 1 dp `Line`. Contenido de izquierda a derecha:
  - Casilla de 28 dp con la forma del tipo: cuadrado relleno al cumplir (no negociable), contorno que se rellena (aspiracional), X (negativo).
  - Nombre del hábito en Space Grotesk 17 sp: gris `Secondary` si está pendiente y blanco brillante si está cumplido. No taches los cumplidos.
  - Debajo del nombre, 12 sp gris: `Cuerpo · 45 min`.
- **Un toque en cualquier parte de la fila marca o desmarca.** No hay botones extra en la fila.
- **Mantener pulsado** abre la hoja de edición. La primera vez que el usuario ve la lista, muestra debajo una pista de 1 línea en gris: `Mantén pulsado un hábito para editarlo.` Desaparece para siempre tras la primera edición.
- Sección aparte, título `ESTA SEMANA`: los hábitos `TimesPerWeek`, cada uno con su progreso a la derecha `1/2`. Un toque registra una vez hoy (y otro toque lo deshace). Si ya se cumplió el objetivo semanal, la fila queda en blanco brillante con `2/2 ✓`.
- Si no hay ningún hábito hoy: texto centrado `Hoy no tienes hábitos programados.` y botón `AÑADIR HÁBITO`.

**3.4 Barra de horas del día (fija abajo, encima de la barra de pestañas)**
- Una línea: `HOY +1 h 25 min` a la izquierda y `Nivel 7 · te faltan 6 h para el 8` a la derecha (nivel global), y debajo una barra de 2 dp que se llena animada.

**3.5 Celebración micro (al marcar un hábito, nunca bloquea)**
En menos de 1 segundo y a la vez:
1. La casilla se rellena con un barrido de izquierda a derecha (250 ms).
2. Texto `+45 min` en JetBrains Mono que sube 24 dp desde la fila y se desvanece (700 ms).
3. Vibración corta (`HapticFeedbackType.LongPress` o un `VibrationEffect` de 20 ms).
4. Debajo de la fila, durante 2 s, una línea de 12 sp con el texto seco: `+45 min a Cuerpo. Esto se queda.`
Al desmarcar: sin animación ni vibración, solo vuelve al estado vacío.

**3.6 Celebración media (al completar el último hábito programado de hoy)**
Animación de 2 s **sin bloquear** y sin botón de cerrar: una línea de brillo recorre la pantalla de arriba abajo, el número de racha hace un pulso de escala 1,0 → 1,15 → 1,0, y aparece en el centro `DÍA QUE CUENTA` (Space Grotesk Bold 28 sp) que se desvanece sola. Solo una vez por día.

**3.7 Hoja de añadir o editar hábito (bottom sheet, una sola pantalla, sin pasos)**
De arriba abajo:
1. `Nombre` · campo de texto con foco automático, máx. 40 caracteres.
2. `Área` · 4 chips en una fila: Mente · Cuerpo · Profesión · Familia.
3. `Tipo` · 3 chips con su forma dibujada: ■ Cumplir siempre · □ Me gustaría · ✕ Evitar.
4. `Valor` · chips `10 min` · `30 min` · `60 min` · `Otro`. "Otro" muestra un selector de 5 a 240 en pasos de 5.
5. `Cuándo` · por defecto 7 círculos `L M X J V S D` todos activos; un enlace `o N veces por semana` cambia a un selector `1 2 3 4 5 6`.
6. Botón ancho `GUARDAR` (deshabilitado si falta el nombre). En edición, además, `ARCHIVAR` en texto gris al final (pide confirmación en un diálogo de una línea: "¿Archivar «Entrenar»? Sus horas se quedan.").
Valores por defecto al añadir: Mente, Me gustaría, 30 min, todos los días.

**3.8 Regla de ayer**
Si ayer quedó algo sin marcar y aún está en ventana, encima de la lista aparece una fila discreta: `AYER  2/4 · completar` que abre la lista de ayer con las mismas filas. (La revisión matutina completa con ánimo y sueño llega en la Fase 5.)

## 4. Calidad
- La UI no calcula nada: todo sale de `domain/` a través del ViewModel.
- La fecha actual sale siempre de un `Clock` inyectado desde el `AppContainer` (nunca `LocalDate.now()` directo), para poder simular días en las pruebas.
- Paleta solo blanco, negros y grises del tema. Textos en español. Áreas táctiles de 48 dp como mínimo. Todo usable con el pulgar.
- Animaciones a 60 fps en mi HONOR 400.
- Actualiza `AGENTS.md`: nuevas reglas (horas, áreas, semanas al 70 %, reloj de vida, racha) y añade esta sección fija, que vale para todas las fases:
  > **Reglas de interfaz:** una acción principal por pantalla; cada pantalla se entiende en 3 segundos sin leer instrucciones; nada de popups que haya que cerrar salvo en hitos grandes; recompensas solo al cumplir algo real, nunca por abrir la app; textos cortos, secos y en segunda persona; tras un fallo nunca culpa, siempre la siguiente acción.

## 5. Entrega
1. `.\gradlew.bat test` en verde, `.\gradlew.bat assembleDebug` sin errores e `installDebug` en mi móvil.
2. Commits por bloque en español (`feat: dominio de horas y áreas`, `feat: pantalla Hoy`…) y `git push` a `main`.
3. Resumen: qué reutilizaste de la Fase 2, qué cambiaste, si se borraron datos, y una captura de Hoy (`adb exec-out screencap -p > hoy.png`).

---

## Prueba en el móvil (para Jesús)
1. Abre la app: arriba ves la fecha y "SEMANA … DE 4.160", y una racha grande.
2. Toca "Entrenar": se rellena, sube "+45 min", vibra y aparece "+45 min a Cuerpo. Esto se queda.".
3. Vuelve a tocarlo: se desmarca sin celebración.
4. Marca todos los de hoy: ves "DÍA QUE CUENTA" 2 segundos y desaparece solo.
5. Mantén pulsado un hábito: se abre la edición. Cambia sus minutos a 60, guarda, y comprueba que lo ya marcado no cambió.
6. Toca "+ AÑADIR", crea "Cena sin móvil" (Familia, 2 veces por semana): aparece en "ESTA SEMANA" con 0/2.
