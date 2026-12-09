# Revisión de Codex de `domain/rules` (2026-12-08)

- **Revisor**: Codex CLI 0.174.0, `gpt-6.2-astra` (nivel más capaz), esfuerzo alto, solo lectura.
- **Alcance**: `git diff main...refactor/arquitectura` en `domain`, con prioridad en D-014 y D-011.
- **Resultado**: 6 hallazgos (3 media, 3 baja), todos comprobados en el código por Claude y corregidos con test.

## Resolución

| # | Gravedad | Hallazgo | Corrección | Test |
|---|---|---|---|---|
| 1 | Media | D-014: si la medianoche cae a mitad de `setDone`, la marca se guarda en ayer. | El instante decisivo es el final de la escritura: `setDone` vuelve a leer el día tras escribir y, si cambió, deshace la transacción y devuelve `NOT_TODAY`. | `RepositoryTest`: «si la medianoche cae a mitad de la escritura se deshace todo» (marcar y desmarcar). |
| 2 | Media | Archivar o reprogramar con el reloj vuelto atrás a un día ya revisado cambia su estado y devuelve el escudo. | Nueva regla `firstEditableDate(today, lastReviewedDate)`: un cambio de hábito empieza como pronto el día siguiente al último cerrado por una revisión (aplica D-003: el cierre manda sobre el reloj). `MorningReviewDao.latestConfirmedDate`. | `ScheduleAndReviewRulesTest`, `RepositoryTest`, `RoomContractTest` (instrumentado). |
| 3 | Media | Un título con acento combinante esquiva el control de duplicados y da XP doble. | `normalizeTitle` normaliza a Unicode NFC antes de comparar y guardar. | `OnboardingRulesTest`: «un acento combinante no esquiva el control de duplicados». |
| 4 | Baja | `computeStreak` trataba ayer como cerrado por defecto y podía gastar el escudo. | `isOpenDay` pasa a ser obligatorio. | `XpRulesTest`: «ayer sin revisar queda pendiente y no gasta escudo hasta confirmarse». |
| 5 | Baja | `globalLevel` y `areaLevels` contaban XP de días futuros si se llamaban directamente. | Reciben `today` y filtran con `earnedLogs` (D-011). | `XpRulesTest`: «nivel global y por area no cuentan XP de dias futuros - D-011». |
| 6 | Baja | Faltaba probar la ventana de revisión con un cambio real de hora. | Solo cobertura: la regla ya compara fechas locales. | `ScheduleAndReviewRulesTest`: primavera (47 h) y otoño (49 h) en Europe/Madrid. |

Verificación tras las correcciones: `ktlintCheck testDebugUnitTest assembleDebug assembleDebugAndroidTest` pasa, 167 tests unitarios (antes 159). Los instrumentados compilan; falta ejecutarlos en el móvil.

## Verificación de Codex de las correcciones

Codex (`gpt-6.2-astra`, esfuerzo alto, solo lectura) revisó el commit de correcciones: **los 6 hallazgos quedan resueltos (SÍ en todos)**. Encontró 3 regresiones de gravedad baja introducidas por ese commit, corregidas también con test:

| Regresión | Corrección | Test |
|---|---|---|
| Mes atenuaba y reordenaba un hábito con archivo de efecto futuro (tras un día cerrado). | `MonthRow.archived` se calcula en el dominio como `archivedOn <= today`, y el orden usa el mismo criterio. | `MonthRulesTest`: «un archivo con efecto futuro aun no atenua ni reordena la fila». |
| Con NFC, un título podía caber en el campo y superar el límite en la validación, sin explicar por qué. | Nueva regla `habitTitleInput`: el campo recorta en NFC, la misma forma que mide `validateOnboarding`. | `OnboardingRulesTest`: «el campo recorta el titulo en la misma forma que mide la validacion». |
| `computeStreak` había invertido el orden de dos parámetros del mismo tipo. | Se recupera el orden original (`isScheduledDay`, `isOpenDay`); solo se quita el valor por defecto de `isOpenDay`. | Compilación. |

Verificación final: `ktlintCheck testDebugUnitTest assembleDebug assembleDebugAndroidTest` pasa, 169 tests unitarios.

## Informe original de Codex

1. **MEDIA · D-014 permite una escritura de ayer si la medianoche cae dentro de la transacción.** `setDone` lee `currentDate()`, consulta el cierre y después llama a `writeLog`, que todavía busca la fila antes de escribirla. Si la primera lectura ocurre a las 23:59:59 y el día cambia durante esas consultas, la marca puede guardarse para ayer y devolver `Ok`. El test actual adelanta el reloj **antes** de entrar en `setDone`. Propongo fijar como instante decisivo la mutación de la fila, comprobar allí la fecha y devolver `NOT_TODAY` sin cambios si ya pasó la medianoche. El test debe mover el reloj dentro de la operación y cubrir tanto marcar como desmarcar. [HabitLogRepository.kt:23](../../app/src/main/java/com/isiteki/app/domain/repository/HabitLogRepository.kt:23) · [RoomHabitLogRepository.kt:38](../../app/src/main/java/com/isiteki/app/data/repository/RoomHabitLogRepository.kt:38) · [RepositoryTest.kt:125](../../app/src/test/java/com/isiteki/app/data/RepositoryTest.kt:125)

