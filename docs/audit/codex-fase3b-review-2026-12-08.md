# Revisión de Codex · Fase 3.1 (2026-12-08)

- **Modelo**: `gpt-6.2-astra` (nivel más capaz), esfuerzo de razonamiento alto, modo solo lectura.
- **Alcance**: cambios de la Fase 3.1 en `domain/rules` (semana parcial, ventana y racha con la pestaña AYER, `isLateLog`), Hoy, modo prueba y escenarios (`app/src/debug`), migraciones 2 → 3 y 3 → 4.
- **Resultado**: 9 hallazgos (6 medios y 3 bajos). **Ninguno cambia una regla de producto.** Todos corregidos; los que tocan lógica, con test. Codex verificó además los 5 ejemplos de D-020, el cruce de mes, `d = 0`, el cierre de AYER y las guardas de base de prueba y real, sin hallazgos, y ejecutó el SQL de las migraciones en SQLite (esquemas idénticos a `3.json` y `4.json`, `foreign_key_check` limpio).

## Resolución

| # | Sev. | Hallazgo | Resolución | Test |
| --- | --- | --- | --- | --- |
| 1 | Media | Retroceder la fecha simulada adelantaba el progreso semanal (marcas posteriores a hoy). | Hoy y Ajustes calculan el progreso semanal solo con `earnedLogs(logs, today)` (D-011); el objetivo sigue siendo el de la semana entera. | `TodayViewModelTest`: «con la fecha hacia atrás las marcas posteriores no cuentan en la semana» |
| 2 | Media | Un toque en AYER podía vibrar y celebrar «DÍA QUE CUENTA» si un cambio de zona devolvía el reloj a ese día. | `toggle(…, fromYesterdayTab)`: un toque de AYER siempre es tarde (`late = fromYesterdayTab || date < hoy`). | «un toque de la pestaña AYER es tarde aunque el reloj vuelva a ese día» |
| 3 | Media | El enlace a la revisión releía `state.yesterdayDate` y podía abrir otro día a medianoche. | `openFullReview(date)` recibe la fecha capturada al pintar la pestaña; la revisión revalida su disponibilidad. | Cubierto por la revalidación existente de la revisión (`ReviewRulesTest`) |
| 4 | Media | Con fecha simulada, `created_at` sumaba 24 h y en el cambio de horario caía en otro día. | `nowMillis` desplaza días de calendario en la zona local (`ZonedDateTime.now().plusDays`), igual que `currentDate`. | Lógica en `data/time` (sin reloj en tests) |
| 5 | Media | Cargar un escenario borraba la base antes de la transacción: un fallo o cancelación la dejaba vacía. | Borrado e inserciones en una sola transacción de Room (`DELETE` hijas → padres + inserciones). | Atomicidad de Room; escenarios en `ScenariosTest` |
| 6 | Media | Con «Vacío» no había forma de volver a Ajustes sin crear un perfil. | En debug, la configuración inicial muestra `DEPURACIÓN ›`, que abre Ajustes. | Manual (prueba en el móvil) |
| 7 | Baja | La celebración de una fila salía también en la misma fila de la otra pestaña y podía vibrar otra vez. | `MicroCelebration` lleva su `date` (solo la fila de ese día la muestra) y `haptic`, que se consume al vibrar (`onMicroHaptic`). | «la vibración se consume una vez y la celebración lleva su día» |
| 8 | Baja | El traspaso entre dispositivos copiaba todo `files/datastore`, incluida la fecha simulada. | Reglas de D-013 limitadas a `datastore/isiteki_prefs.preferences_pb`. | `lintDebug` / revisión de las reglas |
| 9 | Baja | Dos tests de escenarios podían pasar aunque el escenario no probara lo que dice. | «Ayer olvidado» comprueba `dayCompletion` de hoy (2/4) y ayer (1/4) y que ayer es editable; nuevo caso de «Escudo disponible» empezando en domingo. | `ScenariosTest` |

## Informe original de Codex

