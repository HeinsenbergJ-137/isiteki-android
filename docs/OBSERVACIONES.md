# Observaciones técnicas pendientes

Cosas que se han visto al trabajar y que hay que tener en cuenta más adelante: riesgos, deuda técnica, comprobaciones que faltan. **No es el buzón de ideas**: aquí no hay features nuevas (esas van a `IDEAS_INBOX.md`). Si una observación pide cambiar una regla del producto o una decisión, se resuelve con una entrada en `DECISIONS.md` y la aprobación del equipo humano.

Estados: ABIERTA · RESUELTA · DESCARTADA. Al cerrar una, se deja con su estado, la fecha y cómo se cerró (commit, PR o decisión), en vez de borrarla.

---

### O-001 · El onboarding pide la exención directa de batería

- **Estado**: RESUELTA (2026-12-13, D-048): el onboarding abre la lista general de optimización de batería, como Ajustes > Avisos, y el permiso sale del manifiesto. Lint ya no da `BatteryLife` y `ArchitectureTest` impide que vuelva.
- **Qué pasa**: el paso de avisos del onboarding (`feature/onboarding/OnboardingStepsSchedule.kt`, solo en HONOR y Huawei) abre `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, y `AndroidManifest.xml` declara el permiso `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`. Google Play restringe ese permiso a casos de uso concretos, y una app de hábitos probablemente no entra. Android Lint ya lo avisa (`BatteryLife`). Ajustes > Avisos (D-038) **no** lo usa: abre la lista general del sistema.
- **Cuándo**: antes de publicar en Play. No hace falta para el APK firmado de instalación directa.
- **Opciones**: (a) que el onboarding abra la lista general como Ajustes (`ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS`) y quitar el permiso del manifiesto; (b) mantenerlo y justificarlo ante Play. Recomendación: (a).
- **Necesita**: decisión del equipo humano (cambia el onboarding).

### O-002 · La línea de batería de Ajustes no se ha visto en pantalla

- **Estado**: ABIERTA: se cierra en el punto 1 de `docs/PRUEBA_MOVIL_PUBLICACION.md`.
- **Qué pasa**: el aviso `[Optimización de batería activa. Los avisos pueden llegar tarde.]` con `AJUSTAR` (D-038) está cubierto por tests del ViewModel, pero no se ha visto en el móvil. En el HONOR 400 la app ya está exenta (`adb shell dumpsys deviceidle whitelist` da `User,com.isiteki.app`), así que ahí la línea no sale.
- **Cómo se cierra**: en la «Prueba en el móvil» de la PR #11. Se pone Isiteki en «optimizar batería» desde los ajustes del sistema, se vuelve a Ajustes (debe salir la línea), se toca `AJUSTAR`, se quita la optimización y se vuelve (la línea desaparece). Con eso queda vista en los dos estados.

### O-003 · ktlint no detecta imports sin usar

- **Estado**: RESUELTA (2026-12-13, opción (a), D-048): `ArchitectureTest` falla con imports sin usar en todos los conjuntos de fuentes (delegados y operadores exentos); se quitaron los 39 que había.
- **Qué pasa**: con ktlint 1.8.0 y el estilo `android_studio` de `.editorconfig`, un import sin usar pasa `ktlintCheck` sin error. Se comprobó añadiendo un `import java.util.UUID` sin uso y bien ordenado: `ktlintCheck` en verde. Sí detecta el orden de los imports (`import-ordering`). Al partir archivos se quedan imports sobrantes sin que nada avise (pasó con `MorningReviewScreen.kt` y `SettingsScreen.kt`, limpiados a mano).
- **Opciones**: (a) añadir a `ArchitectureTest` una regla de texto (un import cuyo nombre simple no aparece en el resto del archivo), con cuidado con los que se usan sin nombrarse, como `getValue` y `setValue` de los delegados `by`; (b) «Optimize imports» del IDE antes de cada commit, sin comprobación automática; (c) buscar una regla de ktlint o de Android Lint que lo cubra.
- **Necesita**: elegir opción. Es de calidad de código, no de producto.

### O-004 · Enlaces de las auditorías a código que ha cambiado

- **Estado**: DESCARTADA para los informes ya escritos (opción (a), 2026-12-13): son históricos y su texto cita archivo y línea. Los informes nuevos enlazan al commit revisado (opción (b)).
- **Qué pasa**: los enlaces de `docs/audit/*.md` ya son relativos (D-038), pero apuntan al código de hoy y no al que se revisó. 10 llevan a archivos que se movieron o borraron en refactors anteriores (por ejemplo `ui/screens/…` o `XpRules.kt`), y muchas anclas `#LN` ya no caen en la línea citada. Solo el de `AppContainer.kt#L276` (Fase 8) se fijó a su commit, porque lo desplazó la Fase 8.1.
- **Opciones**: (a) dejarlo así: los informes son históricos y su texto cita el archivo y la línea; (b) pasar los enlaces a enlaces permanentes de GitHub al commit revisado, que cada informe nombra en su cabecera. Para los informes nuevos conviene (b) desde el principio.
- **Necesita**: nada urgente. Decidir cuando se escriba el siguiente informe de Codex.

### O-005 · Archivos cerca del límite de 300 líneas

- **Estado**: RESUELTA (2026-12-13): `AppContainer.kt` se partió en `CloudContainer.kt` y `ReminderContainer.kt` (D-046). `Pickers.kt` (295) y `Entities.kt` (293) siguen bajo el límite; la regla de §6.3 se aplica cuando lo pasen.
- **Qué pasa**: `ui/components/Pickers.kt` tiene 295 líneas y `data/local/Entities.kt` 290. `AppContainer.kt` bajó a 264 al sacar los vigilantes a `AppWatchers.kt`.
- **Cómo se cierra**: en cuanto un cambio los haga pasar de 300, se parten en el mismo PR (ARCHITECTURE.md §6.3): `Entities.kt` por tabla (§5.2) y `Pickers.kt` por tipo de selector.

### O-006 · Aviso de tarea en la hora repetida del cambio de hora

- **Estado**: RESUELTA (2026-12-13, D-048): `remindersBetween` toma la primera ocurrencia de la hora posterior al inicio de la ventana antes de filtrar, y `findDelivery` reconoce la segunda. Vale para hábitos, tareas, mañana y noche. Tests en `ReminderTimingRulesTest` y `ReminderDeliveryTest`.
- **Qué pasa**: el día del cambio de hora de octubre, una tarea programada para la segunda vez que ocurre una hora (p. ej. las segundas 02:30) puede quedarse sin aviso: `taskRemindersOn` la convierte en la primera ocurrencia, ya pasada (Codex, Fase 9, hallazgo 5).
- **Cómo se cierra**: resolver la ocurrencia válida antes de filtrar por instante y ampliar el test de la hora repetida.

### O-007 · Tests de tareas que faltan

- **Estado**: CERRADA (2026-12-12, Fase 12): doble toque con el repositorio suspendido en `TasksViewModelTest` y `TodayTasksViewModelTest` (`GatedTaskRepository`), carrera completar/borrar con Room real en `RoomContractTest` (18 de 18 en el HONOR) y URI única en el `PendingIntent` que abre la app desde un aviso.
- **Qué pasa**: faltan el doble toque con el repositorio suspendido en los ViewModel de tareas y la carrera completar/borrar con Room real en `RoomContractTest`; y el `PendingIntent` que abre la app desde una notificación se distingue solo por el código del id (Codex, Fase 9, hallazgos 9 y 10).
- **Cómo se cierra**: añadir los tres casos y ejecutar los instrumentados en el móvil.

### O-008 · Alarmas tras reiniciar el móvil de noche

- **Estado**: RESUELTA en código (2026-12-13, D-048): `BootAlarmStore` (almacenamiento protegido del dispositivo) y `LockedBootReceiver` con `LOCKED_BOOT_COMPLETED`; tests en `BootAlarmRulesTest`. Falta verlo en el móvil (punto 5 de la prueba).
- **Qué pasa**: tras un reinicio, las alarmas se reprograman con `BOOT_COMPLETED`, que llega al primer desbloqueo. Si el móvil se reinicia a las 06:50 y no se desbloquea hasta las 07:10, la alarma de las 07:00 no suena (Codex, Fase 10, hallazgo 4).
- **Cómo se cierra**: guardar la próxima alarma en almacenamiento protegido del dispositivo y restaurarla con `LOCKED_BOOT_COMPLETED`.


### O-009 · Límite de 200 abiertas y altas repetidas desde el asistente

- **Estado**: RESUELTA en código (2026-12-13, D-048): RPC `mcp_add_task` bajo el bloqueo por cuenta y `request_id` idempotente; test `supabase/tests/mcp_add_task_test.sql` (`ALTAS OK`). Falta ejecutarlo en el proyecto desplegado.
- **Qué pasa**: `add_task` cuenta las abiertas y después inserta, así que dos llamadas a la vez con 199 abiertas pueden dejar 201; y si se pierde la respuesta de un alta, el reintento crea otra tarea (Codex, Fase 12, hallazgo 7). Con 2 usuarios es improbable y no rompe nada.
- **Cómo se cierra**: imponer el límite en la base (disparador con el bloqueo por cuenta que ya pone `tasks_before_write`) y aceptar en `add_task` una clave de idempotencia por operación.

### O-010 · Títulos de tarea que caben en el móvil y no en la nube

- **Estado**: CERRADA (2026-12-12, Fase 12): la tabla `tasks` admite hasta 640 puntos de código, así que cabe cualquier título de 80 grafemas que acepte el móvil; el servidor MCP comprueba los dos límites.
- **Qué pasa**: el móvil limita el título a 80 grafemas, pero la tabla `tasks` a 200 puntos de código. 80 emojis compuestos (familias, banderas) pasan en el móvil y la nube los rechaza al sincronizar (Codex, Fase 12, hallazgo 8). El servidor MCP ya comprueba los dos límites.
- **Cómo se cierra**: que `validateTask` compruebe también los 200 puntos de código, o subir el límite de la tabla (por ejemplo, 640) antes de crear el proyecto.

### O-011 · Prueba HTTP del servidor MCP

- **Estado**: ABIERTA hasta desplegar: el script `supabase/tests/mcp_e2e.ts` recorre las 5 herramientas, la clave, el aislamiento entre cuentas, la rotación y la anulación (pasos en `supabase/README.md`). Se cierra cuando da `MCP E2E OK` y `MCP E2E ANULADO OK`.
- **Qué pasa**: `mcp_tokens_test.sql` prueba el enlace en la base, pero falta una prueba de punta a punta con dos cuentas contra la función desplegada: las cinco herramientas, rotación, anulación y que una cuenta no toca las tareas de la otra; y la secuencia `initialize` → `tools/list` → `tools/call` de Claude (Codex, Fase 12, hallazgo 11). Tampoco se han ejecutado aún los tests de `rules.ts` en Deno (Codex los pasó en Node).
- **Cómo se cierra**: al desplegar, un script con dos enlaces de prueba que recorra las herramientas, y `deno test supabase/functions/mcp/rules_test.ts`.

### O-012 · Correo del código y recorrido del segundo usuario

- **Estado**: ABIERTA hasta crear el proyecto: SMTP propio en Auth y prueba con dos cuentas (punto 7 de la prueba).
- **Qué pasa**: el correo que trae Supabase por defecto solo entrega a miembros del equipo del proyecto y con un límite muy bajo por hora: el segundo usuario puede no recibir el código. Además, nada de la Fase 11 ni de la 12 se ha probado contra un proyecto real.
- **Cómo se cierra**: configurar SMTP propio en Auth (y la plantilla con `{{ .Token }}`), y probar con el APK firmado y dos cuentas: acceso, aislamiento RLS, las cinco herramientas MCP, rotación y anulación del enlace, y una alarma creada desde el asistente.

### O-013 · Entrega puntual de lo que crea el asistente

- **Estado**: RESUELTA (2026-12-13, D-047): WorkManager (`isiteki-sync` de 1 h con red y `isiteki-sync-soon`), coordinado por `SyncDriver`; la pasada de fondo reprograma los avisos. Sin push: con la app cerrada, lo que crea el asistente llega cuando Android ejecuta el trabajo.
- **Qué pasa**: la sincronización de fondo es una alarma inexacta cada hora que Android puede retrasar en Doze, y el receptor hace la red dentro de `goAsync()`. Una tarea con hora creada por el asistente puede llegar al móvil después de su hora. El servidor ya avisa al asistente de que pida abrir Isiteki si falta menos de una hora.
- **Cómo se cierra**: pasar la bajada de fondo a WorkManager (con red y reintentos) y, si se quiere puntualidad con la app cerrada, una señal de entrega (notificación push) probada con la pantalla apagada y el ahorro de batería.

### O-014 · Exportar y restaurar todos los datos antes de cambiar de firma

- **Estado**: RESUELTA en código (2026-12-13, D-046): `EXPORTAR` y `RESTAURAR` en Ajustes > DATOS y en el onboarding, con `BackupRulesTest`, `BackupZipTest`, `BackupViewModelTest` y `BackupFilesTest` (instrumentado). Antes de pasar el móvil de Jesús a release: exportar desde la debug, guardar el archivo y restaurarlo en la release (punto 6 de la prueba).
- **Qué pasa**: pasar un móvil de la compilación debug a la release obliga a desinstalar, y la Fase 11 solo sincroniza tareas: se perderían hábitos, registros, revisiones, horas e hitos (D-043 corregida).
- **Cómo se cierra**: una exportación y restauración completas y verificadas (o sincronizar todas las tablas) antes de pasar el móvil de Jesús a release.

### O-015 · Sincronización: lo que falta de la auditoría de la pila

- **Estado**: RESUELTA salvo el punto 9 (2026-12-13, D-047 y D-048). 5: `TaskSyncRoomTest` (Room real, 501 filas) y cortes del proceso en `SyncTasksTest`. 14: «Reiniciar mis datos» sale antes de la cuenta. 15: Ajustes muestra el resultado de cualquier pasada y distingue 429 de 5xx. 16: ver O-009. 17: sin «Avisos puntuales», la alarma caduca a los 3 min. Punto 9 abierto hasta desplegar: revisar los registros de Supabase con un enlace desechable (`supabase/README.md`). Queda fuera la renovación del token, que aún trata 429 y 5xx como sin conexión (riesgo bajo).
- **Qué pasa**:
  - 5: la pasada ya no se cancela a sí misma y guarda el cursor por página, pero falta la prueba con Room real, 501 filas y el observador activo.
  - 9: el secreto del asistente va en la URL (`?key=`); los conectores personalizados de Claude no admiten cabeceras propias. Riesgo aceptado en D-045 con 2 usuarios; comprobar qué guardan los registros de Supabase con un enlace desechable.
  - 14: «Reiniciar mis datos» (solo debug) conserva la sesión y el cursor: el perfil nuevo se ligaría a la cuenta con el cursor avanzado y no bajaría las tareas antiguas.
  - 15: las sincronizaciones automáticas no actualizan la línea de Ajustes, y 429 y 5xx se muestran igual.
  - 16: el tope de 200 abiertas se puede pasar entre el móvil y el asistente (ver O-009).
  - 17: sin el permiso de alarmas exactas, una alarma fuerte puede sonar hasta 5 minutos en vez de 3.
- **Cómo se cierra**: cada punto con su test; el 14 y el 16 antes de desplegar si se quiere el tope en la nube.