2. **MEDIA · Archivar o reprogramar puede cambiar la racha de un día ya confirmado.** Supongamos que el domingo hubo un cumplimiento y el lunes había un único hábito programado. El martes se confirma el lunes vacío y se gasta su escudo. Si un cambio de zona devuelve el reloj al lunes, el repositorio permite archivar el hábito con efecto ese mismo lunes. Al recalcular, el lunes pasa de `SHIELDED` a `NEUTRAL` y el escudo vuelve a estar disponible. Quitar el lunes de la programación tiene el mismo efecto. El caso es alcanzable desde el repositorio de hábitos, cuya pantalla de gestión sigue pendiente. Propongo impedir que un archivo o cambio de programación tenga efecto sobre fechas ya confirmadas y probar que se conservan el estado del lunes y el consumo del escudo. [ScheduleRules.kt:22](../../app/src/main/java/com/isiteki/app/domain/rules/ScheduleRules.kt:22) · [ScheduleRules.kt:48](../../app/src/main/java/com/isiteki/app/domain/rules/ScheduleRules.kt:48) · [RoomHabitRepository.kt:36](../../app/src/main/java/com/isiteki/app/data/repository/RoomHabitRepository.kt:36)

3. **MEDIA · Una misma misión puede dar XP dos veces por una diferencia invisible en el título.** En el alta se puede pegar «Leer 10 páginas» con la `á` escrita como `a` + acento combinante y seleccionar también la plantilla «Leer 10 páginas». El comparador normaliza espacios y mayúsculas, pero las dos representaciones Unicode siguen siendo distintas. Se crean dos hábitos y marcar ambos concede hasta 40 XP por la misma lectura. Propongo normalizar a Unicode NFC antes de comparar los títulos y añadir este caso al test de duplicados. [OnboardingRules.kt:80](../../app/src/main/java/com/isiteki/app/domain/rules/OnboardingRules.kt:80) · [OnboardingRulesTest.kt:51](../../app/src/test/java/com/isiteki/app/domain/rules/OnboardingRulesTest.kt:51)

4. **BAJA · El valor por defecto de `computeStreak` puede gastar el escudo por un ayer todavía abierto.** Con un hábito diario, lunes cumplido, martes vacío sin revisar y hoy miércoles, una llamada directa devuelve `SHIELDED` para el martes. El resultado correcto es `PENDING`. Las pantallas actuales obtienen el resultado correcto porque `computeProgress` pasa `isDayOpen` explícitamente. Propongo hacer obligatorio el criterio de apertura y probar el mismo martes antes y después de confirmar la revisión. [XpRules.kt:148](../../app/src/main/java/com/isiteki/app/domain/rules/XpRules.kt:148) · [Progress.kt:54](../../app/src/main/java/com/isiteki/app/domain/rules/Progress.kt:54)

5. **BAJA · D-011 se puede omitir al usar directamente `globalLevel` o `areaLevels`.** Con 80 XP de Salud hasta hoy y 20 XP de Salud fechados mañana, ambos cálculos públicos sobre la lista completa devuelven nivel 2. Hoy y Personaje muestran correctamente nivel 1 porque pasan por `computeProgress`. Propongo concentrar el cálculo público del nivel ganado en la función que recibe `today` y añadir un test de umbral que compruebe nivel 1 hoy y nivel 2 mañana, tanto global como en Salud. [XpRules.kt:83](../../app/src/main/java/com/isiteki/app/domain/rules/XpRules.kt:83) · [Progress.kt:43](../../app/src/main/java/com/isiteki/app/domain/rules/Progress.kt:43) · [ProgressTest.kt:36](../../app/src/test/java/com/isiteki/app/domain/rules/ProgressTest.kt:36)

6. **BAJA · Falta una prueba de la ventana de revisión con un cambio real de horario de verano.** La regla compara fechas locales y los tests cubren fin de mes y de año. Falta convertir instantes de una zona con DST a fechas locales y verificar los dos extremos: en primavera la revisión debe expirar a las 00:00 de D+2 aunque solo hayan pasado 47 horas desde el inicio de D, y en otoño debe seguir disponible al final de D+1 aunque ya hayan pasado 48 horas. La corrección propuesta es de cobertura. [ReviewRules.kt:19](../../app/src/main/java/com/isiteki/app/domain/rules/ReviewRules.kt:19) · [ScheduleAndReviewRulesTest.kt:77](../../app/src/test/java/com/isiteki/app/domain/rules/ScheduleAndReviewRulesTest.kt:77)

**Verificación de solo lectura.** Comparé `main...HEAD` en `refactor/arquitectura` (`7ebffdc`) y ejecuté con JUnit las siete suites de dominio sobre las clases ya compiladas: **105 tests aprobados**. No recompilé ni modifiqué archivos.

**Correcto:** la ruta actual de progreso respeta la XP y el área congeladas, una revisión vacía concede cero XP, el primer día del perfil queda protegido y el escudo se imputa a la semana del fallo incluso al cruzar mes o año.
