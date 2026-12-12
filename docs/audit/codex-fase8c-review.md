# Revisión de Codex · Fase 8.2 (buzón de ideas)

**Fecha** 2026-12-11 · **Modelo** `gpt-6.2-astra` (el más capaz, Codex CLI 0.174.0, `-s read-only`) · **Esfuerzo** alto.

> Informe tal como lo entregó Codex, con los enlaces pasados a rutas relativas (D-038). Los números de línea son los del commit `b193717`, anterior a las correcciones. Lo que se hizo con cada hallazgo está al final, en «Correcciones».

Revisé `main..HEAD` y centré los hallazgos en la Fase 8.2, `d9e917d..b193717`. **Corregiría primero la pérdida silenciosa del protagonista y el reintento de `LISTO` al cambiar de año.** La migración 8 → 9 coincide con el esquema exportado. La comprobé con SQLite en memoria. No ejecuté Gradle ni pruebas en el móvil y no modifiqué archivos.

## 1. Un formulario abierto puede sobrescribir un protagonista elegido después en Mes

**Gravedad media.** `setLead` cambia `lead_habit_id` conservando `prepared_at`. `prepVersionCheck` considera fresco el formulario si coincide ese sello y `preparedPlan` escribe el protagonista que llevaba el borrador. [RoomMonthPlanRepository.kt:78](../../app/src/main/java/com/isiteki/app/data/repository/RoomMonthPlanRepository.kt#L78) · [MonthPrepRules.kt:141](../../app/src/main/java/com/isiteki/app/domain/rules/MonthPrepRules.kt#L141) · [MonthPlanRules.kt:200](../../app/src/main/java/com/isiteki/app/domain/rules/MonthPlanRules.kt#L200)

**Escenario.** El 3 de enero se abre «Prepara enero» sin protagonista. Antes de enviar ese borrador, Mes guarda «Leer» como protagonista. `LISTO` devuelve `Ok` y vuelve a dejar `lead_habit_id` en `null`, aunque en el formulario solo se haya editado el mantra.

**Arreglo y regresión.** Conservar en el borrador el protagonista leído al abrir. Si el usuario no lo tocó, mantener la elección vigente. Si el usuario y Mes lo cambiaron a valores distintos, devolver `STALE`. Un test de repositorio debe intercalar `loadPrepSnapshot`, `setLead` y `prepare` y comprobar ambas salidas.

## 2. Un `LISTO` ya guardado deja de reconocerse como reintento el 1 de enero

**Gravedad media.** El repositorio valida la reflexión contra la fecha actual antes de comprobar si la operación ya se guardó. El día 1, enero sigue dentro de la ventana de preparación, pero `reflectionMonth` ya devuelve `null`. [RoomMonthPlanRepository.kt:96](../../app/src/main/java/com/isiteki/app/data/repository/RoomMonthPlanRepository.kt#L96) · [MonthPlanRules.kt:178](../../app/src/main/java/com/isiteki/app/domain/rules/MonthPlanRules.kt#L178)

**Escenario.** El 31 de diciembre se guarda enero con Foco 7 en diciembre. Si se reenvía el mismo formulario el 1 de enero, devuelve `REFLECTION_NOT_ALLOWED`. El plan y la reflexión ya están correctamente guardados, pero el llamador recibe un error y la pantalla le indica que salte la reflexión.

**Arreglo y regresión.** Conservar el mes de cierre original y reconocer una repetición exacta, sin escrituras, antes de aplicar las restricciones de una preparación nueva. Con `FakeDateProvider`, guardar el 31, avanzar al 1 y reenviar. Debe resultar `Ok` con ambas filas intactas. Una reflexión distinta jamás debe modificar diciembre desde enero.

## 3. «Prepara el mes» admite un protagonista cuya alta es posterior a todo el mes

**Gravedad media.** El borrador incluye hábitos según su archivo. El selector y la validación del protagonista comprueban `keep`, pero omiten la fecha de alta. Mes sí comprueba que el hábito pueda estar activo algún día del mes mediante `canLead`. [MonthPrepRules.kt:180](../../app/src/main/java/com/isiteki/app/domain/rules/MonthPrepRules.kt#L180) · [MonthPlanRules.kt:179](../../app/src/main/java/com/isiteki/app/domain/rules/MonthPlanRules.kt#L179) · [PrepareUiState.kt:132](../../app/src/main/java/com/isiteki/app/feature/prepare/PrepareUiState.kt#L132)

**Escenario.** En modo prueba, preparar un alta para el 1 de febrero y retroceder al 3 de enero con enero aún sin preparar. El formulario de enero ofrece ese hábito como protagonista y `LISTO` guarda su id. `leadHabitOn` devuelve `null` los 31 días de enero.

**Arreglo y regresión.** Calcular en dominio los candidatos sobre el estado que dejará el borrador, incluido el efecto de `SIGUE` sobre un archivo programado. Reutilizar la misma regla al abrir, mostrar y validar. Probar altas el 31 de enero y el 1 de febrero, además de un archivo que `SIGUE` revierte.

## 4. Vaciar una reflexión existente vuelve a mostrar sus valores anteriores

**Gravedad media.** Al desmarcar la última puntuación, el ViewModel convierte la reflexión en `null`. `SALTAR` usa la misma representación y el repositorio omite la escritura en ambos casos. [PrepareViewModel.kt:95](../../app/src/main/java/com/isiteki/app/feature/prepare/PrepareViewModel.kt#L95) · [RoomMonthPlanRepository.kt:112](../../app/src/main/java/com/isiteki/app/data/repository/RoomMonthPlanRepository.kt#L112)

**Escenario.** Al reabrir una preparación con Foco 7 como única puntuación, tocar el 7 lo desmarca. El resumen muestra «Sin reflexión». Tras `SIGUIENTE` y `LISTO`, Mes sigue mostrando Foco 7.

**Arreglo y regresión.** Distinguir «conservar» al saltar de «guardar estos valores» al confirmar el paso, admitiendo tres campos vacíos. Partir del mismo plan con Foco 7 en dos tests. `SALTAR` debe conservarlo y desmarcar el 7 seguido de `SIGUIENTE` debe borrarlo.

## 5. Acortar el horizonte puede dejar las 100 plazas ocupadas por marcas inaccesibles

**Gravedad media.** `lifeMarksByWeek` oculta las marcas fuera del horizonte. El contador incluye todas las marcas vivas y la única entrada al editor de una marca existente es su línea en una semana visible. Ajustes permite modificar tanto el horizonte como el nacimiento. [LifeMarkRules.kt:77](../../app/src/main/java/com/isiteki/app/domain/rules/LifeMarkRules.kt#L77) · [LifeRender.kt:39](../../app/src/main/java/com/isiteki/app/feature/month/LifeRender.kt#L39) · [LifeMarkViews.kt:47](../../app/src/main/java/com/isiteki/app/feature/month/LifeMarkViews.kt#L47)

**Escenario.** Con horizonte de 80 años, crear 100 marcas en el año de vida 60 y reducir el horizonte a 50. La cuadrícula queda sin marcas visibles. Al tocar una semana, VIDA pide borrar una para liberar espacio, pero desde ese horizonte no se puede abrir ninguna.

**Arreglo y regresión.** Conservar las marcas y hacer accesibles las que quedaron fuera para moverlas o borrarlas. Probar la reducción 80 → 50 con el cupo lleno, borrar una marca fuera del intervalo y comprobar que se puede crear otra dentro, manteniendo el límite de 100 por perfil.

## 6. VIDA exige un toque por coordenadas para acceder a todas las acciones de marcas

**Gravedad media.** El `Canvas` expone como semántica únicamente el resumen. La selección de semana depende de `detectTapGestures`, mientras que `MARCAR FECHA` y las líneas editables solo aparecen después de seleccionar una semana. [LifeCanvas.kt:112](../../app/src/main/java/com/isiteki/app/feature/month/LifeCanvas.kt#L112) · [LifeMarkViews.kt:44](../../app/src/main/java/com/isiteki/app/feature/month/LifeMarkViews.kt#L44)

**Escenario.** Al entrar en VIDA mediante navegación por foco, el usuario puede leer el resumen, pero no hay una acción semántica para elegir la primera semana. Por esa vía tampoco llega al alta, edición o borrado.

**Arreglo y regresión.** Mantener un solo `Canvas` y ofrecer un control accesible para elegir fecha o semana que active la misma selección. Un test de Compose debe abrir una semana, crear una marca y volver a editarla usando únicamente acciones semánticas.

## 7. Una escritura fallida descarta el borrador de la marca

**Gravedad media.** `save()` cierra el editor antes de conocer el resultado de Room. Tanto un rechazo tipado como una excepción acaban en el mismo aviso y el borrador ya se ha perdido. [MonthLifeMarks.kt:54](../../app/src/main/java/com/isiteki/app/feature/month/MonthLifeMarks.kt#L54)

**Escenario.** Se abre el editor con 99 marcas. Otra alta ocupa la última plaza antes de que Room procese `GUARDAR`. La transacción protege correctamente el límite, pero la pantalla pierde la fecha y la etiqueta elegidas y solo muestra «No se pudo guardar».

**Arreglo y regresión.** Conservar el borrador con un indicador de guardado y cerrarlo al recibir `Ok`. Mostrar el motivo cuando llegue `TOO_MANY`. En un test del ViewModel, hacer que el repositorio rechace la primera escritura y acepte el reintento. La fecha y la etiqueta deben mantenerse.

## 8. Cambiar de escenario deja marcas del escenario anterior en Room

**Gravedad baja.** La carga de escenarios vacía las tablas mediante una lista explícita que omite `life_marks`. Cada carga genera un perfil nuevo, por lo que el filtro de perfil oculta las filas sobrantes. El test nuevo comprueba la inserción en una base vacía. [DebugToolsImpl.kt:114](../../app/src/debug/java/com/isiteki/app/debugtools/DebugToolsImpl.kt#L114) · [ScenarioWriter.kt:82](../../app/src/debug/java/com/isiteki/app/debugtools/ScenarioWriter.kt#L82)

**Escenario.** Cargar «Rangos y marcas» y después «Vacío». Una consulta directa a `life_marks` sigue devolviendo las tres filas, incluso después de haber eliminado su perfil.

**Arreglo y regresión.** Incluir `life_marks` en la limpieza transaccional de la base de prueba. El test debe pasar por la carga completa de los dos escenarios y comprobar `COUNT(*) = 0`, además de la lista observable.

## 9. La semana actual oculta su marca en el dibujo

**Gravedad baja.** El dibujo excluye la semana actual del relleno negro que forma el cuadrado hueco. Después pinta el halo y un rectángulo blanco sólido encima del contorno. [LifeCanvas.kt:124](../../app/src/main/java/com/isiteki/app/feature/month/LifeCanvas.kt#L124) · [LifeCanvas.kt:145](../../app/src/main/java/com/isiteki/app/feature/month/LifeCanvas.kt#L145)

**Escenario.** Marcar hoy. La línea aparece al tocar la semana, pero su casilla queda visualmente idéntica a la semana actual sin marca. Esto también sucede con las animaciones desactivadas.

**Arreglo y regresión.** Pintar el halo y conservar el interior hueco cuando la semana actual esté marcada. Una prueba de imagen debe distinguir la semana actual marcada de la actual sin marcar y conservar el halo en ambas.

## 10. «Quitados de hoy» pierde el borde del protagonista

**Gravedad baja.** El estado conserva `row.lead` al mover el hábito a los quitados. La fila ordinaria dibuja el borde de 2 dp y `SkippedRow` omite ese dato. [TodayHabitRow.kt:81](../../app/src/main/java/com/isiteki/app/feature/today/TodayHabitRow.kt#L81) · [TodayPlanParts.kt:72](../../app/src/main/java/com/isiteki/app/feature/today/TodayPlanParts.kt#L72)

**Escenario.** Elegir «Leer» como protagonista, quitarlo de hoy y desplegar «Quitados de hoy». Su fila pierde el borde aunque siga siendo el protagonista de esa fecha. Al restaurarlo, el borde reaparece.

**Arreglo y regresión.** Compartir el modificador de borde entre ambas filas. Una prueba de Compose debe comprobar la fila antes de quitarla, dentro de la sección desplegada y después de restaurarla.

## 11. `setLead` escribe un plan mensual en una base sin perfil

**Gravedad baja.** La operación valida el mes y, si recibe un id, busca el hábito. Con `habitId = null` llega directamente al `upsert` sin comprobar el perfil ni si había un plan que modificar. [RoomMonthPlanRepository.kt:69](../../app/src/main/java/com/isiteki/app/data/repository/RoomMonthPlanRepository.kt#L69)

**Escenario.** En una base vacía, `setLead(mesActual, null)` devuelve `Ok` y crea una fila en `month_plans`. Es reproducible desde el contrato del repositorio, aunque el onboarding normalmente impide llegar a Mes en ese estado.

**Arreglo y regresión.** Comprobar el perfil dentro de la transacción y devolver `NoProfile`. Con perfil, quitar un protagonista inexistente puede resolverse sin escritura. Probar ambos casos y verificar que `month_plans` sigue vacía.

## Sin hallazgos en

- **Rangos y progreso.** Los cambios de letra caen en 30, 105, 225, 455 y 765 horas. DOMINIO prevalece desde 60.000 minutos exactos. Los tests comprueban también el minuto anterior a cada salto. Las nuevas operaciones de reflexión, protagonista y marcas no crean registros, suman minutos, consumen escudo ni generan hitos. [RankRulesTest.kt:23](../../app/src/test/java/com/isiteki/app/domain/rules/RankRulesTest.kt#L23)
- **Calendario y resolución diaria.** La regla abre la reflexión el 25, la asigna al mes que se cierra y resuelve diciembre → enero. Del 1 al 7 permite preparar el mes en curso sin reflexión. `leadHabitOn` respeta el alta y el archivo por fecha, y HOY y AYER consultan cada uno su propio mes. [MonthPlanRules.kt:229](../../app/src/main/java/com/isiteki/app/domain/rules/MonthPlanRules.kt#L229) · [LeadHabitRules.kt:17](../../app/src/main/java/com/isiteki/app/domain/rules/LeadHabitRules.kt#L17) · [TodayRender.kt:76](../../app/src/main/java/com/isiteki/app/feature/today/TodayRender.kt#L76)
- **Geometría del horizonte.** La primera semana arranca en el lunes que contiene el nacimiento, y la primera fecha seleccionable se recorta al nacimiento. Esto cubre nacimientos en domingo, lunes y 29 de febrero. El último domingo de la cuadrícula es admisible y el lunes siguiente queda fuera. [LifeMarkRules.kt:40](../../app/src/main/java/com/isiteki/app/domain/rules/LifeMarkRules.kt#L40)
- **Migración 8 → 9.** Apliqué las cinco sentencias reales sobre el esquema v8 en SQLite en memoria y comparé columnas, índices y claves foráneas con una base creada desde `9.json`. Coincidieron. Un plan de muestra conservó todos sus valores, las cuatro columnas nuevas quedaron en `NULL` y `life_marks` empezó vacía. El `MigrationTest` instrumentado comprueba además filas de las tablas anteriores. [Migrations.kt:174](../../app/src/main/java/com/isiteki/app/data/local/Migrations.kt#L174) · [9.json](../../app/schemas/com.isiteki.app.data.local.IsitekiDatabase/9.json) · [MigrationTest.kt:235](../../app/src/androidTest/java/com/isiteki/app/data/local/MigrationTest.kt#L235)
- **Persistencia de marcas.** Alta, edición y borrado se ejecutan en transacción. El cupo cuenta solo etiquetas vivas del perfil, editar una de las 100 sigue permitido y borrar deja la fila con etiqueta vacía. Un id ajeno o ya borrado devuelve `NotFound`. [RoomLifeMarkRepository.kt:32](../../app/src/main/java/com/isiteki/app/data/repository/RoomLifeMarkRepository.kt#L32) · [Daos.kt:157](../../app/src/main/java/com/isiteki/app/data/local/Daos.kt#L157)
- **Contenido de «Rangos y marcas».** Los registros sembrados producen Cuerpo DOMINIO, Mente B, Profesión C y Familia E. El escenario asigna «Leer», tres fechas y la reflexión del mes anterior. La prueba de escritura comprueba que la cola de celebraciones queda vacía al cargarlo. [RanksScenario.kt:28](../../app/src/debug/java/com/isiteki/app/debugtools/RanksScenario.kt#L28) · [ScenarioWriterTest.kt:63](../../app/src/testDebug/java/com/isiteki/app/debugtools/ScenarioWriterTest.kt#L63)

## Correcciones (Claude, 2026-12-11)

Los 11 hallazgos se corrigieron. Cada uno lleva su test de regresión, salvo el 9, que es solo de dibujo y se comprueba en la «Prueba en el móvil».

| # | Corrección | Test de regresión |
| --- | --- | --- |
| 1 | `MonthPrep.openedLead`: si el formulario no tocó el protagonista, `LISTO` conserva el vigente (`preparedPlan`); si el formulario y Mes eligieron otros distintos, `prepVersionCheck` da `STALE` y no se escribe nada. | `CodexFase8cRegressionTest`, hallazgo 1 (dos tests) |
| 2 | `MonthPrep.closing` guarda el mes que se cerraba al abrir. Si `LISTO` solo falla por `REFLECTION_NOT_ALLOWED`, `isRetryAfterClosing` reconoce la repetición exacta (plan, cambios, altas y la misma reflexión ya guardada) y devuelve `Ok` sin escribir. Una reflexión distinta sigue rechazada. | `CodexFase8cRegressionTest`, hallazgo 2 |
| 3 | `prepLeadCandidates`: los que siguen y existen algún día del mes tal como los deja el formulario (`canLead`, con `SIGUE` deshaciendo el archivo pendiente). Lo usan el borrador, la lista de la pantalla, el toque y la validación. | `CodexFase8cRegressionTest`, hallazgo 3 |
| 4 | `SALTAR` deja la reflexión en `null` (se conserva la guardada, y el resumen la enseña); desmarcarlo todo y `SIGUIENTE` deja una vacía, que borra la guardada. Una vacía sin nada guardado no crea fila. | `CodexFase8cRegressionTest`, hallazgo 4 (dos tests), y `PrepareViewModelTest` |
| 5 | VIDA lista aparte, bajo `FUERA DE TU HORIZONTE`, las marcas que quedan fuera de la cuadrícula; se abren, se mueven y se borran desde ahí. Siguen contando para el tope de 100. | `MonthViewModelTest`, hallazgo 5 |
| 6 | El lienzo de VIDA tiene una acción semántica `Elegir esta semana` (la actual), que lleva a sus marcas y a `MARCAR FECHA` sin tocar coordenadas. El proyecto no tiene tests de Compose: se prueba la misma acción en el ViewModel (`selectCurrentWeek`). | `MonthViewModelTest`, hallazgo 6 |
| 7 | `GUARDAR` deja el borrador abierto (`saving`) hasta que Room responde: con `Ok` se cierra, con `Invalid` muestra el motivo y con una excepción, `No se pudo guardar.`, sin perder fecha ni etiqueta. | `MonthViewModelTest`, hallazgo 7 |
| 8 | `SCENARIO_TABLES` incluye `life_marks`. | `ScenarioTablesTest`: compara la lista con las tablas del JSON del esquema vigente, así que una tabla futura también falla si se olvida |
| 9 | La semana actual marcada se dibuja hueca con su contorno blanco, con el halo intacto. | Sin test automático (no hay tests de imagen); «Prueba en el móvil» |
| 10 | `SkippedRow` usa el mismo `leadBorder` que la fila normal. | `TodayPlanViewModelTest`, hallazgo 10 (el estado; el dibujo, en el móvil) |
| 11 | `setLead` devuelve `NoProfile` sin perfil y no escribe si no cambia nada. | `CodexFase8cRegressionTest`, hallazgo 11 |