1. **Media · Retroceder la fecha adelanta el progreso semanal.** En «Semana al 69 %», retroceder del domingo al lunes deja Ajustes en `9/13` aunque hasta ese lunes solo hubo una marca. HOY también puede mostrar una meta semanal cumplida con marcas posteriores al día simulado. Filtrar los registros por `localDate <= hoy` antes de calcular el numerador y conservar el objetivo de la semana completa. [SettingsViewModel.kt:57](../../app/src/main/java/com/isiteki/app/feature/settings/SettingsViewModel.kt#L57) · [TodayViewModel.kt:250](../../app/src/main/java/com/isiteki/app/feature/today/TodayViewModel.kt#L250)

2. **Media · Un toque en AYER puede vibrar y celebrar «DÍA QUE CUENTA».** Si AYER muestra el lunes y un cambio de zona devuelve el reloj al lunes antes de terminar la escritura, `date < after.today` da falso. La fecha guardada es correcta, pero se concede la celebración de HOY. Pasar la pestaña de origen con el evento y garantizar la celebración menor para todo toque originado en AYER. [TodayViewModel.kt:295](../../app/src/main/java/com/isiteki/app/feature/today/TodayViewModel.kt#L295)

3. **Media · La revisión puede abrir un día distinto del visible.** El martes a medianoche, AYER todavía puede mostrar el lunes mientras el estado ya apunta al martes. Al tocar «Revisión de la mañana», el callback vuelve a leer `state.yesterdayDate` y abre el martes. Pasar al enlace la fecha capturada por `YesterdayPage`, como ya hacen las casillas, y dejar que la revisión revalide su disponibilidad. [TodayScreen.kt:106](../../app/src/main/java/com/isiteki/app/feature/today/TodayScreen.kt#L106)

4. **Media · La fecha simulada y `created_at` discrepan al cambiar el horario de verano.** En Madrid, el 28 de marzo de 2026 a las 23:30, `+1 día` muestra el 29. Sumar 24 horas al instante sitúa la escritura el 30 a las 00:30, por lo que `isLateLog` clasifica como tardía una marca hecha en HOY. Generar ambos valores desde el mismo reloj zonificado y desplazar días de calendario con `plusDays`. [SystemDateProvider.kt:51](../../app/src/main/java/com/isiteki/app/data/time/SystemDateProvider.kt#L51)

5. **Media · Cargar un escenario puede dejar la base de prueba vacía.** `clearAllTables()` termina antes de empezar la transacción de inserción. Si se cancela la carga al salir de Ajustes o falla una inserción, se pierde el escenario anterior y al reabrir aparece el onboarding. Ejecutar el borrado y las inserciones en una sola transacción de Room y probar un fallo intermedio. [DebugToolsImpl.kt:91](../../app/src/debug/java/com/isiteki/app/debugtools/DebugToolsImpl.kt#L91)

6. **Media · «Vacío» impide volver a los datos reales sin crear un perfil ficticio.** Al cargarlo, la app reinicia en onboarding. El único acceso a Ajustes está en HOY, así que hay que crear un perfil y un hábito para apagar el modo prueba o elegir otro escenario. Habilitar el acceso a depuración desde el onboarding de la compilación debug. [IsitekiNavHost.kt:50](../../app/src/main/java/com/isiteki/app/navigation/IsitekiNavHost.kt#L50) · [TodayFeature.kt:29](../../app/src/main/java/com/isiteki/app/feature/today/TodayFeature.kt#L29)

7. **Baja · La celebración de una fila aparece también en la otra pestaña.** Marca un hábito diario en HOY y desliza a AYER antes de dos segundos. Ambas filas comparten `habitId`, por lo que AYER puede mostrar el `+min` de HOY y volver a vibrar al entrar en composición. Identificar la celebración por hábito y fecha, y consumir la vibración una sola vez por evento. [TodayScreen.kt:414](../../app/src/main/java/com/isiteki/app/feature/today/TodayScreen.kt#L414)

8. **Baja · El traspaso de dispositivo incluye los ajustes de prueba.** Las reglas copian todo `files/datastore`, incluida la fecha simulada, mientras solo viaja la base real. Al activar el modo prueba en el móvil nuevo puede aparecer una base vacía con el desplazamiento del móvil anterior. Limitar ambas reglas al archivo `datastore/isiteki_prefs.preferences_pb`. [data_extraction_rules.xml:25](../../app/src/main/res/xml/data_extraction_rules.xml#L25) · [backup_rules.xml:11](../../app/src/main/res/xml-v28/backup_rules.xml#L11)

9. **Baja · Dos pruebas de escenarios pueden pasar aunque falle lo que anuncian.** «Ayer olvidado» comprueba tres marcas y cuatro hábitos, pero seguiría verde si uno de los hábitos no tocara ayer. Comprobar `dayCompletion` de ambas fechas y la editabilidad de ayer. «Escudo disponible» solo empieza en martes. Añadir un inicio en domingo y verificar que, al avanzar dos días, el domingo queda protegido y el escudo de la nueva semana sigue disponible. El plazo de dos días es correcto según D-004. [ScenariosTest.kt:142](../../app/src/testDebug/java/com/isiteki/app/debugtools/ScenariosTest.kt#L142) · [ScenariosTest.kt:79](../../app/src/testDebug/java/com/isiteki/app/debugtools/ScenariosTest.kt#L79)

**Sin hallazgos** en los cinco ejemplos de D-020, el cruce de mes, `d = 0`, el cierre de AYER tras confirmar la revisión ni las guardas que restringen los escenarios a la base de prueba y el reinicio a la real.

**Verificación.** Ejecuté las 226 pruebas unitarias sobre las clases compiladas y todas pasaron. Ejecuté el SQL en SQLite en memoria. Los esquemas resultantes coincidieron con `3.json` y `4.json`, y la migración 3→4 conservó un perfil con su hábito y pasó `foreign_key_check`. Queda sin verificar en esta revisión la ejecución instrumentada en Android.

