# Registro de decisiones

Aquí se registran las decisiones técnicas y de producto. La más reciente va arriba. Una decisión no se borra: si cambia, se crea una nueva que la sustituye y la anterior pasa a "Sustituida por D-XXX".

## Plantilla

```markdown
### D-001 · Título corto

- **Fecha**: AAAA-MM-DD
- **Tipo**: Técnica | Producto
- **Estado**: Propuesta | Aceptada | Sustituida por D-XXX
- **Contexto**: qué problema o pregunta la motiva (1-2 líneas).
- **Decisión**: qué se decide.
- **Alternativas descartadas**: opciones valoradas y por qué no.
- **Consecuencias**: qué cambia y qué se acepta a cambio.
- **Revisado por**: equipo / Claude / Codex (modelo usado).
- **Origen**: enlace a la idea en `IDEAS_INBOX.md`, si viene de ahí.
```

---

<!-- Las decisiones se añaden debajo de esta línea, la más reciente arriba. -->

### D-048 · Cierre de observaciones antes de publicar

- **Fecha**: 2026-12-13
- **Tipo**: Técnica | Producto
- **Estado**: Aceptada en código (rama `feat/cierre-publicacion`, apilada sobre la Fase 12). Pendiente de la «Prueba en el móvil» única de `docs/PRUEBA_MOVIL_PUBLICACION.md` y del despliegue de Supabase.
- **Contexto**: Jesús quiere publicar hoy (2026-12-13) y pide cerrar todo lo pendiente salvo crear el proyecto de Supabase, que hace con él.
- **Decisión**:
  1. **Una sola «Prueba en el móvil»** para toda la pila sin fusionar (8.1 a 12 y este cierre), sobre la punta. Si pasa, las PR se fusionan en orden.
  2. **Batería (O-001)**: el onboarding abre la lista general (`ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS`) y sale `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` del manifiesto; `ArchitectureTest` impide que vuelva. Deja de bloquear Play.
  3. **Avisos y cambio de hora (O-006)**: se resuelve la ocurrencia válida antes de filtrar por instante (hábitos, tareas, mañana y noche). Si el aviso sigue pendiente, también suena en la segunda ocurrencia de la hora repetida.
  4. **Alarmas tras reiniciar (O-008)**: cada alarma fuerte guarda una copia mínima (id, día, instantes, título y texto) en el almacenamiento protegido del dispositivo, y `LockedBootReceiver` la arma con `LOCKED_BOOT_COMPLETED`. Bloqueado suena en el canal de alarmas sin pantalla completa; la app no abre la base ni el modo hasta el desbloqueo. Se acepta que el título de esas alarmas viva sin cifrar por credenciales.
  5. **Asistente (O-009)**: las altas del asistente pasan por la RPC `mcp_add_task` (solo `service_role`), que cuenta e inserta bajo el bloqueo por cuenta; `request_id` opcional hace idempotente un reintento (huella de título, fecha, hora y alarma; 7 días; `request_id_mismatch` y `REQUEST_DELETED`). El móvil nunca se rechaza en la nube: su tope sigue en `TaskRules.kt`.
  6. **Sincronización (O-015)**: «Reiniciar mis datos» sale antes de la cuenta; Ajustes muestra el resultado de cualquier pasada y distingue 429 de 5xx (ambos reintentan de fondo); cancelar la verificación del código no deja sesión abierta; sin «Avisos puntuales», una alarma caduca a los 3 min.
  7. **Calidad (O-003)**: `ArchitectureTest` falla con imports sin usar.
- **Alternativas descartadas**: probar cada rama por separado (no cabe en el día); tope de 200 con disparador que rechace filas (atascaría la subida por lotes del móvil); push para la entrega puntual (otra fase).
- **Consecuencias**: O-001, O-003, O-006, O-008, O-009, O-013, O-014 y O-015 (salvo el punto 9) quedan resueltas en código; O-002, O-011 y O-012 se cierran en la prueba y el despliegue.
- **Revisado por**: Claude (Opus 5.5) con revisores Haiku por bloque; hallazgos corregidos.

### D-047 · Sincronización de fondo con WorkManager

- **Fecha**: 2026-12-13
- **Tipo**: Técnica
- **Estado**: Aceptada en código (rama `feat/cierre-publicacion`). Amplía D-044.
- **Contexto**: O-013: la alarma inexacta de cada hora con `goAsync()` podía retrasarse en Doze o cortarse.
- **Decisión**: un trabajo periódico único `isiteki-sync` de 1 h con red, espera exponencial y `UPDATE`, coordinado por `SyncDriver` (`domain/usecase`). Si una pasada en primer plano no termina, se pide `isiteki-sync-soon` (nunca más de una esperando y sin perder un cambio durante una pasada en marcha). La pasada de fondo reprograma los avisos. Se quita en modo prueba y al salir de la cuenta. La alarma antigua se cancela al arrancar. Una fila que la nube no admite deja la pasada en `STUCK`: sigue pendiente y se reintenta en la siguiente pasada normal, sin reintentos rápidos. Dependencia nueva: `androidx.work:work-runtime` 2.12.0.
- **Alternativas descartadas**: push (otra fase, si hace falta puntualidad con la app cerrada); seguir con AlarmManager.
- **Consecuencias**: con la app cerrada, lo que crea el asistente llega cuando Android ejecuta el trabajo (ventanas de Doze), no al instante.
- **Revisado por**: Claude (Opus 5.5) y revisor Haiku (6 hallazgos corregidos).

### D-046 · Copia de todos los datos

- **Fecha**: 2026-12-13
- **Tipo**: Técnica | Producto
- **Estado**: Aceptada en código (rama `feat/cierre-publicacion`). Cierra O-014.
- **Contexto**: pasar un móvil de debug a release obliga a desinstalar, y solo se sincronizan las tareas.
- **Decisión**: Ajustes > DATOS ofrece `EXPORTAR` y `RESTAURAR`, también desde el paso 1 del onboarding. La copia es un ZIP con la base de Room entera, en un archivo sin WAL, y un manifiesto con el formato, el esquema, la fecha y los ajustes locales; no hay exportación tabla a tabla, así viaja todo y se restaura con las migraciones reales. Restaurar valida la copia (manifiesto, esquema entre 2 y el actual, `integrity_check`, Room con las migraciones y un perfil), la enseña en una línea y espera `SUSTITUIR MIS DATOS`, sin ventana. Confirmar deja la copia y su manifiesto listos y reinicia la app (`RestartActivity`, proceso `:restart`). En el arranque, antes de abrir Room y la cuenta, `PendingRestore` reinicia el cursor de tareas (escritura síncrona), aplica los ajustes y pone la copia en su sitio apartando la base actual, que solo se borra si todo salió bien; cada paso se puede repetir. Con sesión abierta, las tareas de la cuenta mandan sobre las de la copia (`Tus tareas de la cuenta mandan sobre las de la copia.`); los borrados de la nube son definitivos. No viajan la fecha simulada, el enfoque ni la sesión de Supabase. Solo datos reales: en modo prueba no se exporta ni se restaura.
- **Alternativas descartadas**: JSON tabla a tabla (un serializador por tabla y riesgo de olvidar una); sincronizar todas las tablas (mucho más alcance).
- **Consecuencias**: `AppContainer` se parte en `CloudContainer` y `ReminderContainer` (ARCHITECTURE §6.3).
- **Revisado por**: Claude (Opus 5.5) y revisor Haiku (9 hallazgos corregidos, uno alto: el cursor se podía perder al reiniciar).

### D-045 · Servidor MCP propio para que un asistente organice las tareas

- **Fecha**: 2026-12-12
- **Tipo**: Técnica | Producto
- **Estado**: Aceptada en código (Fase 12, orden de D-041). Pendiente de desplegar en el proyecto de Supabase (después de D-044) y de la «Prueba en el móvil» con Claude.
- **Contexto**: D-041 pide un servidor MCP propio y remoto para que un asistente (Claude) lea y organice el día conversando, desde el móvil y para los dos usuarios.
- **Decisión**:
  - **Edge Function `mcp`** (`supabase/functions/mcp`, MCP por HTTP sin estado, SDK oficial) con 5 herramientas: `list_tasks` (vistas `today`, `inbox`, `upcoming`, `done_today`, `all`, y la fecha de hoy del usuario), `add_task`, `update_task`, `complete_task` y `delete_task` (tombstone; pide confirmación). **Solo tareas**: hábitos y progreso siguen en el backlog.
  - **Enlace secreto** en vez de OAuth: Ajustes > CUENTA > Asistente > `CREAR ENLACE` devuelve una URL `…/functions/v1/mcp?key=isk_<64 hex>` que se pega en Claude como conector personalizado. Se muestra una vez; la nube guarda solo su **sha256** (`mcp_tokens`). Un usuario tiene como mucho un enlace vivo: crear otro anula el anterior y `ANULAR` corta el acceso al momento.
  - El **usuario sale siempre del secreto** (`mcp_user_for_token`, solo para `service_role`), nunca de lo que diga el asistente; toda consulta filtra por ese `user_id`. El servidor usa la clave de servicio, así que el filtro es obligatorio en cada consulta.
  - Las **mismas reglas que el móvil** (`rules.ts` copia `TaskRules.kt`: título 1 a 80 grafemas, 200 abiertas, sin fecha pasada, hora solo con fecha, alarma solo con hora). «Hoy» es el día local en la zona del móvil al crear el enlace.
  - Las escrituras pasan por el disparador de D-044 (revisión nueva, tombstone definitivo, el último que escribe gana), así que el móvil las baja en su siguiente sincronización (como mucho 1 h, o al abrir la app).
  - Los títulos son texto del usuario: las descripciones de las herramientas lo dicen para que el asistente no los trate como órdenes.
- **Pasos para activarlo** (después de los de D-044): aplicar `supabase/migrations/20261212130000_mcp_tokens.sql`; ejecutar `supabase/tests/mcp_tokens_test.sql` (debe terminar en `MCP OK`); desplegar la función con `verify_jwt = false` (`supabase/config.toml`); crear un enlace en el móvil y añadirlo en Claude.
- **Alternativas descartadas**: OAuth completo (mucho más trabajo para 2 usuarios; se puede añadir después sin cambiar las herramientas); el MCP oficial de Supabase (acceso total a la base, D-041); guardar el secreto en claro; un enlace por dispositivo (más superficie sin necesidad).
- **Consecuencias**: quien tenga el enlace ve y cambia las tareas de ese usuario (no los hábitos); el texto del diálogo lo avisa. El secreto viaja en la URL, así que puede quedar en registros del proxy de Supabase: se acepta con 2 usuarios de confianza y se mitiga anulando.
- **Revisión de Codex** (`docs/audit/codex-fase12-review.md`, 14 hallazgos): un enlace vivo por usuario con índice único y bloqueo; escrituras del MCP condicionadas a la revisión leída; revisiones de `tasks` en orden de confirmación por cuenta (corrige la migración de D-044, aún sin desplegar); `503` si la base falla; `CREAR ENLACE` con dos toques y sin diálogo, y la copia marcada como sensible. Pendiente: O-009 a O-011.
- **Revisado por**: Claude (Opus 5.5) + Codex: `docs/audit/codex-fase12-review.md`.

### D-044 · Cuentas con Supabase y sincronización de tareas

- **Fecha**: 2026-12-12
- **Tipo**: Técnica | Producto
- **Estado**: Aceptada en código (Fase 11, orden de D-041). **Falta crear el proyecto de Supabase** (lo aprueba Jesús: es un servicio externo) y ejecutar en él la migración y la prueba de RLS.
- **Decisión**:
  - **Cuenta con código por correo** (Supabase Auth, OTP): Ajustes > CUENTA > `ENTRAR`, el correo, y el código de 6 cifras que llega. Sin contraseñas. `SALIR` borra la sesión del móvil; los datos locales se quedan.
  - **Solo se sincronizan las tareas** (lo que necesita el MCP, Fase 12). Hábitos, registros y el resto siguen solo en el móvil (backlog). Nada local-only (`future_self`, `month_plans`, `day_notes`, `life_marks`, hitos) sube nunca.
  - **Servidor**: tabla `public.tasks` (`supabase/migrations/20261212120000_tasks.sql`) con **RLS por `auth.uid()`**: cada cuenta ve y escribe solo lo suyo y el dueño lo pone la nube, nunca el móvil. Sin `DELETE` (tombstones). Un disparador decide los conflictos: **un borrado es definitivo**, **una escritura más antigua no pisa la guardada** (el último que escribe gana, por `updated_at` del cliente) y cada escritura aceptada lleva una **revisión** nueva de una secuencia.
  - **Móvil** (`SyncTasks`): sube lo pendiente (`sync_status = PENDING`), marca subido solo lo que no cambió mientras subía, baja por revisión desde un cursor y mezcla con `mergeRemote` (`SyncRules.kt`, puro y con tests). Las que la nube rechazó se bajan tal como están allí.
  - **Cuándo**: al cambiar las tareas (con 2 s de pausa), al abrir la app y cada hora en segundo plano (`SyncAlarm`, inexacta) mientras hay sesión; así una tarea creada por un asistente suena aunque no se abra la app.
  - El perfil del móvil se liga a la primera cuenta (`profiles.remote_user_id`); otra cuenta en ese móvil no sincroniza (`Este móvil ya está ligado a otra cuenta.`). **El modo prueba (D-019) nunca sincroniza.**
  - Cliente HTTP propio (`HttpURLConnection` y `org.json`, sin dependencias) en vez de `supabase-kt`: solo hacen falta cuatro llamadas, y así no entran Ktor ni el plugin de serialización.
  - La URL y la clave publicable van en `supabase.properties` (raíz, se puede subir al repo: son públicas, la seguridad es RLS). Sin ese archivo, la app funciona igual y CUENTA no sale.
- **Pasos para activarlo** (cuando Jesús apruebe crear el proyecto): crear el proyecto `isiteki`; aplicar la migración; ejecutar `supabase/tests/rls_tasks_test.sql` (debe terminar en `RLS OK`); en Auth > Email, que la plantilla «Magic Link» incluya `{{ .Token }}` (el código); escribir `supabase.properties`; compilar.
- **Alternativas descartadas**: sincronizar ya todas las tablas (mucho más trabajo y riesgo; el MCP solo necesita tareas); contraseña (más fricción); enlace mágico (necesita enlaces profundos); `supabase-kt` (dependencias pesadas para cuatro llamadas).
- **Revisado por**: Claude (Opus 5.5) + Codex: la revisión de la Fase 11 no llegó a guardarse; la hizo la auditoría de la pila, `docs/audit/codex-pila-review.md`, con sus correcciones.

### D-043 · APK firmado para el segundo usuario

- **Fecha**: 2026-12-12
- **Tipo**: Técnica
- **Estado**: Aceptada (paso del orden de D-041, antes de que el segundo usuario instale la app)
- **Decisión**:
  - `assembleRelease` firma con una clave propia (RSA 4096, válida 10.000 días) si existe `keystore.properties` en la raíz (fuera de Git, como `*.jks`). La clave y sus datos viven en `%USERPROFILE%\.isiteki\` de la máquina de Jesús: **hay que copiar esa carpeta a un sitio seguro**. Sin esa clave no se puede actualizar la app instalada con ella: habría que desinstalar y se perderían los datos.
  - `versionCode` sube con cada APK que se reparte (Android no instala encima una versión igual o menor): `10` / `0.10.0` en la Fase 10.
  - La compilación debug y la de release comparten `applicationId` pero no firma: **no se instala una encima de la otra** sin desinstalar. El segundo usuario instala la de release en un móvil limpio. Jesús sigue con la debug (y su DEPURACIÓN). **Corrección (2026-12-12, auditoría de la pila, hallazgo 11)**: la Fase 11 solo sincroniza tareas, así que pasar de debug a release (desinstalar) borraría hábitos, registros, revisiones, horas e hitos. No se cambia de firma en un móvil con progreso hasta tener una exportación y restauración completas y verificadas (pendiente, O-014).
- **Alternativas descartadas**: firmar la release con la clave debug de la máquina (su contraseña es pública y cambia si se reinstala el SDK); cambiar el `applicationId` de la debug (la debug ya instalada no se actualizaría y también perdería sus datos).
- **Revisado por**: Claude (Opus 5.5).

### D-042 · Alarmas fuertes: AVISO o ALARMA por hábito y por tarea

- **Fecha**: 2026-12-12
- **Tipo**: Producto | Técnica
- **Estado**: Aceptada (Fase 10; orden de D-041, pedida por Jesús: «alarmas que suenen fuerte y hagan acordar»; hecha sin especificación previa porque Jesús pidió avanzar sin poder probar)
- **Decisión**:
  - Cada hábito (en Mes, hoja del hábito) y cada tarea con hora (en su hoja) eligen **cómo suena** su aviso: `AVISO` (la notificación de D-029, por defecto) o `ALARMA`. Vale desde que se cambia; no es un cambio por fecha ni toca la historia, horas, racha ni semana.
  - Una `ALARMA` usa el canal `alarmas`: **sonido de alarma del sistema con uso «alarma»** (suena también con el móvil en silencio o vibración; «No molestar» lo decide el sistema), **en bucle** (`FLAG_INSISTENT`) y con vibración larga. Suena como mucho **3 minutos** (`ALARM_RING_MINUTES`): después se calla y queda en la bandeja con sus botones.
  - **Pantalla completa** sobre el bloqueo (`AlarmActivity`): título, texto, `HECHO`, `+10 MIN` (si aún cabe) y `APAGAR`. Los botones mandan las mismas órdenes que los de la notificación, revalidadas igual (D-029, D-041). Es la **excepción registrada a D-030 y a «nada de popups»** que aprobó D-041. En Android 14+ la pantalla completa necesita un permiso aparte: si falta, Ajustes > Avisos muestra `Alarmas a pantalla completa  NO ›` y la alarma suena igual como notificación.
  - Se programa con `setAlarmClock` si hay «Avisos puntuales» (el sistema la trata como un despertador y no la retrasa por batería); si no, como cualquier aviso.
  - La mañana, la noche y la notificación de `Ya no se puede aplazar hoy.` nunca son alarma (`ringsAsAlarm`). Una tarea sin hora no guarda alarma (`taskAlarm`). Las filas con alarma lo dicen junto a la hora: `07:00 · ALARMA`.
- **Cómo se implementa**: `AlarmRules.kt` (puras, con tests), `Habit.alarm` y `Task.alarm`, **Room v11** (`MIGRATION_10_11`: columna `alarm` en `habits` y `tasks`, `0` en todo lo que existía), `HabitRepository.setAlarm`, `TaskRepository.update(alarm = …)`, `Reminder.alarm`; en Android, el canal `alarmas`, `ReminderNotifier.quiet`, `ReminderScheduler.scheduleQuiet` y `canUseFullScreen`, y `AlarmActivity`. La Fase de Cuentas usará la v12.
- **Alternativas descartadas**: un servicio en primer plano que reproduzca el sonido (más permisos y más batería para lo mismo); alarma sin límite de tiempo (si no estás, suena toda la noche); alarma también para la mañana y la noche (son recordatorios de rutina, no compromisos con hora).
- **Revisado por**: Claude (Fable 5.2 / Opus 5.5) + Codex (`gpt-6.2-astra`, esfuerzo alto): `docs/audit/codex-fase10-review.md`.
- **Origen**: idea 18 de `IDEAS_INBOX.md`, aprobada en D-041.

### D-041 · Tareas e inbox, y el camino al MCP

- **Fecha**: 2026-12-12
- **Tipo**: Producto | Técnica
- **Estado**: Aceptada (Fase 9; pedida y aprobada por Jesús en la sesión, sin especificación previa)
- **Contexto**: Jesús quiere que él y su primo usen ya la app, y que sirva de puente con un asistente (Claude) que organice el día conversando. Para eso faltan tres cosas: **tareas sueltas** (lo que se hace una vez, que un hábito no cubre), **alarmas que no se puedan ignorar** y un **servidor MCP**. Un asistente no puede leer la base de un móvil: el MCP necesita las tareas en la nube, así que va después de Cuentas.
- **Decisión, orden nuevo de las fases** (sustituye el orden del 2026-12-09): **9 Tareas e inbox** (esta) · **10 Alarmas fuertes** (opción por tarea y por hábito, idea 18) · APK firmado para el segundo usuario · **11 Cuentas** (Supabase y sincronización) · **12 MCP** · después **Amigos** y **Respirar**, y el onboarding pulido.
- **Decisión, tareas** (inspiradas en *Getting Things Done*: capturar, clarificar, hacer):
  - **Una tarea no es un hábito**: se hace una vez. **No da horas, ni racha, ni % de semana, ni hitos**, y no entra en la revisión matutina: el personaje solo progresa con hábitos (sin dopamina fácil).
  - **Estados** (derivados, `taskStatus`): `INBOX` (sin fecha: capturada y sin clarificar), `SCHEDULED` (hoy o después), `OVERDUE` (fecha pasada) y `DONE`. **Nada se mueve solo**: lo que no se hizo se queda en `ATRASADAS`, sin culpa, hasta que se completa o se reprograma.
  - **Capturar**: un campo fijo arriba y Enter. En INBOX va al inbox; en PRÓXIMO, a hoy. Es la única acción principal de la pantalla.
  - **Clarificar**: tocar una tarea abre su hoja: `INBOX · HOY · MAÑANA · SÁB 12 · LUN 14 · OTRA FECHA` (un toque; los atajos nunca repiten fecha) y la hora del aviso, opcional. No se programa en el pasado; una atrasada puede cambiar de título sin fecha nueva. Hora sin fecha no vale.
  - **Hacer**: la casilla. Completar guarda el día de hoy y conserva la fecha en que tocaba. Solo se desmarca el mismo día (`canReopen`). Recompensa: vibración corta, el sonido `marca` y la línea `3 de 5 hoy.` (hechas hoy frente a hechas hoy + de hoy + atrasadas; el inbox no cuenta), que se va sola. **Con sonido** (decidido por Jesús el 2026-12-12, frente a la recomendación de Codex de reservar `marca` a los hábitos): `taskDoneSound` y `TaskDoneCue`, con las reglas de silencio de D-030, solo tras completar de verdad, nunca al desmarcar y nunca los sonidos de día.
  - **Límites**: título de 1 a 80 grafemas, una línea; 200 tareas abiertas por perfil (un tope de cordura, también para lo que cree un asistente).
  - **Avisos**: una tarea con hora avisa a su hora por el sistema de D-029 (id `task|<id>|<día>`, canal de hábitos) con `HECHO` y `+10 MIN`. Los dos botones revalidan al escribir: una tarea movida, hecha o borrada no cambia, y un segundo `HECHO` solo confirma. `+10 MIN` mueve la hora de la tarea (la hora **es** la del aviso), nunca de día ni pasadas las 23:50. Una hora ya pasada de hoy no dispara nada. Un día cerrado por revisión no avisa.
  - **Dónde se ve**: pestaña nueva **TAREAS** (`HOY · TAREAS · MES · PERSONAJE`) con `INBOX 04 · PRÓXIMO` y `HECHAS HOY`; y en **Hoy**, un bloque `TAREAS  1 DE 3` debajo de los hábitos con las atrasadas, las de hoy y las hechas hoy, y el enlace `INBOX 04 ›`. Sin tareas de hoy ni inbox, Hoy no cambia.
- **Cómo se implementa**: `Task` (`domain/model/Task.kt`), reglas puras con tests en `TaskRules.kt`, `TaskRepository` con resultados tipados (`Ok`, `Unchanged`, `Invalid`, `Locked`, `NotFound`, `NoProfile`) y `RoomTaskRepository`. **Room v10** (`MIGRATION_9_10`): tabla `tasks` con `profile_id`, `due_date`, `due_time`, `completed_on`, `completed_at`, las columnas de `SyncColumns` y tombstone, **preparada para sync**. `feature/tasks/` con su ViewModel; Hoy usa un ViewModel propio (`TodayTasksViewModel`) para no mezclar tareas con hábitos; la fila se comparte en `ui/components/TaskRow.kt`. Los avisos entran por `ReminderInput.tasks` y `RescheduleReminders`.
- **Para las Fases 11 y 12** (Codex, revisión del diseño): las operaciones del repositorio (capturar, programar, completar, borrar) serán las herramientas del MCP. El servidor será **propio y remoto** (una Edge Function de Supabase), nunca el MCP oficial de Supabase, que da acceso total a la base. El dueño de cada tarea sale de la sesión autenticada (RLS por `profiles.remote_user_id`), con lectura y escritura separadas; los títulos se tratan como texto aunque contengan órdenes; la regla de conflicto de sync es por operación (un tombstone gana) con clave idempotente; y la prueba de aceptación es que una segunda cuenta que conoce un id no pueda leer, completar ni borrar la tarea de la primera.
- **Aplazado, en el buzón**: elegir hasta 3 tareas principales del día (idea 21) y vaciar el inbox como paso de la revisión matutina (idea 22).
- **Alternativas descartadas**: que las tareas den horas (rompe «solo progreso real» y permite inflar el personaje con recados); mover solas las tareas no hechas al día siguiente (esconde lo que no se hizo); usar el MCP oficial de Supabase (herramienta de desarrollo, sin límites por usuario); un MCP local en el ordenador (no funciona desde el móvil ni para el segundo usuario).
- **Revisado por**: Jesús (aprobación en la sesión) + Claude (Fable 5.2) + Codex (`gpt-6.2-astra`, esfuerzo alto, solo lectura): diseño en `docs/audit/codex-fase9-plan-review.md`.
- **Origen**: ideas 18, 19 y 20 de `IDEAS_INBOX.md`.

### D-040 · Mes de un vistazo

- **Fecha**: 2026-12-11
- **Tipo**: Producto | Técnica
- **Estado**: Aceptada (Fase 8.3, especificación pegada en la sesión)
- **Contexto**: Mes (D-031) era una cuadrícula días × hábitos fiel al método, pero en un móvil no se entendía de un vistazo: nombres en vertical, columnas estrechas y ninguna respuesta directa a «¿cómo voy esta semana?».
- **Decisión**: Mes se reorganiza en cuatro pestañas, **SEMANA · MES · HÁBITOS · VIDA**. Sustituye la *disposición* de D-031, **no sus reglas**: celdas, % de días fijos, ventana de registro, «Prepara el mes» y el sitio único para editar hábitos siguen igual.
  - **Entrada**: abre en SEMANA; la pestaña sobrevive a recrear la pantalla (`SavedStateHandle`). Llegar desde Hoy o Ajustes para editar hábitos (`focusHabits`) abre HÁBITOS una vez.
  - **Resumen simple**: tres cifras en mono, la primera con brillo. SEMANA: `% SEMANA · HORAS · RACHA` con `ESCUDO ■/□` (□ si el escudo salvó un día de esa semana). MES: `% DÍAS FIJOS · HORAS · OBJETIVOS` (`—` sin objetivos).
  - **SEMANA**: selector `‹ SEMANA 7–13 DIC ›` entre la primera semana con la app y la actual; línea del sistema con la barra del 70 % (`[Con 1 hábito más, esta semana cuenta.]`, `[Esta semana cuenta. Vas al 80 %.]`; pasadas: `[Semana contada.]` o `[Semana no contada.]`); 7 días de calor; COMPROMISOS DE LA SEMANA (lo que falta primero; los semanales con su objetivo exigible de D-020 y `· semana parcial`); horas, sueño y lo mejor de la semana.
  - **MES**: resumen; `PREPARA ENERO ›` como antes; línea del sistema solo en el mes en curso (`monthNextStep`: lo de hoy y lo que falta para que la semana cuente, `Hoy llevas 2 de 5. Con 3 hábitos más, esta semana cuenta.`; tono neutro y comprobada con las palabras prohibidas de `ToneRules`); calendario de calor (completo en blanco con brillo, a medias relleno gris desde abajo que nunca tapa el número, vacío solo con borde y nunca una X, antes de la app rayado, futuro y neutro con el número en gris oscuro, hoy con contorno de 2 dp, punto si tiene «Lo mejor del día»); semanas S1…S5 (una semana es del mes de su lunes); horas por área con el nivel más cercano (`Profesión: faltan 3 h para NV 4 · D`); plan del mes; sueño y cumplimiento; lo mejor del mes (3 y `VER TODAS ›`); FRENTE A NOVIEMBRE solo si el mes anterior tiene datos. Los meses pasados no llevan línea del sistema y muestran la reflexión bajo el calendario.
  - **Frase de sueño** (`sleepInsight`): solo días cerrados con hábitos fijos y sueño de su noche (D→D+1, en D+1); sale con 10 noches o más, al menos 3 en cada grupo (≥ 7 h y < 7 h) y 5 puntos o más de diferencia. Es una observación, nunca un consejo.
  - **Comparación** (`monthVsPrevious`): % de días fijos del mes frente al anterior completo, y horas hasta el mismo día del mes (el anterior se corta en ese día o en su último).
  - **Hoja del día única** (sustituye a las anteriores): `JUEVES 10 · AYER`, `3 DE 5 · 2 h 55 min`, los hábitos que tocaban ese día (`habitOn`), sueño y «Lo mejor del día». Se marca hoy y ayer abierto con `checkLog`; lo demás es solo lectura; un día futuro muestra en gris lo que tocará. Al marcar sale la línea de celebración pequeña (`Tarde, pero cuenta.` si es ayer), sin sonido ni vibración, como antes en Mes.
  - **HÁBITOS**: `TARJETAS · CUADRÍCULA`, recordado en DataStore (`habitsGrid`). Tarjetas por tipo, siempre del mes en curso (son los hábitos tal como son hoy), con su número, el contador del mes (`3 de 4` o `1 de 2 · semana`), la línea `Mente · 10 min · todos los días · 30 min este mes` y una tira de 31 días; el protagonista con borde de 2 dp y `PROTAGONISTA`; arrastrar reordena dentro del grupo. La cuadrícula sigue con una leyenda numerada (números en las columnas, sin texto vertical), abre desplazada hasta hoy con la cabecera de columnas fija arriba (`stickyHeader`, que comparte el desplazamiento horizontal con el cuerpo) y ya no lleva la columna de sueño. El protagonista se marca desde la hoja del hábito (`MARCAR COMO PROTAGONISTA`): desaparecen la fila `PROTAG.` y su lista.
  - **VIDA**: sin cambios.
- **Cómo se implementa**: solo funciones puras nuevas de lectura, con tests, en `MonthSummaryRules.kt` (`dayHeat`, `monthWeeks`, `quickSummary`, `monthAreaMinutes`, `closestLevelUp`, `habitMonthCard`), `WeekOverviewRules.kt` (`weekOverview`) y `MonthInsightRules.kt` (`monthNextStep`, `sleepInsight`, `monthVsPrevious`). Ni Room ni sync ni ninguna regla existente cambian; `weeklyDone` pasa de privada a `internal` para reutilizarla. «Días fijos» cuenta hábito-días (como `% este mes`), y un día abierto sin marcar no cuenta en contra. El borde del protagonista pasa a `ui/components/LeadBorder.kt` para compartirlo entre Hoy y Mes sin que una feature importe a otra.
- **DEPURACIÓN**: «Mes lleno» revisa también los domingos y su sueño acompaña a lo cumplido, para que salgan la frase de sueño y FRENTE A NOVIEMBRE; su test lo comprueba.
- **Alternativas descartadas**: mantener la cuadrícula como vista principal (no se lee en un móvil); un consejo de sueño («duerme más») en vez de una observación (presiona); comparar las horas con el mes anterior completo (castiga los primeros días del mes).
- **Revisado por**: equipo humano (especificación de la Fase 8.3) + Claude (Opus 5.5) + Codex (`gpt-6.2-astra`, esfuerzo alto, solo lectura): 13 hallazgos, todos corregidos (`docs/audit/codex-fase8d-review.md`). Por la revisión, la línea del sistema de MES dice cuánto llevas hoy y lo que falta para que la semana cuente (sin «Vas N puntos por encima»), la de la semana nunca promete un 70 % que ya no cabe, las tarjetas muestran siempre el mes en curso y una semana pasada rotula `RACHA ACTUAL`.

### D-039 · Revisión del buzón

- **Fecha**: 2026-12-11
- **Tipo**: Producto | Técnica
- **Estado**: Aceptada (Fase 8.2, especificación pegada en la sesión; decisiones de Jesús)
- **Contexto**: el buzón (`IDEAS_INBOX.md`) acumulaba 13 ideas en PROPUESTA. Antes de la Fase 9 (Cuentas, aparcada), Jesús las revisa de una vez: cuatro entran ahora, tres esperan a Amigos y seis se conversan.
- **Decisión** (una línea por idea):
  - **4 · Cola «Próximo Mes»**: EN EVALUACIÓN. Recomendación de Claude: descartar («Prepara el mes» ya cubre lo que no cabe).
  - **6 · Rangos por área**: APROBADA. Se implementa en la Fase 8.2.
  - **7 · Ventana de estado en la pestaña Yo**: EN EVALUACIÓN. Recomendación de Claude: descartar (Personaje ya muestra las horas por área, D-033).
  - **8 · Títulos ganados por hitos reales**: APLAZADA (sigue en PROPUESTA), después de la Fase 10 (Amigos): se diseña junto con la 10 y los hitos de D-034, para no tener tres sistemas de premios.
  - **10 · Misiones ocultas**: APLAZADA (sigue en PROPUESTA), después de la Fase 10, junto con la 8.
  - **11 · Hábitos con número**: APLAZADA (sigue en PROPUESTA), después de la Fase 10: cambia horas, semana y racha; va cuando el resto esté estable.
  - **12 · Reflexión del mes**: APROBADA como paso opcional de «Prepara el mes». Se implementa en la Fase 8.2.
  - **13 · Hábito protagonista del mes**: APROBADA. Se implementa en la Fase 8.2.
  - **14 · Fondo de pantalla con la vida en semanas**: EN EVALUACIÓN. Recomendación de Claude: descartar (VIDA en Mes ya cumple esa función; un fondo fijo se vuelve invisible).
  - **15 · Calendarios de objetivos e hitos**: APROBADA como fechas marcadas en Mes > VIDA. Se implementa en la Fase 8.2.
  - **16 · Minutos reales del temporizador**: EN EVALUACIÓN. Recomendación de Claude: descartar (rompe D-015 y permite inflar horas).
  - **17 · Bloquear apps durante el enfoque**: EN EVALUACIÓN. Recomendación de Claude: descartar (Android ya trae el «Modo concentración»; los permisos son delicados en Play).
  - **18 · Alarma a pantalla completa por hábito**: EN EVALUACIÓN. Recomendación de Claude: descartar (genera presión; Android 14 limita la pantalla completa a alarmas y llamadas).
- **Reglas comunes de las cuatro aprobadas**: ninguna da horas ni toca la racha, la semana o los hitos; todo lo nuevo es local y sin sync (como `month_plans` y `future_self`). Las columnas y la tabla nuevas suben Room a la **v9** (`MIGRATION_8_9`); **la Fase 9 (Cuentas) pasará a usar Room v10**.
- **Cómo se implementan** (Fase 8.2):
  - **Rangos** (`RankRules.kt`, `areaRank`): E niveles 1 a 3, D 4 a 6 (desde 30 h), C 7 a 9 (105 h), B 10 a 13 (225 h), A 14 a 17 (455 h), S 18 en adelante (765 h) y DOMINIO desde 1.000 h, que manda sobre la letra. Personaje muestra `NV 07 · C` (se conserva el nivel con dos cifras que ya usaba) o solo `DOMINIO`. Subir de rango no es un hito ni se celebra.
  - **Reflexión del mes** (`MonthPlanRules.kt`): Foco, Energía y Avance de 1 a 10 o vacíos, en `month_plans.reflection_*` del **mes que se cierra**. Solo se ofrece al preparar el mes siguiente (del 25 a fin de mes, `reflectionMonth`): del 1 al 7 se prepara el mes en curso y, por la especificación, eso no ofrece reflexión. Es el primer paso de «Prepara el mes» (10 casillas por valor, `SIGUIENTE` y `SALTAR`); `SALTAR` conserva la guardada; desmarcarlo todo y `SIGUIENTE` la borra. Se guarda en la misma transacción que `LISTO` y entra en la comprobación de reintento (`prepVersionCheck`): un reintento con la misma reflexión ya guardada no escribe y con otra da `STALE`; el mismo `LISTO` reenviado el día 1, cuando la reflexión ya no cabe, también se reconoce como reintento (`isRetryAfterClosing`). Mes muestra `[FOCO 7 · ENERGÍA 5 · AVANCE 8]` bajo el mantra de cualquier mes con reflexión (en la práctica, el que se cierra y los pasados).
  - **Protagonista** (`LeadHabitRules.kt`): `month_plans.lead_habit_id`, sin clave foránea. `leadHabitOn(plans, habits, date)` lo resuelve por día con `isActiveOn`: archivado o fuera del mes, queda vacío esas fechas sin tocar el plan. Se elige en «Prepara el mes» (`PROTAGONISTA (opcional)`, solo entre los que siguen y existen algún día del mes, `prepLeadCandidates`; `FUERA` lo quita; si el formulario no lo toca, `LISTO` conserva el vigente, y si el formulario y Mes eligieron otros distintos, `STALE`) o en Mes durante el mes en curso (fila `PROTAG.` y lista con `NINGUNO`, `canLead`). Mes hace brillar la cabecera de su columna (borde y sombra `Glow`) el día de referencia del mes; Hoy y AYER dibujan un borde blanco de 2 dp a la izquierda de su fila, sin texto.
  - **Fechas marcadas** (`LifeMarkRules.kt`, tabla local `life_marks`): etiqueta de 1 a 30 grafemas recortada a una línea, como mucho 100 por perfil, fechas pasadas y futuras. El horizonte va del nacimiento a `lifeHorizonEnd`: nacimiento + años del horizonte, **pero nunca después del último día de la cuadrícula** (52 semanas por año se quedan cortas frente a los años de calendario, ~1,2 días por año): así toda marca tiene su semana dibujada. Borrar deja la etiqueta vacía (nunca `DELETE`, como `day_notes`). VIDA dibuja cada semana marcada como un cuadrado hueco con contorno blanco de 1 dp en el mismo `Canvas`; tocar una semana muestra sus líneas `[12/03/2027 · Cumpleaños de mamá]` y `MARCAR FECHA`; tocar una línea la edita o la borra (dos toques); el lienzo tiene la acción accesible `Elegir esta semana`, y las marcas que quedan fuera al acortar el horizonte se listan aparte para moverlas o borrarlas.
  - **DEPURACIÓN**: escenario «Rangos y marcas» (Cuerpo en DOMINIO, Mente B, Profesión C, Familia E; Leer protagonista; 3 fechas marcadas; reflexión del mes anterior), con su test en `app/src/testDebug`.
- **Alternativas descartadas**: implementar las seis «pendientes de conversar» sin hablarlas (el protocolo del buzón exige aprobación); descartarlas ya (Jesús prefiere conversarlas antes). Para el horizonte de las marcas, admitir hasta nacimiento + años exactos (habría marcas sin semana en la cuadrícula). Para el protagonista, una clave foránea a `habits` (un hábito nunca se borra, y la resolución por día ya cubre el archivo).
- **Consecuencias**: el buzón queda sin ideas en PROPUESTA salvo la 8, la 10 y la 11, que esperan a Amigos. Room pasa a la v9 (`MIGRATION_8_9` y su caso en `MigrationTest`); Hoy y Mes leen los planes del mes.
- **Revisado por**: equipo humano (Jesús) + Claude (Opus 5.5) + Codex (`gpt-6.2-astra`, esfuerzo alto): 11 hallazgos, todos corregidos (`docs/audit/codex-fase8c-review.md`).

### D-038 · Observaciones del 11 de diciembre

- **Fecha**: 2026-12-11
- **Tipo**: Técnica | Producto
- **Estado**: Aceptada (Fase 8.1, especificación pegada en la sesión; el aviso de batería lo aprueba Jesús en ella)
- **Contexto**: tras fusionar la Fase 8 (PR #10) quedaban observaciones: los tests instrumentados nunca se habían ejecutado en el móvil desde la Fase 4, enlaces de las auditorías que solo se abrían en un ordenador, un archivo por encima de 300 líneas y avisos que en el HONOR 400 llegan tarde porque la capa del fabricante cierra la app en segundo plano.
- **Decisión**:
  1. **Tests instrumentados en el dispositivo** (HONOR 400, Android 16, `connectedDebugAndroidTest` con la base de Room v8): **14 de 14 en verde a la primera, sin correcciones**. `MigrationTest` (8): la cadena continua desde la v2, cada migración de la 2 → 3 a la 7 → 8 y la apertura de una base v2 sin borrado automático. `RoomContractTest` (6): índices únicos y claves foráneas, vuelta atrás de `confirm` si falla a mitad, dos onboardings simultáneos crean un solo perfil, dos confirmaciones simultáneas dan un `Ok` y un `Rejected`, `observeHabits` sin hábitos sin programación y `latestConfirmedDate`. Se ejecutan con `-Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true`, para que Gradle no desinstale la app (y sus datos) al terminar, y con una copia de la base hecha antes. Después se borra `databases/migration-test.db*`, que deja `MigrationTest`.
  2. **Limpiezas**: los enlaces de `docs/audit/*.md` pasan de `C:/Users/LENOVO/isiteki/…:N` a rutas relativas (`../../app/…#LN`) para que se abran en GitHub; no cambia el texto ni a qué archivo apuntan (los de archivos movidos en refactors anteriores siguen apuntando a su ruta de entonces). `MorningReviewScreen.kt` (304 líneas) se parte: el editor pasa a `MorningReviewEditor.kt`. Como el aviso de batería hace crecer `AppContainer.kt` (299), sus dos vigilantes del modo activo (`startReminders`, `startMilestones`) pasan a `AppWatchers.kt`. Ningún otro archivo de `app/src/main` pasa de 300 líneas.
  3. **Aviso de batería en Ajustes > Avisos**: si `PowerManager.isIgnoringBatteryOptimizations(packageName)` es falso, la línea en mono `[Optimización de batería activa. Los avisos pueden llegar tarde.]` y el botón `AJUSTAR`, que abre `Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS` (la lista general del sistema) y, si no se puede abrir, la ficha de la app. **No** pide la exención directa (`ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, que Play restringe). Al volver a la app, Ajustes la vuelve a leer, junto con «Avisos puntuales». Nada en Hoy: ni texto ni popups.
  4. **Dónde vive la comprobación**: el contrato `BatteryOptimization` está en `domain/repository` y la implementación con `PowerManager` (`PowerBatteryOptimization`) en `data/reminders`. La especificación pedía la interfaz en `data/reminders`, pero entonces `SettingsViewModel` no podría importarla (`ArchitectureTest`: las features no importan `data`, ARCHITECTURE.md §3.1). El ViewModel se prueba con `FakeBatteryOptimization`.
- **Alternativas descartadas**: pedir la exención con el diálogo del sistema (restringido por Play y ya usado en el onboarding, ver la consecuencia); comprobar la batería solo al abrir Ajustes (no vería el cambio al volver de `AJUSTAR`); avisar en Hoy (reglas de interfaz: Hoy limpio, D-030).
- **Consecuencias**: no cambia la versión de Room ni ninguna regla de `domain/rules`. **Queda abierto**: el paso de avisos del onboarding (solo en HONOR y Huawei) sigue usando `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` y el manifiesto declara ese permiso; antes de publicar en Play habrá que decidir si se cambia por la lista general, como en Ajustes ([O-001](OBSERVACIONES.md)). El resto de observaciones de esta fase (aviso sin ver en pantalla, imports sin usar, enlaces históricos, archivos cerca de 300 líneas) quedan en `OBSERVACIONES.md`, O-002 a O-005.
- **Revisado por**: equipo humano (especificación de la Fase 8.1) + Claude (Opus 5.5) + Codex (2026-12-11, `gpt-6.2-sol`, esfuerzo medio, solo lectura: 3 hallazgos corregidos; el de `AJUSTAR`, una `SecurityException` que cerraba la app, ahora prueba la ficha de la app y avisa si no se abre ninguna pantalla; `docs/audit/codex-fase8b-review-2026-12-11.md`).

### D-037 · Modo sereno automático y ánimo bajo sostenido

- **Fecha**: 2026-12-09
- **Tipo**: Producto | Técnica
- **Estado**: Aceptada (especificación de la Fase 8; etapas 1 y 2 hechas: reglas, avisos, Hoy y Ajustes)
- **Contexto**: con el ánimo de cada mañana (D-035), la app puede bajar la presión cuando llevas días mal, sin tocar ninguna regla.
- **Decisión**:
  1. **`sereneUntil(reviews, today)`** (`MoodRules.kt`): se activa con ánimo 1 o 2 en **dos revisiones seguidas** y dura **3 días naturales** desde el día de la segunda (ese día y los dos siguientes; el cuarto ya no). «Seguidas» se cuenta entre las revisiones **con ánimo**, ordenadas por día: un día sin revisión no corta la serie, una revisión sin ánimo (anteriores a la v8) se ignora y un ánimo de 3 o más corta. El día de un ánimo es la mañana de la revisión (`moodDay` = día revisado + 1). Cada revisión baja más dentro de la serie **renueva** los 3 días desde la suya; un ánimo mejor **no acorta** el periodo ya activo.
  2. **No cambia ninguna regla**: racha, horas, semana y avisos programados siguen igual. Solo cambian los textos (columna «Sereno» de D-036) y, en la etapa 2, la etiqueta `MODO SERENO` junto a la fecha de Hoy, `▸ empieza aquí` en el pendiente más corto (`sereneStartHabit`: el que toca, no está quitado de hoy y sigue pendiente con menos minutos ese día, plan incluido; a igualdad, el primero en el orden del usuario) y `Modo sereno activo hasta el jueves` en Ajustes > Modo.
  3. **Ánimo bajo sostenido** (`isLowMoodSustained`): 10 o más revisiones con ánimo 1 o 2 cuyo día cae en los últimos 14 (hoy incluido). Hoy muestra una tarjeta en línea (no un popup) **una vez por semana** (`showsLowMoodCard`): `ENTENDIDO` añade el lunes de esa semana, con el perfil, al conjunto de semanas descartadas de los ajustes locales del modo activo (`lowMoodDismissed`) y no vuelve hasta la semana siguiente. Se guardan todas, no solo la última: un cambio de zona horaria que vuelve a una semana ya descartada no la resucita (corrección de Codex, 2026-12-09).
- **Alternativas descartadas**: cortar el modo sereno con el primer ánimo bueno (vaivenes de un día a otro); contar «seguidas» por días naturales (una mañana sin revisión borraría la señal); un popup para la tarjeta (las reglas de interfaz solo admiten popups en hitos grandes).
- **Consecuencias**: el modo sereno se recalcula siempre con las revisiones; no se guarda. **Etapa 2**: `▸ empieza aquí` va el primero de la lista HOY aunque el hábito sea semanal (sale de ESTA SEMANA mientras dure); Ajustes > Modo dice el día de la semana del último día incluido (`hasta el jueves`).
- **Revisado por**: equipo humano (especificación de la Fase 8) + Claude (Opus 5.5) + Codex (2026-12-09, `gpt-6.2-astra`, 7 hallazgos corregidos y segunda pasada con 5 correcciones más; `docs/audit/codex-fase8-review-2026-12-09.md`).

### D-036 · Tono por momento: duro, normal y sereno

- **Fecha**: 2026-12-09
- **Tipo**: Producto
- **Estado**: Aceptada (especificación de la Fase 8; etapas 1 y 2 hechas: avisos, textos y la línea tras la revisión)
- **Contexto**: el modo duro solo cambiaba el aviso de la noche. La Fase 8 da a cada momento su texto según el modo y el ánimo, sin ensuciar Hoy (D-030).
- **Decisión**:
  1. **Tres tonos** (`ToneRules.kt`, `toneFor`): **DURO** (modo duro activado), **NORMAL** y **SERENO** (D-037), que manda sobre los otros dos. El tono solo se oye en los avisos y en una línea de 3 s (`SystemNotice`) tras confirmar la revisión; **nunca en la cabecera de Hoy**.
  2. **Tabla** (especificación §5): aviso de la mañana (`morningReminderText`), aviso de la noche (`eveningReminderText`, D-029: solo si hoy no hay nada y queda un compromiso) y línea tras la revisión (`afterReviewLine` con los datos de `afterReview`). Sin fecha de nacimiento, el duro dice `Esta semana no vuelve.` y el lunes `Semana gris. Empieza otra.`
  3. **Huecos de la especificación, decididos en la etapa 1**: con **racha 0**, `Un hábito y empiezas una racha nueva.` vale para duro y normal (el sereno sigue con su texto); el sereno sin ningún pendiente dice `Si te apetece, uno pequeño basta.`; el normal sin nacimiento el lunes dice `Semana nueva. Empieza otra.`; sin récord aún (0), `Ayer no contó. Hoy, uno.`; el **lunes tras una semana gris** manda sobre la línea de ayer; «la semana no contó» es `NOT_COUNTED` o `UNLOGGED` (no `BEFORE_APP`); «ayer contó» es tener minutos registrados en el día revisado.
  4. La racha del aviso de la noche es la actual vista desde ese día (hoy sigue pendiente: la que llega hasta ayer); el número de semana es el de hoy (`lifeWeekOf`).
  5. **Test de tono** (`ToneRulesTest`): recorre todas las plantillas con valores de ejemplo, los mensajes de siempre y los títulos y detalles de la celebración grande de **cada** `MilestoneType` (comprueba que están todos), y falla si alguna contiene `eres`, `siempre fallas`, `nunca`, `vas a acabar` o compara con otra persona. `STREAK_EXPLANATION` («Tu récord no se pierde nunca.») queda fuera: explica una regla, no habla de ti.
- **Alternativas descartadas**: tono en la cabecera de Hoy (rompe D-030); el sereno como un modo que el usuario elige (lo decide el ánimo, D-037).
- **Consecuencias**: los avisos de la mañana terminan en punto (`… · 1 min.`). Desaparece `MORNING_REMINDER_TEXT`. **Etapa 2**: tras confirmar, la revisión muestra la línea 3 s y después abre el plan (si falta) o vuelve a Hoy; si la línea no se puede calcular, se sigue como antes (700 ms).
- **Revisado por**: equipo humano (especificación de la Fase 8) + Claude (Opus 5.5) + Codex (2026-12-09, `gpt-6.2-astra`, 7 hallazgos corregidos; `docs/audit/codex-fase8-review-2026-12-09.md`).

### D-035 · Ánimo obligatorio en la revisión de la mañana

- **Fecha**: 2026-12-09
- **Tipo**: Producto | Técnica
- **Estado**: Aceptada (especificación de la Fase 8; etapa 2: los 5 cuadrados sustituyen a la fila provisional)
- **Contexto**: el modo sereno (D-037) y el tono (D-036) necesitan saber cómo estás, con un solo toque y sin texto.
- **Decisión**:
  1. La revisión gana una primera pregunta, **`¿Cómo estás hoy?`**, de 1 a 5 (`fatal` / `genial`). Es **obligatoria**: sin ánimo no se confirma. Lo comprueba el dominio (`isValidMood`): `ReviewDraft.mood` se revalida en la transacción y sin ánimo válido el repositorio devuelve `ReviewResult.MissingMood` sin escribir nada; el ViewModel no activa el botón (`canConfirm`) hasta elegirlo (`setMood`).
  2. Columna `morning_reviews.mood` (INTEGER 1 a 5, nula; Room v8, `MIGRATION_7_8`): las revisiones anteriores quedan en `null`. Es **privada como el sueño**: anotado en el modelo, la sincronización (Fase 9) no la subirá nunca. El ánimo es de la mañana de la revisión, el día siguiente al revisado.
  3. El resto de la revisión no cambia y tras confirmar sigue abriendo el plan si falta (revisión → plan, D-028).
  4. **Etapa 1**: para que la revisión siga siendo confirmable, una fila **provisional** `// 00 ¿CÓMO ESTÁS HOY?` con los chips de siempre. La etapa 2 la sustituye por los 5 cuadrados de 44 dp.
- **Alternativas descartadas**: ánimo opcional (el modo sereno dejaría de ser fiable); una escala con emojis (estilo visual).
- **Consecuencias**: todas las confirmaciones (pantalla, tests e instrumentados) llevan ánimo.
- **Revisado por**: equipo humano (especificación de la Fase 8) + Claude (Opus 5.5) + Codex (2026-12-09, `gpt-6.2-astra`, 7 hallazgos corregidos; `docs/audit/codex-fase8-review-2026-12-09.md`).

### D-034 · Celebración grande e hitos, una sola vez en la vida

- **Fecha**: 2026-12-09
- **Tipo**: Producto | Técnica
- **Estado**: Aceptada (especificación de la Fase 8; etapas 1 y 2 hechas: datos, reglas, comprobación, sonido, escenario y pantalla)
- **Contexto**: subir de nivel no tenía ningún aviso. La Fase 8 añade la única celebración que bloquea la pantalla, solo para hitos reales.
- **Decisión**:
  1. **Hitos** (`MilestoneRules.kt`): subir de **nivel global**, subir de **nivel en un área**, **racha** de 7, 30, 66 y 100 días y después cada 100, y **DOMINIO** (1.000 h) en un área. `achievedMilestones` da todos los alcanzados con el **primer día** en que se alcanzó cada uno (horas acumuladas día a día con el área congelada; la racha recorriendo sus estados), solo con registros ya ganados (D-011). La racha cuenta la **mejor** alcanzada: romperla no borra el hito.
  2. **Una sola vez en la vida**: tabla **local** `milestones` (id `tipo|valor|área`, sin `|área` si no tiene; `type`, `value`, `area`, `achieved_on`, `celebrated`), sin columnas de sync (se puede recalcular). Un hito ya guardado nunca se vuelve a insertar: desmarcar y volver a marcar nunca lo repite. **Dos niveles de golpe** celebran solo el mayor, y «de golpe» significa **cruzados por una misma operación** de registro o revisión (`milestonesToStore` con `collapseLevels` suprime el menor solo entre los nuevos de la evaluación **posterior** a esa escritura, en su propia transacción, punto 4): dos registros distintos que cruzan el 2 y el 3 celebran los dos, aunque no se haya abierto la app entre medias. La reevaluación **por fecha** (al abrir la app, la evaluación previa a una escritura y registros futuros que pasan a contar, D-011) conserva **todos** los cruces (segunda pasada de Codex). Si un registro tardío (AYER) adelanta el primer cruce de un hito guardado, `achieved_on` **se adelanta** y `celebrated` se conserva; nunca se atrasa (corrección de Codex, 2026-12-09).
  3. **Primera vez**: lo ya alcanzado se guarda `celebrated = true` sin mostrarse. No se hace en la migración SQL (hacen falta las reglas): `MilestoneLedger` lo hace en la primera evaluación **para cada perfil** y anota el perfil en la tabla local `milestone_seeds` (Room v8) **en la misma transacción** que los hitos sembrados: nunca hay hitos sin marca ni marca sin hitos, y una evaluación cancelada a mitad no deja nada. Así se siembran la migración a la v8, un perfil nuevo, «Reiniciar mis datos» y cada escenario de DEPURACIÓN, y la base de prueba se siembra aparte (D-019). Un escenario se siembra **al cargarlo**, con su `data.today` y en la misma transacción que sus filas (`insertScenario`), antes de publicar la fecha simulada: ningún observador lo siembra con la fecha anterior (segunda pasada de Codex). La marca vive en Room y no en DataStore (excepción a ARCHITECTURE.md §5.2) porque tiene que ser atómica con las filas.
  4. **Cuándo se comprueba** (`data/repository/MilestoneLedger.kt`): **dentro de cada transacción de progreso**. `RoomHabitLogRepository` (Hoy, Mes, `HECHO` de un aviso o del enfoque, a tiempo o tarde) y `RoomMorningReviewRepository.confirm` evalúan **antes** de escribir (siembra y cualquier cambio ajeno, como un día nuevo con registros futuros) y **después** (lo que cruzó esa operación), las dos con **la misma fecha** con la que se valida y se escribe; la ventana de registro (`checkLog`) o la disponibilidad de la revisión se revalida con el reloj como **última operación** antes de confirmar: una medianoche a mitad lo deshace todo, hitos incluidos. La evaluación lee perfil, hábitos, registros, revisiones, hitos y marca en la misma transacción: una sola generación de datos, sin mezclar el perfil de un escenario nuevo con registros viejos. Además, el contenedor del modo activo llama a `CheckMilestones.check()` con cada emisión del progreso que puede decidir un hito (día, perfil, hábitos, registros o revisiones; editar «Lo mejor del día» no), solo como aviso: relee todo en una transacción (`MilestoneRepository.evaluate`) y no usa la emisión. La celebración siempre espera a que abras la app (corrección de Codex, 2026-12-09).
  5. **Cola** (`celebrationQueue`, `CheckMilestones.queue()`): los guardados sin celebrar que **siguen alcanzados**, del más grande al más pequeño (dominio, nivel global, racha, nivel de área; dentro de cada tipo, el mayor primero). Un hito deshecho al desmarcar antes de verlo no sale; si se vuelve a alcanzar, sale entonces. Al tocar, `markCelebrated(id)`.
  6. **Textos** (`milestoneText`, especificación §3): `NIVEL 8` / `186 horas invertidas en tu vida.`, `CUERPO · NIVEL 5` / `50 h. Te faltan 25 h para el 6.`, `7 DÍAS` / `Una semana entera. Ya no es suerte.`, `30 DÍAS`, `66 DÍAS`, `100 DÍAS` / `Tres cifras.`, `200 DÍAS` / `Sigues.`, `DOMINIO · MENTE` / `1.000 horas. Esto ya es parte de ti.`
  7. **Sonido `hito`** (1,5 s, `tools/sounds/generate_sounds.py`) con las reglas de silencio de D-030 (`milestoneSound`: ni con `Sonidos` apagado ni en silencio o vibración) y **vibración de 3 pulsos** `MILESTONE_VIBRATION_MS` (40, pausa 60, 40, pausa 60, 120 ms), que va siempre: el hito es real aunque lo cruzara un registro tardío.
  8. **Pantalla** (etapa 2): pantalla completa sobre cualquier pantalla con glitch de 400 ms, `SystemWindow` `HITO`, la silueta con brillo y `Toca para continuar`; solo se cierra con un toque. Escenario de DEPURACIÓN **«A punto de subir»** (racha 6 y Cuerpo a 10 min del nivel 2) con su test.
  9. **Etapa 2, cómo se pinta**: la celebración es una capa de la feature `milestone` (`Feature.overlay`) que la cáscara dibuja encima de la navegación, la barra inferior y la franja del modo prueba. Muestra la primera de la cola; al tocar se oculta en el acto y se marca celebrada (si la escritura falla, vuelve). Los primeros 900 ms no se cierra (el dedo que marcó el hábito no se la salta sin verla) y el botón atrás no la cierra. Sonido y vibración, una vez por hito mostrado (no al rotar). El glitch usa un azar con semilla fija por fotograma: es ruido visual, no una recompensa. `Simular hito` (DEPURACIÓN, en los dos modos) muestra un hito de ejemplo con los datos de ahora sin guardarlo.
- **Alternativas descartadas**: comprobar solo desde Hoy y Mes (se perderían el aviso, el enfoque y la revisión); sembrar en la migración SQL (duplicaría las reglas en SQL); una marca de «sembrado» única por base (un escenario cargado después mostraría todo lo que trae); la marca en DataStore (no es atómica con los hitos: Codex); solo un observador del progreso (su resultado dependía de cuándo corría: Codex); guardar la última instantánea evaluada (más estado y menos exacto que evaluar en la transacción de la operación).
- **Consecuencias**: Room v8 con `milestones` y `milestone_seeds` (la v8 no se había publicado: se corrigió `MIGRATION_7_8` en lugar de añadir una v9). Cada registro y cada revisión recalculan el progreso dos veces dentro de su transacción (aceptado para 2 usuarios, ARCHITECTURE.md §3.4). Los textos redondean hacia abajo las horas hechas (`formatHoursDone`) y hacia arriba las que faltan; Personaje usa el mismo redondeo en sus horas invertidas. **Salvedad de la v8**: una base creada por la v8 preliminar (antes de corregir `MIGRATION_7_8`) conserva el hash anterior y no migraría; esa versión no llegó a instalarse en ningún dispositivo, así que no hace falta ninguna acción.
- **Revisado por**: equipo humano (especificación de la Fase 8) + Claude (Opus 5.5) + Codex (2026-12-09, `gpt-6.2-astra`, 7 hallazgos corregidos; `docs/audit/codex-fase8-review-2026-12-09.md`).
- **Origen**: `IDEAS_INBOX.md`, idea 9 («Aviso de subida de nivel como ventana de sistema»), aprobada por Jesús al pedir la especificación (2026-12-09).

### D-033 · Personaje: tú hoy frente a tu yo futuro

- **Fecha**: 2026-12-09
- **Tipo**: Producto
- **Estado**: Aceptada (especificación de la Fase 8; etapas 1 y 2 hechas: la regla del camino y la pantalla)
- **Contexto**: Personaje mostraba horas y niveles sin rumbo. Las frases y metas del yo futuro (Fase 4, D-025) existían pero no se veían.
- **Decisión**:
  1. Personaje muestra dos siluetas: **TÚ HOY** (con partículas según el nivel global, nada aleatorio) y **TU YO FUTURO** en contorno, rellena de abajo arriba hasta el **% del camino**; después tus horas por área (desplegables con la frase, `Hacia tu yo futuro`, horas por hábito con el área congelada y `Últimos 30 días`) y récords e hitos.
  2. **% del camino** (`futureSelfProgress`, `CharacterRules.kt`): suma por área de `min(horas del área, meta del área)` entre la suma de las metas **de las áreas con frase**. Las horas de más en un área no compensan las que faltan en otra; un área sin frase no cuenta. Sin ninguna frase: `null`, y Personaje muestra `Define tu yo futuro` con `EMPEZAR` (abre esa sección de Ajustes). El % se redondea hacia abajo.
- **Alternativas descartadas**: contar todas las áreas aunque no tengan frase (el yo futuro es lo que escribiste); dejar que las horas de más compensen (premiaría un solo área).
- **Consecuencias**: el yo futuro sigue siendo privado y local (D-023). **Etapa 2**: las cuentas de la pantalla son puras (`particlesFor`, `habitMinutesInArea`, `recentAreaMinutes`, `weekRecords` en `CharacterRules.kt`): MEJOR SEMANA y SEMANAS QUE CONTARON solo miran semanas cerradas desde la del inicio (`—` sin ninguna). `EMPEZAR` baja a «Yo futuro» en Ajustes y `Sin frase · añadir ›` abre la frase de esa área. Las siluetas salen de `ui/components/Silhouette.kt` (también en la celebración grande); el relleno del yo futuro es `Glow`.
- **Revisado por**: equipo humano (especificación de la Fase 8) + Claude (Opus 5.5) + Codex (2026-12-09, `gpt-6.2-astra`, 7 hallazgos corregidos; `docs/audit/codex-fase8-review-2026-12-09.md`).

### D-032 · Enfoque: temporizador de reloj de pared que no registra solo

- **Fecha**: 2026-12-09
- **Tipo**: Producto | Técnica
- **Estado**: Aceptada (especificación de la Fase 7, etapas 1 y 2; «Prueba en el móvil» aprobada: en `main`)
- **Contexto**: la Fase 7 añade un temporizador de enfoque: se empieza un hábito y corre una cuenta atrás con sus minutos. Hay que decidir qué tiempo cuenta, dónde se guarda y qué pasa al terminar, sin tocar las horas ni la racha.
- **Decisión**:
  1. **Reglas puras** en `FocusRules.kt`: `FocusSession(habitId, date, plannedMinutes, startedAtMillis, pausedAtMillis?, pausedTotalMillis, id, revision, liveUpdateDismissed)` con `remaining(now)`, `endsAt(now)` (las pausas lo retrasan), `isFinished(now)` (exacto en `endsAt`), `pause`, `resume`, `extend` (`+5 MIN` cuenta desde ahora si ya se cumplió) y `elapsedMinutes` (para `Llevas 18 min.`).
  2. **Reloj de pared real** (epoch ms de `DateProvider.realNowMillis`, sin fecha simulada; Codex 4), no tiempo de proceso: si Android cierra la app, al volver la sesión sigue donde debe. La fecha simulada (D-019) solo decide `date`, el día del registro. La pantalla repinta cada segundo, pero el valor sale siempre de `remaining(now)`, que sale del mismo plazo que `endsAt`, la notificación y la alarma (si el reloj retrocede, quedan más minutos en los tres).
  3. **Una sola sesión a la vez** (`checkFocusStart`): solo hoy, si el hábito toca hoy y no está registrado. Con otra sesión en curso, «Solo hoy» muestra `TERMINA ANTES EL ENFOQUE DE ENTRENAR`, que abre la que corre (sin cadenas de popups).
  4. **`plannedMinutes` = minutos efectivos del día** (`effectiveMinutes` sobre `habitOn`, D-028 y D-031). DEPURACIÓN tiene `Enfoque de 1 minuto` (solo debug) para probar el final.
  5. **El temporizador nunca registra solo**. `HECHO` usa la ruta de siempre (`markDone`: `checkLog` y minutos efectivos congelados, D-015): las horas son los minutos del hábito, no los reales del temporizador. Desde la app, vuelve a Hoy, que celebra como un toque en la fila (D-030). `NO` cierra sin registrar.
  6. **Medianoche**: la sesión se registra en su `date` mientras la ventana de ese día siga abierta (D-016); si no, `Ese día ya está cerrado.` y la sesión se cierra.
  7. **Guardado en DataStore** (estado local, no historia), en el archivo de ajustes del modo activo (D-019): sin tabla nueva ni sync.
  8. **Coordinador único** `FocusSync` (`domain/usecase`; Codex 1, 2 y 3): la pantalla de enfoque, Hoy (con `StartFocus`), el receptor de la notificación y la alarma, y la app al abrirse cambian la sesión solo a través de él. Un `Mutex` ordena cada transición: primero la escritura en DataStore y luego la alarma y la notificación de esa misma versión; `republish()` al abrir la app nunca limpia una sesión que se está empezando. Cada sesión tiene un **id** (UUID al empezar) y una **revisión** que sube en cada pausa, reanudación o `+5 MIN` (`FocusTransitions.kt`); los botones de la notificación llevan modo, id y revisión en la identidad y los extras de su `PendingIntent` (la alarma, una por modo, los lleva en los extras), y lo que llega caducado se descarta sin efectos. `PAUSE`, `RESUME` y `EXTEND` son comandos explícitos que solo se aplican si la versión y el estado coinciden: dos toques de `PAUSAR` no deshacen la pausa y dos de `+5 MIN` sobre el mismo fin suman 5. `StartFocus` lee juntos el día y el inicio y los revalida dentro de la escritura final (el día no cambió y el hábito sigue sin registrar en el repositorio; Codex 5). Android solo pinta (`SystemFocusPoster`) y programa la alarma (`AlarmFocusEndAlarm`), en `data/focus/`.
  9. Pantalla `feature/focus/` (ruta `focus`), con la pantalla encendida solo ahí; Hoy muestra arriba la franja `▶ ENTRENAR   24:13` (borde `Glow`) mientras haya una sesión. No se añaden botones a las filas de Hoy.
  10. **Notificación fijada** (etapa 2, `FocusNotificationRules.kt`): canal `enfoque` (importancia baja), fija, `CATEGORY_STOPWATCH`, **sin servicio en primer plano**: la cuenta atrás es el cronómetro del sistema (`setUsesChronometer`, `setChronometerCountDown`, `setWhen(fin)`). `Entrenar` / `Enfoque · termina a las 07:45` con `PAUSAR`/`SEGUIR` y `TERMINAR` (abre la pantalla con la hoja `Llevas N min.`); en pausa, `En pausa · quedan 24 min` (minutos que faltan hacia arriba). Tocarla abre la pantalla de enfoque, también con la app cerrada (si Hoy no está en la pila, se abre como única pantalla al volver). Si se quita deslizándola, la sesión sigue y vuelve al abrir la app o al reiniciar el móvil.
  11. **Actualización en vivo** (Android 16+, compileSdk 37 y `androidx.core` 1.19): `setRequestPromotedOngoing`, `ProgressStyle` con lo ya corrido y permiso `POST_PROMOTED_NOTIFICATIONS`, solo si `canPostPromotedNotifications()`; si no, notificación fija normal. **`setShortCriticalText` solo en pausa** (`24 min`): corriendo, el chip muestra el cronómetro del sistema, porque un texto fijo se quedaría viejo sin servicio. La barra de progreso se actualiza al publicar (empezar, pausar, seguir, `+5 MIN`, abrir la app), no cada minuto. Si el usuario quita la actualización en vivo, su `deleteIntent` lo anota en la sesión (Codex 7) y el resto de la sesión se publica como notificación fija normal, sin pedir otra vez la promoción.
  12. **Fin**: alarma exacta (infraestructura de D-029; sin «Avisos puntuales», inexacta con `setAndAllowWhileIdle`, que Android puede diferir pero también suena en Doze; Codex 6) en el fin, cancelada al pausar y reprogramada al seguir o con `+5 MIN`; lleva la versión de la sesión y el modo de datos (D-019) y se descarta si la sesión cambió. Al sonar sustituye la fijada por `Tiempo cumplido. ¿Lo marcas?` con `HECHO` (registra por la ruta de siempre en el día de la sesión, pasa a `Hecho. +45 min` y se cierra a los 4 s) y `+5 MIN`. El sonido `fin_enfoque` va en un **canal propio `enfoque_fin`** (importancia alta), no en `habitos`: el sonido de un canal no cambia después de crearlo. Reabrir la app con el tiempo ya cumplido muestra el aviso en silencio.
  13. **`EMPEZAR`** en el aviso de hábito (`EMPEZAR`, `HECHO`, `+10 MIN`): abre la app, que empieza el enfoque con las mismas comprobaciones que «Solo hoy» (`StartFocus`) y abre la pantalla; si ya hay otra sesión, abre esa. Es una actividad y no un receptor (Android no deja abrir pantallas desde el receptor de un botón).
- **Alternativas descartadas**: sumar los minutos reales del temporizador (rompe D-015 y premiaría alargar); registrar solo al acabar (el usuario confirma); tabla en Room (es estado efímero de un dispositivo); servicio en primer plano (la cuenta atrás la llevará el sistema en la notificación).
- **Consecuencias**: `Llevas N min.` redondea hacia abajo. Cumplido el tiempo, la pantalla ofrece `HECHO` y `+5 MIN`; `TERMINAR` sigue preguntando. Un registro hecho tras la medianoche celebra como tardío (`Tarde, pero cuenta.`).
- **Revisado por**: equipo humano (especificación de la Fase 7) + Claude (Opus 5.5) + Codex (2026-12-09, `gpt-6.2-sol`, nivel por defecto: `FocusRules` no toca horas ni racha; 7 hallazgos, todos corregidos: `docs/audit/codex-fase7-review-2026-12-09.md`, «Correcciones»).

### D-031 · Mes al estilo del método, «Prepara el mes» y cambios preparados resueltos por fecha

- **Fecha**: 2026-12-09
- **Tipo**: Producto | Técnica
- **Estado**: Aceptada (especificación de la Fase 6; «Prueba en el móvil» aprobada: en `main`). Sustituye a D-008.
- **Contexto**: la especificación de la Fase 6 convierte Mes en el sitio donde se definen los hábitos mes a mes y se ve el mes como en el cuaderno del método. La revisión de Codex de la etapa 1 encontró que aplicar los cambios preparados reescribiendo la fila al arrancar daba minutos distintos según el orden de las escrituras y generaba una segunda edición lógica (D-001).
- **Decisión**:
  1. **Mes sustituye a D-008** (especificación §5): **filas = días** del 1 al 31 y **columnas = hábitos** con el nombre en vertical, **agrupadas por tipo** (`CUMPLIR SIEMPRE`, `ME GUSTARÍA`, `EVITAR`, `MonthGridRules.kt`); **celda fallada en blanco** (sin X: el hueco honesto del método); **sueño en vertical** a la derecha, alineado fila a fila (sigue valiendo que la noche de D a D+1 se dibuja en D+1). Pestañas **HOY · MES · PERSONAJE**: se descarta la pestaña Tiempo de la especificación antigua; la vida en semanas vive en Mes > VIDA. Mes es el **único sitio** para crear, editar, archivar y reordenar hábitos; Ajustes solo enlaza.
  2. **Estados de celda** (`monthCell`): `DONE`, `NOT_DUE` (rayado), `SKIPPED` (`—`), `MISSED` (vacío), `PENDING`, `FUTURE` y **`AVAILABLE`**: un semanal en un día cerrado sin marca, vacío pero **nunca fallado** (vale cualquier día disponible de su semana). Un registro real manda sobre todo lo demás.
  3. **Una columna sale en el mes** si el hábito estuvo activo algún día del mes **o** tiene un registro visible en él (Codex 3): crear, cumplir y archivar el mismo día no esconde el progreso real.
  4. **«% de los días fijos»** (decisión del equipo, Jesús, 2026-12-09; Codex 8): `% este mes` cuenta solo los días en que el hábito tuvo una versión de días fijos: cumplidos / (cumplidos + días cerrados que tocaban), con los quitados cerrados en el denominador (D-028). Un hábito semanal todo el mes muestra las veces (`6 veces este mes`) en lugar del %; uno mixto, el % sobre sus días fijos.
  5. **Tablas locales** `month_plans` (mantra ≤ 40 y hasta 3 objetivos ≤ 60, solo texto: no dan horas ni tocan racha ni semana) y `day_notes` («Lo mejor del día» ≤ 80), sin columnas de sync (privadas, D-023). La migración 6 → 7 copia cada momento memorable a `day_notes` normalizado como lo escribe la app (Codex 12).
  6. **«Prepara el mes»** (`MonthPlanRules.kt`, `MonthPrepRules.kt`): se ofrece del día 25 al 7 si el mes objetivo no está preparado, nunca es obligatorio. Los cambios valen desde `from` (`monthPlanStart`: el día 1 del mes siguiente o el primer día editable del mes en curso). Si `from` es hoy, todo vale ya, como la hoja normal; si es posterior (también al preparar el mes en curso con hoy ya cerrado, Codex 10): altas con `createdOn = from`, `FUERA` = archivo en `from`, días = versión nueva desde `from` (D-002) y el resto como **cambio pendiente**.
  7. **Cambios preparados resueltos por fecha** (decisión técnica, Codex 1, 2, 4 y 9): el pendiente vive en columnas `pending_*` de `habits` (viaja con el hábito) y **nunca se aplica reescribiendo la fila al arrancar**. `habitOn(habit, date)` (`PendingRules.kt`) devuelve nombre, área, tipo, minutos y hora vigentes en esa fecha, y se usa en todo lo que depende de un día: el registro (dentro de su transacción, con el plan del día encima), avisos, límites del plan, Hoy, revisión, Mes y la línea de evidencia. Así el resultado no depende del orden de las escrituras y la única edición lógica es la del usuario al preparar.
  8. **«Solo cambia lo preparado»** (decisión del equipo, Codex 5): el pendiente guarda **solo los campos cambiados** (`null` = sin cambio) y un `pending_clear_time` explícito para «quitar la hora». Si después se edita el mismo campo con la hoja normal, gana la edición más reciente (ese campo sale del pendiente); los demás campos preparados siguen.
  9. **El nombre también espera al día 1** (decisión del equipo, Codex 11): un renombrado preparado para el mes siguiente es un campo pendiente más.
  10. **Hoja normal con fechas futuras** (Codex 6): un archivo futuro aún no vale (se puede editar y adelantar) y una cadencia nueva se guarda desde `maxOf(primer día editable, alta)`.
  11. **`LISTO` robusto** (Codex 7): se revalida el mes con el hoy de ese momento (`MONTH_NOT_PREPARABLE`); un reintento del mismo formulario es idempotente (altas con id UUIDv5 del formulario, `prepHabitId`, que no choca consigo mismo); un formulario abierto antes de otra preparación se rechaza (`STALE`, comparando `prepared_at` al abrir); re-preparar abre el borrador con lo ya preparado para el mes (`monthPrepDraft`: altas, bajas, cadencias y pendientes).
  12. **Pantalla «Prepara el mes»** (especificación §3 y §4, etapa 3): ruta `prepare/{YYYY-MM}` (`feature/prepare/`), una sola pantalla con scroll dentro de `SystemWindow` (`ENERO 2027`): mantra (con el del mes en curso en gris como sugerencia), tres objetivos opcionales y «Tus hábitos» (`SIGUE`/`FUERA`, tocar abre `HabitEditorSheet` sin `ARCHIVAR`, `+ AÑADIR`, contador del onboarding `5 hábitos · 2 h 40 min de media al día`, aviso gris con más de 6 y `LISTO` bloqueado con menos de 1). Nada se escribe hasta `LISTO`; atrás no guarda. `LISTO` vuelve a Mes con `[ SISTEMA ] Enero preparado.`; un `STALE` cambia el botón a `VOLVER A ABRIR`. **Ajustes > Hábitos** pasa a una sola fila `Hábitos · Se gestionan en Mes ›` que abre la pestaña Mes (`month?focus=habits`) y baja a «Hábitos del mes»; **Hoy** pierde `+ AÑADIR` y su estado vacío dice `Hoy no tienes hábitos.` con `IR A MES`. `Editar hábito ›` de «Solo hoy» sigue editando en Hoy. El onboarding no cambia.
  13. **Contador honesto de carga** (decisión del equipo, Codex segunda pasada 3, 2026-12-09): el contador de «Prepara el mes» y el del onboarding (paso 3 y resumen) usan una sola función, `habitLoadText` (`OnboardingRules.kt`): la carga semanal de cada hábito según su cadencia (`weeklyMinutes`: días fijos × minutos, o veces por semana × minutos) entre 7, redondeada al minuto, con la etiqueta `N hábitos · X de media al día`. Antes sumaba los minutos de cada hábito como si fuera diario (corrige el contador de D-025: las 4 plantillas por defecto pasan de `2 h 25 min al día` a `1 h 34 min de media al día`).
- **Alternativas descartadas**: aplicar el pendiente al arrancar y en cada cambio de día (orden de escrituras, avisos perdidos con la app cerrada y una segunda edición que ganaría en last-write-wins, Codex 1, 2, 4 y 9); guardar los valores completos en el pendiente (deshacía ediciones posteriores de otros campos, Codex 5); una tabla aparte de cambios programados (más complejo que unas columnas); renombrar al momento (la especificación dice que todo empieza el día 1).
- **Consecuencias**: Room v7 (`MIGRATION_6_7` con `pending_title` y `pending_clear_time`, y caso en `MigrationTest`; la rama no estaba fusionada). Un pendiente ya vigente queda en la fila hasta la siguiente edición del usuario, que lo consolida; resolverlo cuesta un `copy` por hábito y fecha. Las altas de «Prepara el mes» usan UUIDv5 en lugar de v4. Caso límite aceptado: re-preparar el mismo día en que empieza un cambio anterior, con hoy ya cerrado, consolida ese cambio también para ayer.
- **Revisado por**: equipo humano (especificación de la Fase 6; decisiones de los puntos 4, 8 y 9 y del diseño por fecha, Jesús, 2026-12-09) + Claude (Opus 5.5) + Codex (2026-12-09, docs/audit/codex-fase6-review-2026-12-09.md).
- **Origen**: `IDEAS_INBOX.md`, ideas 1 («Mantra») y 3 («Tres objetivos del mes»), aprobadas por Jesús el 2026-12-09.

### D-030 · Hoy limpio y tres tamaños de celebración con sonido

- **Fecha**: 2026-12-09
- **Tipo**: Producto | Técnica
- **Estado**: Aceptada (especificación de la Fase 5; «Prueba en el móvil» aprobada: en `main`)
- **Contexto**: Hoy tenía demasiado texto y marcar un hábito solo vibraba. La especificación de la Fase 5 pide que Hoy se entienda en 3 segundos y que marcar «suene y se sienta», sin popups y sin premios al azar.
- **Decisión**:
  1. **Hoy limpio**: cabecera con la fecha (`MIÉ 09 DIC`) y el engranaje; fuera la semana de vida (pasa a Personaje bajo el nombre y, en la Fase 6, a Mes > VIDA), `Esta semana no vuelve.`, el nivel del pie y la pista de la pulsación larga. El cuadrado marca y el nombre abre «Solo hoy» (D-028). Los quitados van al final en `Quitados de hoy (N) ›`.
  2. **Pequeña** (cada hábito a tiempo): sonido `marca`, vibración corta, la fila de siempre y un `SystemNotice` de 2 s con una línea de evidencia real (`evidenceLine`, `ToneRules.kt`): `Entrenar · 9 de 11 este mes.` (días fijos: registros / días programados del mes hasta hoy, con alta, archivo y versiones), `Llamar a mamá · 2 de 2 esta semana.` (semanal: objetivo exigible de D-020, sin pasar del objetivo, como en Hoy) o `Entrenar · primera vez.`
  3. **Mediana**: el primer hábito del día suena `dia_cuenta` con el «DÍA QUE CUENTA» de siempre. Completar todos los hábitos de días fijos de hoy suena `dia_completo`, pasa una franja de brillo (`GlowBand`) por el número de la racha y baja `[ SISTEMA ] Día completo. +3 h 45 min.`, una vez por día (`markFullDayCelebrated`). Si las dos coinciden (un solo hábito hoy), suena solo `dia_completo` y se ven las dos.
  4. **«Todos los de hoy»** incluye los quitados de hoy: siguen exigidos (D-028), así que el día solo se completa si también están hechos. Los semanales no cuentan para «completo» (no tocan un día concreto), como el «HOY n/m».
  5. **Reglas**: sin sonido si el móvil está en silencio o vibración (`AudioManager.ringerMode`), si `Sonidos` está apagado (Ajustes > Modo, SÍ por defecto) o si la marca es tardía (pestaña AYER, D-022: sin vibración, sin sonido, sin línea de evidencia, `Tarde, pero cuenta.`). Desmarcar nunca suena. `SoundPool` con `USAGE_ASSISTANCE_SONIFICATION`.
  6. **Dónde vive**: el tamaño lo decide `celebrationFor` (`domain/rules/CelebrationRules.kt`, puro y con tests), que sustituye a la decisión que había en `TodayViewModel.celebrate`. El sonido va detrás de la interfaz `SoundPlayer` (`domain/repository`), con `SoundPoolPlayer` en `data/sound` y un doble en los tests.
  7. **Sonidos propios** generados con `tools/sounds/generate_sounds.py` (tonos puros con envolvente suave, nada descargado): `marca` 120 ms, `dia_cuenta` 400 ms, `dia_completo` 800 ms y `aviso_habito` 1,2 s. Van en **WAV** y no en OGG como pedía la especificación: no hay codificador OGG disponible en el equipo, y `SoundPool` y los canales de notificación reproducen los dos.
  8. La celebración grande (hitos, subir de nivel) no cambia: llega en la Fase 8.
- **Alternativas descartadas**: frases de ánimo al azar (dopamina fácil); un popup al completar el día (las reglas de interfaz solo lo admiten en hitos grandes).
- **Consecuencias**: los WAV pesan algo más que un OGG (pocos KB). El «DÍA QUE CUENTA» pasa a ser el del primer hábito del día; el del día completo es la franja de brillo con su línea.
- **Revisado por**: equipo humano (especificación de la Fase 5) + Claude (Opus 5.5). Codex: pendiente.

### D-029 · Avisos con AlarmManager y avisos puntuales

- **Fecha**: 2026-12-09
- **Tipo**: Técnica | Producto
- **Estado**: Aceptada (especificación de la Fase 5; «Prueba en el móvil» aprobada: en `main`)
- **Contexto**: los interruptores de avisos de Ajustes se guardaban pero no avisaban. La Fase 5 añade la hora de cada hábito y pide un aviso a esa hora, más los de la mañana y la noche.
- **Decisión**:
  1. **Reglas puras** en `ReminderRules.kt`: `upcomingReminders` calcula los avisos de las **próximas 36 h** a partir del ahora, la zona y los datos. Cada aviso tiene un id estable (`habit|<id>|<día>`, `morning|<día>`, `evening|<día>`). La hora es local: un cambio de zona mueve el instante, no la hora que ves.
  2. **Aviso de hábito** (canal `habitos`, importancia alta, sonido `aviso_habito`): a la hora efectiva de cada hábito que toca, no está quitado ni registrado. `Entrenar · 07:00` / `45 min. Empieza ahora.`, con `HECHO` (registra por la misma ruta del dominio que Hoy: `checkLog` y minutos del día; pasa a `Hecho. +45 min` y se cierra a los 4 s) y `+10 MIN` (guarda la hora + 10 en el plan de hoy, como mucho hasta las 23:50). Interruptor `Avisos de hábitos` (SÍ por defecto).
  3. **Mañana y noche** (canal `rutina`): la mañana, a la hora de revisión, solo si falta la revisión de ayer o el plan de hoy; la noche, solo si hoy no hay nada cumplido **y queda un compromiso pendiente** (decisión de Jesús del 2026-12-09, tras la revisión de Codex): un hábito de días fijos de hoy sin marcar (quitado de hoy incluido: sigue exigido) o un semanal cuyo objetivo exigible de la semana (`weeklyTarget`, D-020) aún no está cumplido (`hasPendingCommitment`). Si no, calla: el aviso de la noche recuerda compromisos, no invita a extras. Textos: `Hoy aún no cuenta.` en modo duro, `Un hábito basta para que hoy cuente.` si no. Como mucho 2 al día además de los de hábito.
  4. **AlarmManager**, no WorkManager (que se quita del proyecto): interfaz `ReminderScheduler` en `domain/repository`, implementación en `data/reminders/`, un `BroadcastReceiver` muestra el aviso y reprograma. Se reprograma todo al arrancar, al cambiar hábitos, planes, registros, revisiones o ajustes, al sonar cada aviso, con `BOOT_COMPLETED`, `TIME_SET`, `TIMEZONE_CHANGED`, `MY_PACKAGE_REPLACED` y al cambiar el permiso de alarmas puntuales, y como mínimo cada **12 h** con un despertador propio, para que la ventana de 36 h avance aunque no suene nada.
  5. **Avisos puntuales**: permiso `SCHEDULE_EXACT_ALARM` (no `USE_EXACT_ALARM`, que es para apps de reloj o calendario) y `RECEIVE_BOOT_COMPLETED`. Con el permiso, `setExactAndAllowWhileIdle`; sin él, `setWindow` de 10 min y en Ajustes > Avisos la fila `Avisos puntuales · NO ›`, que abre `ACTION_REQUEST_SCHEDULE_EXACT_ALARM`. Un aviso de los últimos 10 min que sigue vigente no se cancela (una alarma en ventana puede llegar tarde).
  6. **Modo prueba** (D-019): los avisos usan los datos y la fecha simulada del modo activo, y la alarma se programa en el reloj real a la misma hora local. Las alarmas son comunes a los dos modos: al cambiar de modo se deja de vigilar el otro contenedor y la reprogramación cancela lo que ya no toca. DEPURACIÓN tiene `Disparar el siguiente aviso ahora` y `Ver avisos programados`.
- **Alternativas descartadas**: WorkManager (no garantiza la hora); `USE_EXACT_ALARM` (Google Play lo reserva a relojes y calendarios); alarma a pantalla completa (demasiado agresiva para 5 hábitos al día: queda en el buzón).
- **Consecuencias**: sin «Avisos puntuales» un aviso puede llegar hasta 10 min tarde. Algunos fabricantes (HONOR, Huawei) pueden retrasar alarmas con el ahorro de batería: el onboarding ya avisa.
- **Revisado por**: equipo humano (especificación de la Fase 5; punto 3, aviso de la noche, Jesús) + Claude (Opus 5.5) + Codex (`gpt-6.2-astra`, esfuerzo alto, 2026-12-09, `docs/audit/codex-fase5-review-2026-12-09.md`). Corregido tras la revisión: alarmas antiguas o de otro modo descartadas al sonar (instante y modo en la alarma, 15 min de tolerancia), instante real de la alarma con fecha simulada y hora repetida (`realAlarmInstant`), `+10 MIN` transaccional y nunca hacia atrás (`Ya no se puede aplazar hoy.`), noche solo con un compromiso pendiente, `HECHO` con los minutos congelados (`Hecho. +45 min` / `Ya registrado.`), ningún aviso para un día cerrado por una revisión y el contador de `LISTO` con el criterio del programador. Las reglas de tiempo pasan a `ReminderTimingRules.kt`.

### D-028 · Hora por hábito y plan de un día

- **Fecha**: 2026-12-09
- **Tipo**: Producto | Técnica
- **Estado**: Aceptada (especificación de la Fase 5; «Prueba en el móvil» aprobada: en `main`)
- **Contexto**: la prioridad del equipo es definir y programar los hábitos: cada hábito necesita una hora opcional y el día tiene que poder planificarse en 30 s y cambiarse «solo para hoy».
- **Decisión**:
  1. **Hora por defecto** opcional en el hábito (`habits.start_time`, `HH:mm`, nullable; `Habit.startTime`). No es historia (no cambia horas ni semana): **no** va versionada y vale desde ya.
  2. **Plan de un día**: tabla `habit_day_plans` (Room v6, `MIGRATION_5_6` con caso en `MigrationTest`) con columnas de sync, como mucho una por hábito y día (índice único `(habit_id, local_date)`) e **id determinista** (UUID v5 de `plan|<hábito>|<día>`, `dayPlanId`): dos dispositivos que planifican lo mismo producen la misma fila (D-001). Modelo `DayPlan`: hora del día, `clear_time` (sin hora ese día), minutos del día y `skipped`.
  3. **Reglas puras** en `PlanRules.kt`: hora efectiva (`clearTime` → sin hora; si no, la del día o la del hábito), minutos efectivos, orden de agenda (primero con hora, por hora; empate y sin hora por `sortOrder`; los cumplidos no se mueven) y `needsPlan`.
  4. **Minutos de un día**: de 5 a `min(240, minutos del hábito × 2)`, en pasos de 5. «Hoy entreno 90 en vez de 45» vale; un hábito de 10 min no se convierte en 4 h.
  5. **Qué se planifica**: hoy y mañana, nunca el pasado (tampoco ayer), y solo hábitos que tocan ese día o semanales activos esa semana (`checkPlan`).
  6. **Quitar de hoy** (decidido por Jesús el 2026-12-09): el hábito sale de la lista de Hoy y no suena, **pero sigue exigido**: `WeekRules` y `StreakRules` no cambian. Quitar no es cumplir ni librar. Registrarlo después (desde Mes o desde «Quitados de hoy») devuelve el plan a `skipped = false` en la misma transacción.
  7. **El registro congela los minutos del plan del día** (`effectiveMinutes`), no los del hábito. El resto de `checkLog` no cambia.
  8. **Plan del día** (`feature/plan/`): `PLANIFICA HOY · 30 s ›` en Hoy, `Planifica mañana ›` desde la hora de la noche y paso directo desde la revisión de la mañana. `LISTO` guarda todo en una transacción y marca el día como planificado (`planned_dates` en DataStore, como mucho 2 fechas); atrás sin `LISTO` no guarda nada. «Solo hoy» en Hoy guarda cada cambio al momento.
- **Alternativas descartadas**: que quitar de hoy librara el hábito (abriría una puerta fácil a no cumplir); versionar la hora (no es historia); mover hábitos a otro día (complica la semana sin aportar mucho).
- **Consecuencias**: cambia `domain/rules` (minutos congelados al registrar): va a la revisión de Codex (nivel más capaz) junto con `PlanRules` y `ReminderRules`.
- **Revisado por**: equipo humano (especificación de la Fase 5; punto 6, Jesús) + Claude (Opus 5.5) + Codex (`gpt-6.2-astra`, esfuerzo alto, 2026-12-09, `docs/audit/codex-fase5-review-2026-12-09.md`). Corregido tras la revisión: los minutos del plan se ajustan al máximo vigente del hábito al resolverse (`effectiveMinutes`, `clampDayMinutes`; lo ya registrado no cambia), no se puede quitar un hábito ya registrado (`PlanCheck.LOGGED`), el plan respeta el cierre de una revisión confirmada (`PlanCheck.CLOSED`) y se revalida con el reloj antes de confirmar el lote, y `planned_dates` solo guarda hoy y mañana.

### D-027 · Cierre de la Fase 4 tras la revisión de Codex

- **Fecha**: 2026-12-09
- **Tipo**: Producto | Técnica
- **Estado**: Aceptada («Prueba en el móvil» de la Fase 4 aprobada: en `main`)
- **Contexto**: revisión de Codex de la Fase 4 (`docs/audit/codex-fase4-review-2026-12-09.md`), 11 hallazgos. El 4 cambiaba una regla de producto y lo decidió el equipo humano.
- **Decisión**:
  1. **Sin títulos repetidos** (aprobado por el equipo humano el 2026-12-09): dos hábitos no pueden llamarse igual sin contar mayúsculas, espacios ni la forma Unicode del acento (`titleKey`). La hoja muestra `[Ya tienes un hábito con ese nombre.]` y no deja GUARDAR; EMPEZAR lo revalida (`DUPLICATE_TITLE`). Recupera la regla que tenía D-006 y que D-025 no recogía. Por ahora solo en el onboarding; Hoy y Ajustes la reciben cuando se toquen sus hojas.
  2. **Una sola regla para terminar** (`finishOnboardingErrors`): nombre, fecha de nacimiento válida y al menos 3 hábitos. Habilita EMPEZAR y se aplica otra vez justo antes de guardar, se llegue como se llegue al resumen (Atrás desde «editar», borrador restaurado). Precisa D-025, punto 5: la base sigue admitiendo perfiles sin fecha y con 1 hábito (perfiles anteriores, tests).
  3. **EMPEZAR en dos escrituras recuperables**: primero Room (perfil, hábitos, programación, yo futuro) en una transacción; después, en una sola escritura de DataStore, modo duro, hora de la noche y borrado del borrador. Si Room falla no se escribe nada. Si la app muere entre las dos, el arranque (`finishPendingOnboarding`) ve perfil y borrador a la vez y termina la segunda.
  4. **Fecha de nacimiento**: el límite es exactamente 120 años antes de hoy (`minBirthDate`), también en el selector.
  5. **El ejemplo del modo duro** cuenta los hábitos que tocan hoy (`habitsDueOn`), no los elegidos.
- **Alternativas descartadas**: permitir títulos repetidos (dos «Entrenar» dan el doble de minutos por la misma actividad); exigir el mínimo de 3 en la base (rompe perfiles y tests anteriores sin aportar nada al flujo).
- **Consecuencias**: el borrador guarda también la hoja de hábito abierta; un borrador con valores imposibles empieza de cero. Ajustes usa la misma regla de archivo que Mes (`isArchivedBy`).
- **Revisado por**: equipo humano (punto 1) + Codex (`gpt-6.2-astra`, esfuerzo alto) + Claude (Opus 5.5).

### D-026 · Lenguaje visual SISTEMA

- **Fecha**: 2026-12-08
- **Tipo**: Producto
- **Estado**: Aceptada (especificación de la Fase 4; «Prueba en el móvil» aprobada: en `main`)
- **Contexto**: la app debe hablar como un sistema que te ha elegido para mejorar. Es una inspiración de género, no una copia: nada de azul, ni nombres, frases, logotipos o tipografías de ninguna obra concreta.
- **Decisión**:
  1. `SystemWindow` (`ui/components/SystemWindow.kt`): fondo `Surface`, borde de 1 dp en `Glow`, esquinas rectas, corchetes de esquina blancos (10 × 2 dp) por fuera del borde y cabecera `[ SISTEMA ]` en mono 11 sp `Secondary` con una etiqueta opcional a la derecha. Aparece una sola vez: se abre desde una línea en su centro (180 ms) y la recorre una franja de brillo blanco al 20 % (250 ms). Sin animación con «Quitar animaciones» de Android.
  2. `SystemNotice`: ventana de una línea que baja desde arriba, se queda 2 s y se va sola, sin bloquear ni botón de cerrar (`[ SISTEMA ] Ajuste guardado.`).
  3. Arranque del onboarding (unos 2 s, un toque lo salta): `Usuario nuevo detectado.` / `Iniciando configuración.` a 25 ms por carácter.
  4. Los mensajes del sistema van entre corchetes y en mono. Sin sombras, degradados de color ni esquinas redondeadas. La franja de brillo es `IsitekiColors.GlowBand`.
  5. En la Fase 4 se usa en el onboarding (el bloque principal de cada paso) y en los avisos de Ajustes; Ajustes sigue siendo una lista sin ventanas. Hoy, Mes y Personaje lo reciben en sus fases (Hoy y celebraciones en la 7, Tiempo en la 6).
- **Alternativas descartadas**: copiar el aspecto de una obra concreta (no es nuestro y rompe el blanco y negro).
- **Consecuencias**: ideas relacionadas en `IDEAS_INBOX.md` (6 a 10) como PROPUESTA.
- **Revisado por**: equipo humano (especificación de la Fase 4) + Claude (Opus 5.5) + Codex (`gpt-6.2-astra`, revisión de la Fase 4, ver D-027).

### D-025 · Onboarding de 7 pasos y Ajustes completos

- **Fecha**: 2026-12-08
- **Tipo**: Producto
- **Estado**: Aceptada (especificación de la Fase 4; **sustituye a D-006**; «Prueba en el móvil» aprobada: en `main`)
- **Contexto**: el onboarding de 1 pantalla (D-006) no recogía la fecha de nacimiento, el yo futuro, los horarios ni el modo duro. La especificación de la Fase 4 pide configurarlo todo en menos de 3 minutos, con un valor por defecto en cada paso.
- **Decisión**:
  1. 7 pasos, solo la primera vez: ¿Quién eres? (nombre ≤ 20 y fecha obligatorios; semana de vida y cuadrícula), Tu yo futuro (4 frases ≤ 80 y meta de 100 a 2.000 h, 500 por defecto; se puede saltar), Tus hábitos, Tus horarios (mañana 08:00, noche 21:00, permiso de avisos y aviso de batería en HONOR/Huawei), Modo duro (activado por defecto), Tu compañero (VINCULAR MÁS TARDE) y Revisa y empieza.
  2. **Hábitos**: 8 plantillas con las 4 primeras **ya marcadas**; menos de 3 bloquea SIGUIENTE; más de 6 solo avisa (sin máximo). El contador suma el valor de cada hábito (`4 hábitos · 2 h 25 min al día`). Cada plantilla se edita en la misma hoja de Hoy. Esto contradice dos puntos de D-006 (sin preselección y máximo de 5, confirmado el 2026-12-08): manda la especificación de la Fase 4, más reciente.
  3. El borrador se guarda en DataStore a cada cambio (codificación propia en `OnboardingDraft.kt`): si se cierra la app a mitad, se sigue en el mismo paso. EMPEZAR guarda todo en una transacción y borra el borrador.
  4. Yo futuro en la tabla **local** `future_self` (Room v5, `MIGRATION_4_5`), **sin columnas de sync**: nunca se sube (D-023, punto 6; D-024, punto 4). La hora de la noche y los interruptores de avisos son ajustes locales (DataStore); la hora de la mañana sigue en el perfil.
  5. La base admite perfiles sin fecha de nacimiento (D-019); la fecha obligatoria y el mínimo de 3 hábitos los impone el propio flujo.
  6. **Ajustes**: lista con Tú, Yo futuro, Hábitos (con Archivados plegados y asa ≡ para reordenar), Avisos, Modo, Compañero (deshabilitado) y Acerca de, y DEPURACIÓN al final solo en debug. Cada fila abre el mismo control del onboarding. Quien ya tenía perfil no vuelve a ver el onboarding: completa lo que falte desde Ajustes.
- **Alternativas descartadas**: mantener D-006 (no recoge lo que necesitan las fases 5 a 7).
- **Consecuencias**: los avisos se programan en la Fase 5 (aquí solo se guardan horas e interruptores y se pide el permiso). «Se suaviza solo durante 3 días» es el modo sereno de la Fase 5 (D-024, punto 2): aquí solo se anuncia.
- **Revisado por**: equipo humano (especificación de la Fase 4) + Claude (Opus 5.5) + Codex (`gpt-6.2-astra`, revisión de la Fase 4, ver D-027).

### D-024 · Estrategias para los 5 riesgos de producto

- **Fecha**: 2026-12-08
- **Tipo**: Producto
- **Estado**: Aceptada como dirección (cada punto se concreta y se implementa en la fase indicada; lo marcado «después» sigue el protocolo del buzón)
- **Contexto**: el resumen del proyecto tras la Fase 3 identificó 5 riesgos: marcar sin hacer, tono duro con ánimo bajo, novedad que se gasta, datos sensibles y cambios en el núcleo. Documento de trabajo: «isiteki: estrategias para los 5 riesgos» (https://claude.ai/artifact/7A1nGeu6Hm11WBg1zQ3XUA).
- **Decisión**:
  1. **Marcar sin hacer**: que mentir no compense y que corregir sea gratis. Ya: lo marcado en AYER celebra menos y queda como tarde (D-022, `isLateLog`). Fase 5: una vez por semana, en la revisión, «¿Algo marcado que no hiciste?»; desmarcar ahí solo corrige horas, sin culpa. Fase 9: el compañero ve «marcado al día siguiente». Después: evidencia simple (foto o número) solo en hitos grandes (66 y 100 días), nunca en cada hábito. Se descarta limitar cuántos hábitos se marcan tarde.
  2. **Tono duro y ánimo bajo**: duro antes de actuar, nunca después de fallar. Fase 4: interruptor de modo duro en el onboarding y en Ajustes, que se apaga sin advertencias. Fase 5: modo sereno automático (ánimo 1-2 dos mañanas → 3 días sin mortalidad y solo el hábito más pequeño), probado con un escenario de DEPURACIÓN. Regla fija: ningún texto duro sin una acción concreta para hoy, ni comparaciones con el compañero ni juicios a la persona. Después: con ánimo bajo varias semanas, sugerir hablar con alguien de confianza.
  3. **Novedad que se gasta**: siempre un hito cercano y algo nuevo cada pocas semanas, sin premios al azar. Semana 1: racha de 7 y primer nivel de área (Fase 3). Semanas 2-4: vistas de año y vida y metas (Fase 6). Mes 1: racha de 30, celebración grande, yo futuro y hito de 66 días (Fase 7). Mes 1-2: duelo y racha conjunta (Fases 8 y 9). Después: arte del personaje por etapas, logros ocultos y un reto nuevo al mes. Textos de 5 a 7 variantes por momento que rotan por fecha (no al azar) y un resumen de una línea cada lunes.
  4. **Datos sensibles**: que no puedan subirse aunque alguien se equivoque (D-023, punto 6). Fase 8: esos campos en tablas locales sin columnas de sincronización; lo que se sube es una lista cerrada de campos; test de arquitectura que falla si alguno aparece en lo enviado a Supabase; reglas de acceso por fila; revisar los avisos de seguridad de Supabase y auditoría de Codex (nivel más capaz) antes de instalar en el móvil del compañero.
  5. **Cambios en el núcleo**: ningún cambio en `domain/rules` llega a `main` sin tests y sin revisión de Codex en el nivel más capaz. Cada fase en su rama y fusión solo tras la prueba en el móvil. Recomendado pronto: GitHub Actions que pase `test` en cada petición de fusión y una plantilla de petición con la casilla «¿Toca `domain/rules`? → revisión de Codex adjunta».
- **Alternativas descartadas**: vigilar el cumplimiento con evidencia en cada hábito (convierte la app en un trámite); castigar lo marcado tarde (castiga al que solo olvidó anotarlo); recompensas al azar para combatir el aburrimiento (dopamina fácil, contra las reglas del proyecto).
- **Consecuencias**: las especificaciones de las Fases 4, 5, 7, 8 y 9 deben incluir su parte de esta decisión; quien escriba cada fase la revisa antes. Los puntos «después» entran en `IDEAS_INBOX.md` como PROPUESTA cuando toque planificarlos.
- **Revisado por**: equipo humano (pedido de registrarlas el 2026-12-08) + Claude (Opus 5.5). Pendiente: opinión de Codex sobre el balance de producto (punto 1 y 3) antes de la Fase 5.

### D-023 · Decisiones de producto confirmadas por el equipo humano el 2026-12-08

- **Fecha**: 2026-12-08
- **Tipo**: Producto
- **Estado**: Aceptada (confirmadas por el equipo humano el 2026-12-08)
- **Contexto**: varias reglas del rediseño se habían aplicado desde la primera versión de la especificación (D-015) o estaban pendientes de confirmar. El equipo las confirma de forma explícita en la especificación de la Fase 3.1.
- **Decisión**:
  1. Nivel de área: `2,5·L·(L−1)` horas; nivel global: `10·L·(L−1)` horas; «DOMINIO» desde 1.000 h en un área.
  2. Los minutos se copian al registro al marcar: cambiar un hábito no reescribe el pasado.
  3. Hábitos «N veces por semana» (1 a 6) además de días fijos.
  4. Como mucho 3 metas con cuenta atrás (Fase 6).
  5. Pestañas principales: **Hoy** (con su pestaña interna Ayer, D-022) · **Tiempo** · **Yo** · **Dúo**.
  6. El ánimo, el sueño, el momento memorable, las frases del yo futuro y la fecha de nacimiento **nunca se suben a Supabase**.
  7. Las herramientas de DEPURACIÓN existen solo en la compilación debug, con el modo prueba en una base separada (D-019).
  8. El empujón al compañero usa WorkManager cada 15 min, sin Firebase (Fase 9).
- **Consecuencias**: los puntos 1 a 3 ya están en el código (D-015, `domain/rules`); el 7 llega con D-019; los demás guían las fases siguientes. El punto 6 se respeta al diseñar la sincronización (contrato de D-001): esos campos quedan solo en el dispositivo.
- **Revisado por**: equipo humano + Claude (Opus 5.5).

### D-022 · Pestaña AYER dentro de Hoy

- **Fecha**: 2026-12-08
- **Tipo**: Producto
- **Estado**: Aceptada (mantiene D-016)
- **Contexto**: en la Fase 3 ayer era una fila escondida («AYER · completar») que abría una hoja. Ayer olvidado tiene que verse sin buscarlo.
- **Decisión**: bajo la cabecera de Hoy hay dos pestañas de texto, **HOY · AYER** (se cambia con un toque o deslizando). AYER muestra las mismas filas que HOY para ayer (`AYER · LUN 07 DIC  2/4`, los hábitos de días fijos y ESTA SEMANA con lo marcado ayer). Si ayer sigue abierto y tiene hábitos programados sin marcar, la pestaña lleva un punto (`AYER ·`). Un toque marca ayer, con la fecha de la pestaña que se ve (D-016). Marcar tarde da una **recompensa menor**: casilla y `+45 min`, sin vibración, con `+45 min a Cuerpo. Tarde, pero cuenta.` y nunca «DÍA QUE CUENTA». Con la revisión de ayer confirmada (D-003), la pestaña queda en solo lectura con `Ayer ya está cerrado.` Desaparecen la fila y la hoja de ayer de la Fase 3; la revisión de la mañana (sueño y momento) sigue, enlazada desde AYER. La función pura `isLateLog(log, zone)` dice si un registro se creó un día local posterior al suyo; aún no se muestra (servirá para «marcado al día siguiente» en la Fase 9).
- **Consecuencias**: la regla de la racha no cambia (D-004): un día abierto sin registros sigue siendo pendiente.
- **Revisado por**: equipo humano (especificación de la Fase 3.1) + Claude (Opus 5.5) + Codex (`gpt-6.2-astra`, esfuerzo alto).

### D-021 · Migración v2 → v3 explícita: D-012 sin excepciones

- **Fecha**: 2026-12-08
- **Tipo**: Técnica
- **Estado**: Aceptada (sustituye a D-017)
- **Contexto**: D-017 dejaba un borrado automático en el código (`fallbackToDestructiveMigrationFrom(2)`), una excepción a D-012.
- **Decisión**: `MIGRATION_2_3` explícita en `data/local/Migrations.kt`: borra las 5 tablas de la v2 (sin equivalencia de áreas ni de XP a minutos) y crea las de la v3 con el SQL exportado en `schemas/.../3.json`. No queda ningún `fallbackToDestructiveMigration`. Caso en `MigrationTest` (valida el esquema resultante). En la misma fase, `MIGRATION_3_4` (D-019) recrea `profiles` con `birth_date` opcional conservando las filas.
- **Consecuencias**: en el móvil del equipo, ya en la v3, solo se aplica la 3 → 4, sin pérdida de datos. D-012 vuelve a valer sin excepciones.
- **Revisado por**: equipo humano (especificación de la Fase 3.1) + Claude (Opus 5.5).

### D-020 · Semana parcial: se exige la parte de los días activos

- **Fecha**: 2026-12-08
- **Tipo**: Producto
- **Estado**: Aceptada (precisa D-015)
- **Contexto**: hallazgo 5 de la revisión de Codex de la Fase 3: un hábito «6 veces por semana» creado o archivado a mitad de semana seguía exigiendo 6, y esa semana casi no podía llegar al 70 %.
- **Decisión**: para cada hábito «N veces por semana» y cada semana, `d` = días de esa semana en que el hábito existía, no estaba archivado y su versión vigente era semanal. **Objetivo exigible = ⌈N × d / 7⌉** (con d = 7 es N; con d = 0 no cuenta esa semana). Numerador = `min(veces hechas en esos días, objetivo exigible)`: las marcas de más siguen sumando minutos, pero no suben el %. La primera semana en la app y los cambios de cadencia a mitad de semana usan la misma regla; N es el de la última versión semanal de la semana. Hoy muestra el objetivo exigible (`0/1`, no `0/2`) y, si es menor que N, `· semana parcial` en gris.
- **Ejemplos (con test en `WeekRulesTest`)**: 2/semana creado el sábado → 1; 6/semana creado el jueves → 4; 6/semana archivado el martes con 1 marca el lunes (d = 1) → 1/1, cumple; 3/semana creado el miércoles → 3; de días fijos a 2/semana el viernes → 1.
- **Revisado por**: equipo humano (decisión del 2026-12-08) + Claude (Opus 5.5) + Codex (`gpt-6.2-astra`, esfuerzo alto).

### D-019 · Modo prueba en debug y fuera el perfil de prueba

- **Fecha**: 2026-12-08
- **Tipo**: Técnica | Producto
- **Estado**: Aceptada
- **Contexto**: probar rachas, escudos y semanas obligaba a esperar días, y el perfil de prueba automático de la Fase 3 mezclaba datos de prueba con los reales.
- **Decisión**:
  1. Se eliminan `ensureDemoProfile` y `DemoProfile`. Sin perfil se abre la configuración inicial, con un campo opcional **Fecha de nacimiento**; sin ella, Hoy muestra solo la fecha (sin semana de vida). `Profile.birthDate` pasa a ser opcional (migración real 3 → 4, D-012).
  2. **Ajustes > DEPURACIÓN**, solo si `BuildConfig.DEBUG` (el código vive en `src/debug`; en `src/release` la fábrica devuelve `null`):
     - **Modo prueba**: otra base (`isiteki-prueba.db`) y otro DataStore (`isiteki_prefs_prueba`). Los datos reales ni se leen ni se escriben mientras está activo; al apagarlo vuelven intactos. El modo se guarda aparte (`isiteki_mode`) porque hay que leerlo antes de abrir nada; la app tiene un contenedor por modo y vuelve a abrir la interfaz al cambiar. Mientras está activo, una franja fija de 20 dp arriba de todas las pantallas, `MODO PRUEBA · fecha simulada LUN 14 DIC`, en JetBrains Mono 11 sp, fondo blanco y texto negro (la única inversión de color de la app).
     - **Fecha simulada** (−1 día · +1 día · Volver a hoy): un desplazamiento de días en `SystemDateProvider`, guardado en el DataStore de prueba. Con la base real, desplazarla lanza un error.
     - **Escenarios** (Racha de 6, Racha 12 con escudo usado, Escudo disponible, Racha rota récord 23, Semana al 69 %, Semana parcial, Ayer olvidado, Vacío): cada uno vacía la base de prueba, crea el perfil «Prueba» (nacido el 15-06-1995), fija la fecha simulada y escribe el historial directamente en Room, sin la ventana de registro. Esa vía solo existe en debug y comprueba que la base activa es la de prueba (si no, error). Cada escenario tiene su test (`ScenariosTest`) con la racha, el récord, el escudo y el % de semana que promete.
     - **Reiniciar mis datos** (diálogo `¿Borrar todos tus datos y volver a configurar?`): el único botón que toca la base real, y solo con el modo prueba apagado. Es una acción explícita del usuario, no una migración: no choca con D-012.
- **Consecuencias**: por D-004, un día abierto (hoy, o ayer sin revisión) sin registros es pendiente, no fallado. Para ver un fallo cerrado hay que pasar **2 días**, o pasar 1 y confirmar la revisión de ayer. Si hoy es lunes, el escenario «Racha 12 con escudo usado» simula el martes, para que el fallo salvado caiga en la semana actual.
- **Revisado por**: equipo humano (especificación de la Fase 3.1) + Claude (Opus 5.5) + Codex (`gpt-6.2-astra`, esfuerzo alto).

### D-018 · Cómo se encajan las especificaciones de `docs/specs` con la arquitectura

- **Fecha**: 2026-12-08
- **Tipo**: Técnica
- **Estado**: Aceptada
- **Contexto**: las especificaciones de las fases 3 a 7 (`docs/specs/`) se escribieron como prompts genéricos para «el agente del IDE» y en algunos puntos chocan con decisiones ya adoptadas (D-001, D-002, `docs/ARCHITECTURE.md`).
- **Decisión**: se cumple lo que la especificación pide **para el usuario** (pantallas, textos, reglas de producto) y se mantiene la arquitectura donde la especificación solo sugiere una implementación:
  1. Ids de texto UUID (D-001), no `Long`.
  2. La programación sigue **versionada** (D-002): cada versión es «días de la semana» o «N veces por semana». Editar los días nunca cambia el pasado.
  3. El perfil (nombre, nacimiento, horizonte de vida, inicio) vive en Room, porque se sincronizará y el compañero verá parte. DataStore solo guarda ajustes locales (modo duro, horas de aviso, pistas ya vistas).
  4. El tipo de hábito conserva el nombre `HabitType` (`AVOID` = la `NEGATIVE` de la especificación).
  5. Git: rama por fase y entrada en `main` por PR, con commits convencionales en inglés (`docs/ARCHITECTURE.md` §8.3), en lugar de `git push` directo a `main`.
- **Consecuencias**: el comportamiento visible es el de la especificación; el código sigue las capas y tests de la arquitectura.
- **Nota (2026-12-08, Fase 3.1)**: la copia de `docs/specs/` era la primera versión de las especificaciones y estaba desactualizada; se borró del repositorio. **A partir de ahora, la especificación de cada fase es el prompt que el equipo humano pega en la sesión**, no un archivo del repo. Lo que se decide en cada fase queda registrado aquí.
- **Revisado por**: Claude (Opus 5.5). Revisión de Codex de la Fase 3 en `docs/audit/codex-fase3-review-2026-12-08.md`.

### D-017 · Migración destructiva solo desde el esquema v2

- **Fecha**: 2026-12-08
- **Tipo**: Técnica
- **Estado**: Sustituida por D-021
- **Contexto**: la Fase 3 cambia áreas, XP por minutos y programación. La especificación permite `fallbackToDestructiveMigration()` hasta la Fase 8 porque el móvil solo tiene datos de prueba.
- **Decisión**: el paso de v2 a v3 borra los datos (`fallbackToDestructiveMigrationFrom(2)`). Para cualquier versión posterior a la 3 sigue valiendo D-012 (migración real y caso en `MigrationTest`).
- **Alternativas descartadas**: migrar v2→v3 (habría que inventar la equivalencia de áreas y de XP a minutos para datos de prueba); destructiva para todas las versiones (perdería la protección de D-012 justo antes de tener datos reales).
- **Consecuencias**: los datos de prueba del móvil se pierden al instalar la Fase 3. Copia hecha antes en `C:\Users\LENOVO\isiteki-backups\2026-12-08\`. Al abrir sin perfil se crea el perfil de prueba de la especificación.
- **Revisado por**: equipo humano (especificación de la Fase 3) + Claude (Opus 5.5).

### D-016 · Ayer se puede marcar desde Hoy y Mes

- **Fecha**: 2026-12-08
- **Tipo**: Producto
- **Estado**: Aceptada (sustituye a D-014)
- **Contexto**: la Fase 3 (§1.7 y §3.8) y la Fase 6 permiten marcar ayer desde la fila «AYER · completar» de Hoy y desde la cuadrícula de Mes.
- **Decisión**: fuera de la revisión se puede escribir **hoy o ayer**, con `checkLog` (ventana de 2 días, programación y cierre por revisión). La fecha escrita es siempre **la que el usuario ve en la lista** que toca, nunca la que deduzca el reloj. Una revisión confirmada sigue cerrando ayer (D-003).
- **Consecuencias**: desaparecen `checkTodayLog` y `LogCheck.NOT_TODAY`. Un toque en la lista de hoy a las 23:59:59 que se guarde pasada la medianoche cuenta para el día que se veía, que sigue abierto.
- **Revisado por**: equipo humano (especificaciones del 2026-12-08) + Claude (Opus 5.5).

### D-015 · El tiempo invertido sustituye a la XP

- **Fecha**: 2026-12-08
- **Tipo**: Producto
- **Estado**: Aceptada (sustituye a D-005)
- **Contexto**: rediseño de producto del 2026-12-08 («isiteki: sistema de enganche y motivación»), detallado en las especificaciones de las fases 3 a 7 (primera versión, ver D-018) y aprobado por el equipo humano.
- **Decisión**: cada hábito vale unos minutos (5 a 240; Pequeño 10, Medio 30, Grande 60) que se congelan en el registro al marcar. Las horas por área solo suben con progreso real. Áreas: Mente, Cuerpo, Profesión y Familia. Nivel de área: `2,5·L·(L−1)` horas; nivel global: `10·L·(L−1)` horas; «DOMINIO» desde 1.000 h en un área. Hábitos «N veces por semana» además de días fijos. Una semana cuenta con ≥ 70 % de cumplimiento. Reloj de vida en semanas (horizonte 80 años por defecto). La racha y el escudo semanal se mantienen (D-004).
- **Consecuencias**: la revisión matutina sigue sin dar nada. Las reglas viven en `domain/rules` con tests; las demás fases (4 a 7) se construyen sobre esto.
- **Revisado por**: equipo humano + Claude (Opus 5.5). Pendiente de revisión de Codex (nivel más capaz) al cerrar la Fase 3.

### D-014 · «En Hoy solo se edita hoy» lo impone el dominio

- **Fecha**: 2026-12-08
- **Tipo**: Producto | Técnica
- **Estado**: Sustituida por D-016
- **Contexto**: hallazgo H-3 de `docs/reports/analisis-estado-actual.md`. D-003 dice que en HOY solo se edita hoy y ayer solo desde la revisión, pero el dominio solo lo garantizaba a medias: `setDone` validaba con la ventana de 2 días (`checkLog`), así que cualquier pantalla futura podía escribir en ayer saltándose la revisión, y D-010 (1) aceptaba de forma explícita un toque de las 23:59:59 cuya escritura terminara pasada la medianoche. Decisión D-2 de `docs/ARCHITECTURE.md` §10.
- **Decisión**: fuera de la revisión matutina **solo se escribe en el día local actual**. `HabitLogRepository.setDone` valida dentro de la transacción con `checkTodayLog` (`ReviewRules.kt`): cualquier fecha distinta de `currentDate()` (ayer, el futuro o un día ya cerrado) se rechaza con el motivo nuevo `LogCheck.NOT_TODAY`, y Hoy muestra «SOLO SE EDITA HOY. AYER SE CORRIGE EN LA REVISIÓN.» (resuelto con un `when` exhaustivo). Para hoy siguen valiendo la programación y el cierre por revisión de `checkLog`. **La revisión matutina es la única vía para escribir en ayer**: `confirm` aplica sus altas con `planReviewWrites`, que usa `checkLog` (ventana de 2 días) directamente y nunca pasa por `setDone`.
- **Alternativas descartadas**: dejarlo como convención de la UI con un KDoc y un test que fijara el comportamiento (otra pantalla podría romperlo sin que nada avisara); aceptar ayer solo durante unos segundos tras la medianoche (otra regla con reloj, difícil de probar y sin necesidad real).
- **Consecuencias**: un toque a las 23:59:59 cuya escritura acabe pasada la medianoche **se rechaza**, no escribe nada y se ve el aviso; esa marca se recupera en la revisión matutina del día siguiente, que existe para eso. Sustituye a la última frase de D-010 (1) y precisa la de D-003 («la fecha de un toque en HOY se fija al tocar y se revalida al escribir»: ahora se revalida contra hoy, no contra la ventana). Cubierto en `ReviewRulesTest`, `CodexEdgeCasesTest`, `RepositoryTest` y `TodayViewModelTest`.
- **Revisado por**: equipo humano (aprobada el 2026-12-08) + Claude (Opus 5.5). Cambio en `domain/rules`: pendiente la revisión de Codex en el nivel más capaz (AGENTS.md).

### D-013 · Copias de seguridad: traspaso entre dispositivos sí, nube no

- **Fecha**: 2026-12-08
- **Tipo**: Técnica | Producto
- **Estado**: Aceptada
- **Contexto**: hallazgo H-2 de `docs/reports/analisis-estado-actual.md`. Con `android:allowBackup="true"` y sin reglas, la copia automática de Google subía a la nube toda la base de datos (hábitos, sueño, momentos memorables). Pero hasta que exista la sincronización con Supabase, cambiar de móvil sin ninguna copia sería perder todo el progreso. Decisión D-1 de `docs/ARCHITECTURE.md` §10.
- **Decisión**: **solo traspaso entre dispositivos, sin copia en la nube.** Se traspasan la base Room (`isiteki.db` con sus `-wal` y `-shm`) y los ajustes de DataStore (`files/datastore`); nada más.
  - **Android 12+ (API 31+)**: `android:dataExtractionRules` → `res/xml/data_extraction_rules.xml`. `<cloud-backup>` excluye todos los dominios (si la sección faltara, la nube quedaría activada entera) y `<device-transfer>` incluye solo esos archivos. En estas versiones `fullBackupContent` se ignora.
  - **Android 9 a 11 (API 28-30)**: `android:fullBackupContent` → `res/xml-v28/backup_rules.xml`, con esos mismos archivos en `<include ... requireFlags="deviceToDeviceTransfer"/>`. Al haber solo `<include>`, la copia en la nube no contiene nada.
  - **Android 8.x (API 26-27)**: `requireFlags` no existe antes de API 28, y la documentación avisa de que añadirlo «prevents backups from working on previous Android versions» y pide recursos alternativos. Sin ese atributo no se puede distinguir la nube del traspaso, así que `res/xml/backup_rules.xml` lo excluye todo: **en Android 8 no hay ni nube ni traspaso**. Se prioriza la privacidad. Los móviles del equipo tienen versiones más recientes.
- **Alternativas descartadas**: `allowBackup="false"` (cambiar de móvil perdería todo hasta que haya sync; además, según la documentación, en algunos fabricantes no desactiva el traspaso en Android 12+); dejar la copia en la nube (datos personales en la cuenta de Google sin que el usuario lo decida).
- **Consecuencias**: al cambiar de móvil con el asistente de Android (cable o transferencia directa) el progreso viaja; una restauración desde la nube instala la app vacía. Cuando exista Supabase, la sync será la vía de recuperación y esto se revisa. No se ha probado un traspaso real en un dispositivo; las reglas pasan `lintDebug` sin avisos.
- **Revisado por**: equipo humano (aprobada el 2026-12-08) + Claude (Opus 5.5).
- **Fuentes**: https://developer.android.com/identity/data/autobackup y https://developer.android.com/about/versions/12/behavior-changes-12 (consultadas el 2026-12-08).

### D-012 · Migraciones reales de Room desde 2026-12-08

- **Fecha**: 2026-12-08
- **Tipo**: Técnica
- **Estado**: Aceptada (precisa D-009)
- **Contexto**: hallazgo H-1 de `docs/reports/analisis-estado-actual.md`. D-009 permitía `fallbackToDestructiveMigration` hasta el primer APK firmado, pero la app ya se usa con datos reales en un APK de depuración (base de datos en la versión 2) y la segunda persona la instalará antes de que exista un APK firmado. Con el fallback, cualquier subida de versión sin migración borraría todo el progreso sin avisar. Decisión D-3 de `docs/ARCHITECTURE.md` §10.
- **Decisión**: **migraciones reales desde 2026-12-08; toda subida de versión exige migración + test.** Se quita `fallbackToDestructiveMigration` y la base se construye con `.addMigrations(*ALL_MIGRATIONS)` (`data/local/Migrations.kt`). Cada subida de `IsitekiDatabase.VERSION` añade en el mismo commit su JSON en `app/schemas/`, su migración (`AutoMigration` si es solo aditiva, `Migration` manual si transforma datos) y su caso en `MigrationTest` (androidTest), que parte de la versión 2. Una migración publicada no se edita: se corrige con otra. La congelación de D-009 se adelanta del primer APK firmado a hoy; el resto de D-009 sigue vigente.
- **Alternativas descartadas**: esperar al APK firmado como decía D-009 (un APK de depuración con datos reales merece la misma protección); mantener el fallback solo en depuración (el móvil del usuario usa justo esa build).
- **Consecuencias**: una versión nueva sin migración hace fallar la apertura de la base (error visible en desarrollo) en lugar de borrar los datos en silencio. Esta decisión no sube la versión: el esquema sigue en la 2 (`2.json` sin cambios desde que se creó), la misma que está instalada, así que la actualización abre la base existente sin migrar nada. Los tests instrumentados de migración se ejecutan con `connectedDebugAndroidTest` al tocar `data/local`.
- **Revisado por**: equipo humano (aprobada el 2026-12-08) + Claude (Opus 5.5).

### D-011 · Los registros con fecha futura no dan XP hasta su día

- **Fecha**: 2026-12-08
- **Tipo**: Producto | Técnica
- **Estado**: Aceptada (precisa D-005)
- **Contexto**: hallazgo H-8 de `docs/reports/analisis-estado-actual.md`. Si el reloj retrocede (cambio manual de hora o de zona horaria) puede haber registros con fecha posterior a hoy. La racha, la cuadrícula del mes y `checkLog` ya los ignoraban o los bloqueaban, pero la XP total y los niveles por área sí los sumaban. Decisión D-5 de `docs/ARCHITECTURE.md` §10.
- **Decisión**: un registro con `local_date` posterior al día local de hoy **no da XP** (ni global ni por área) **hasta que llega su día**; entonces cuenta con la XP y el área congeladas, sin cambios. No se borra ni se modifica: solo se excluye del cálculo (`earnedLogs`, usado por `computeProgress`).
- **Alternativas descartadas**: sumarlos siempre (el personaje subiría con días que aún no han pasado, incoherente con la racha); borrarlos o reasignarlos a hoy (reescribe el pasado y rompe el contrato de sync de D-001).
- **Consecuencias**: con el reloj atrasado, la XP y el nivel pueden bajar temporalmente y vuelven solos al llegar el día. `xpOn(logs, date)` no mira el reloj: quien la usa para la XP ganada pasa un día ya llegado (Hoy pasa `today`). Cubierto en `ProgressTest`.
- **Revisado por**: equipo humano (aprobada el 2026-12-08) + Claude (Opus 5.5).

### D-010 · Precisiones de fecha y revisión tras la auditoría de la implementación

- **Fecha**: 2026-12-07
- **Tipo**: Técnica
- **Estado**: Aceptada (precisa D-003; el punto 1 lo precisa D-014)
- **Contexto**: la auditoría de Codex sobre los Hitos 1-3 (`docs/audit/codex-audit-result.md`) encontró 2 bugs altos y 3 medios de fechas y revisión.
- **Decisión**: (1) en HOY, el día se lee del reloj **al tocar**; si no coincide con el que se ve, el toque se descarta y la lista se refresca; (2) la revisión aplica solo las **correcciones explícitas** respecto a lo que el usuario vio al abrirla; (3) el **cierre persistido** de un día (revisión confirmada) manda sobre el reloj local, incluso si un cambio de zona lo devuelve a ese día; (4) la fecha objetivo de la revisión viaja en la ruta y sobrevive a la muerte del proceso; (5) la revisión muestra y permite retirar registros activos de hábitos archivados ese día; las altas siguen exigiendo programación.
- **Consecuencias**: detalle y tests en `docs/audit/codex-audit-resolution.md`.
- **Nota (2026-12-08)**: D-014 precisa el punto 1. Un toque fijado en un día cuya escritura termina en otro (p. ej., a las 23:59:59) ya no se acepta aunque siga en la ventana de 2 días: se rechaza con `LogCheck.NOT_TODAY` y se recupera en la revisión.
- **Revisado por**: Codex (`gpt-6.2-astra`, esfuerzo alto) + Claude (Opus 5.5).

### D-009 · Pestañas HOY / MES / PERSONAJE, perfil en Room y migración destructiva temporal

- **Fecha**: 2026-12-07
- **Tipo**: Técnica | Producto
- **Estado**: Aceptada (precisada por D-012: migraciones reales desde 2026-12-08)
- **Contexto**: el plan del Bloque 1 (§0) proponía reorganizar pestañas y almacenamiento.
- **Decisión**: pestañas **HOY · MES · PERSONAJE** (desaparece PROGRESO). El perfil pasa de DataStore a la tabla Room `profiles` (sincronizable); DataStore queda solo para ajustes locales. La base de datos sube a la versión 2 con `fallbackToDestructiveMigration` **solo hasta el primer APK firmado**; desde ahí, migraciones reales obligatorias.
- **Alternativas descartadas**: migración manual v1 → v2 (la app no se ha distribuido y v1 no tenía datos reales).
- **Consecuencias**: quien tenga instalada la build de la Fase 1 pierde sus datos de prueba al actualizar.
- **Revisado por**: equipo + Claude (Opus 5.5).

### D-008 · Mes: cuadrícula hábitos × días con sueño y momento memorable

- **Fecha**: 2026-12-07
- **Tipo**: Producto
- **Estado**: Sustituida por D-031
- **Contexto**: ideas 2 y 5 del buzón; el equipo pidió implementarlas en el Bloque 2.
- **Decisión**: la pestaña MES muestra una cuadrícula hábitos × días (1..31) con estados dibujados solo con formas B/N (cumplido, fallado, pendiente/sin registro, no programado, futuro) y el % de cumplimiento por hábito = cumplidos / (cumplidos + fallados) del mes; debajo, la línea de horas de sueño en el **mismo eje de días**. Las horas de la revisión del día D (noche de D a D+1) se dibujan en D+1. Al tocar un día se muestra su momento memorable en un pie estilo HUD.
- **Alternativas descartadas**: fotos en el momento memorable; compartirlo con el otro usuario (queda privado hasta que exista Supabase).
- **Consecuencias**: el sueño y el momento se capturan en la revisión matutina (D-007).
- **Confirmación (2026-12-08)**: el informe de sesión (`docs/reports/fase2-session-report.md` §4) las dio por aprobadas en ausencia del equipo; **el equipo humano confirmó de forma explícita las ideas 2 y 5 el 2026-12-08** (D-4 de `docs/ARCHITECTURE.md` §10).
- **Confirmación (2026-12-08)**: que las horas de la revisión del día D (noche de D a D+1) se dibujen en **D+1**, el día en que uno se despierta (`sleepByWakeDate`), se tomó en autonomía y **el equipo humano lo confirmó de forma explícita el 2026-12-08**.
- **Revisado por**: equipo + Claude (Opus 5.5).
- **Origen**: `IDEAS_INBOX.md`, ideas 2 y 5.

### D-007 · Revisión matutina en 1 pantalla: corrección + sueño + momento memorable

- **Fecha**: 2026-12-07
- **Tipo**: Producto
- **Estado**: Aceptada
- **Contexto**: auditoría de Codex, Obs. 5 (sesiones < 30 s).
- **Decisión**: la revisión de ayer es una sola pantalla con los registros existentes de ayer (corregibles en 1 toque), un selector rápido de horas de sueño (pasos de 0,5 h, 0-16 h, opcional) y un momento memorable opcional de 1 línea (máx. 80 caracteres). Un único botón confirma todo (D-003).
- **Consecuencias**: la revisión también tiene sentido en días sin hábitos programados (registra sueño y momento), salvo antes del alta del perfil.
- **Confirmación (2026-12-08)**: permitir la revisión en días sin hábitos programados se tomó en autonomía (`docs/reports/fase2-session-report.md` §4) y **el equipo humano lo confirmó de forma explícita el 2026-12-08**.
- **Revisado por**: equipo + Codex (Obs. 5) + Claude (Opus 5.5).

### D-006 · Onboarding de 1 pantalla (< 30 s)

- **Fecha**: 2026-12-07
- **Tipo**: Producto
- **Estado**: Sustituida por D-025 (antes: aceptada, sustituía al onboarding de 5 pasos / 60 s del borrador)
- **Contexto**: auditoría de Codex, Obs. 5.
- **Decisión**: una pantalla con nombre (1-24 caracteres), hora de la revisión matutina (pasos de 30 min, 07:30 por defecto), **1 hábito propio obligatorio** (título + área + tipo, No negociable por defecto) y plantillas opcionales activables en 1 toque, sin preselección. Máximo 5 hábitos, sin títulos repetidos. El catálogo incluye hábitos accionables de Tiempo: «Definir las 3 prioridades del día» y «Sin redes sociales la 1.ª hora despierto». Todos los hábitos empiezan diarios.
- **Alternativas descartadas**: preseleccionar plantillas (el usuario no elige de verdad; invita a aceptar sin pensar).
- **Consecuencias**: elegir días concretos y editar hábitos queda para un bloque posterior (el dominio ya lo soporta, D-002).
- **Confirmación (2026-12-08)**: el máximo de 5 hábitos (`ONBOARDING_MAX_HABITS`) se tomó en autonomía (`docs/reports/fase2-session-report.md` §4) y **el equipo humano lo confirmó de forma explícita el 2026-12-08**.
- **Revisado por**: equipo + Codex (Obs. 5) + Claude (Opus 5.5).

### D-005 · XP por tipo de hábito y cero XP vacía

- **Fecha**: 2026-12-07
- **Tipo**: Producto
- **Estado**: Sustituida por D-015
- **Contexto**: auditoría de Codex, Obs. 5: los 10 XP por confirmar la revisión premiaban días con 0 hábitos cumplidos.
- **Decisión**: No negociable **20 XP**, Aspiracional **15 XP**, Negativo evitado **15 XP**. **La revisión matutina no da XP.** Se elimina `Difficulty`; `Mission` pasa a `Habit` en código (en la UI puede seguir diciéndose "misión"). La XP y el área se congelan en cada registro. La fórmula de nivel (`100 * n`) no cambia.
- **Consecuencias**: máximo diario con 5 hábitos entre 75 y 100 XP; el personaje solo sube con hábitos reales.
- **Revisado por**: equipo + Codex (Obs. 5) + Claude (Opus 5.5).

### D-004 · Racha: escudo imputado al día fallado y días pendientes

- **Fecha**: 2026-12-07
- **Tipo**: Producto
- **Estado**: Aceptada
- **Contexto**: auditoría de Codex, Obs. 4.
- **Decisión**: (1) un día con ≥ 1 registro cuenta **en cuanto se registra**, aunque siga abierto, y se recalcula si se desmarca el último; (2) un día abierto (hoy, o ayer sin revisión confirmada) y programado sin registros es **pendiente**: ni suma, ni rompe, ni gasta escudo; (3) un día cerrado, programado y sin registros es un fallo: si hay racha activa gasta el escudo **de la semana del día fallado** (lunes a domingo), nunca el de la semana en la que se cierra; un domingo fallado cerrado el lunes consume el escudo de la semana anterior; (4) días sin nada programado son neutros.
- **Consecuencias**: la UI distingue PENDIENTE de FALLADO. Cubierto en `CodexEdgeCasesTest`.
- **Revisado por**: equipo + Codex (Obs. 4) + Claude (Opus 5.5).

### D-003 · Ventana de 2 días calendario y cierre atómico de la revisión

- **Fecha**: 2026-12-07
- **Tipo**: Técnica | Producto
- **Estado**: Aceptada (sustituye a la "ventana de 48 h" del borrador; precisada por D-010 y D-014)
- **Contexto**: auditoría de Codex, Obs. 3: carreras con la medianoche y pantallas abiertas durante días.
- **Decisión**: el día D se edita durante D y D+1 (hora local); a las 00:00 de D+2 queda cerrado. En HOY solo se edita hoy; ayer solo desde la revisión. La revisión **fija su fecha objetivo al abrirse**. Al confirmar, en **una transacción de Room** se revalidan ventana, alta del perfil y revisión ya hecha, y se aplican correcciones + sueño + momento + confirmación; si algo falla no se escribe nada. Si la ventana expiró (p. ej., abierta el lunes para el domingo y guardada el martes), la pantalla muestra **EXPIRADA**. Confirmar cierra ayer. La fecha de un toque en HOY se fija al tocar y se revalida al escribir.
- **Consecuencias**: el día local del dispositivo manda; un cambio manual de hora o de zona se acepta (riesgo asumido con 2 usuarios de confianza).
- **Nota (2026-12-08)**: D-014 hace que el dominio imponga «en HOY solo se edita hoy»: la fecha fijada al tocar se revalida al escribir contra el día actual (no contra la ventana de 2 días), y la revisión es la única vía para escribir en ayer.
- **Revisado por**: equipo + Codex (Obs. 3) + Claude (Opus 5.5).

### D-002 · Programación versionada por fecha efectiva

- **Fecha**: 2026-12-07
- **Tipo**: Técnica | Producto
- **Estado**: Aceptada
- **Contexto**: auditoría de Codex, Obs. 2: editar días o archivar reescribía la historia (rachas pasadas).
- **Decisión**: tabla `habit_schedules` (`habit_id`, `effective_from`, `days_of_week`, única por hábito y fecha). Cambiar días crea (o sustituye, si es del mismo día) una versión desde hoy. Archivar fija `archived_on` = hoy: desde ese día deja de estar programado, los días anteriores conservan historia y XP. Se puede registrar ayer un hábito archivado hoy si estaba programado y la revisión sigue abierta.
- **Consecuencias**: `isScheduled(habit, date)` usa la versión vigente en `date`.
- **Revisado por**: equipo + Codex (Obs. 2) + Claude (Opus 5.5).

### D-001 · Room preparado para sync offline-first (sin red hasta la Fase 3)

- **Fecha**: 2026-12-07
- **Tipo**: Técnica
- **Estado**: Aceptada
- **Contexto**: auditoría de Codex, Obs. 1: llegar a Supabase sin rehacer el esquema.
- **Decisión**: todas las tablas sincronizables llevan `id` TEXT (UUID generado en cliente: v4 para perfiles y hábitos; v5 determinista para registros, revisiones y versiones de programación), fechas de día como `local_date` TEXT `YYYY-MM-DD`, `created_at` y `updated_at` (epoch ms UTC, **solo auditoría**, nunca para decidir el día), `server_revision` INTEGER nullable, `sync_status` (`PENDING`/`SYNCED`) e `is_deleted` (tombstone). **No** se implementa el cliente de red ni la sincronización.
- **Contrato de sync para la Fase 3** (resumen):
  1. **Offline-first**: Room es la fuente de verdad local; toda escritura local pone `sync_status = PENDING` y `updated_at = now`. Nunca se borra físicamente una fila sincronizable.
  2. **Vinculación de perfil**: el perfil local nace sin cuenta (`remote_user_id = NULL`). Al iniciar sesión por primera vez, si la cuenta no tiene datos en el servidor, se sube el perfil local tal cual (mismos UUID) y se rellena `remote_user_id`. Si la cuenta ya tiene datos y el dispositivo también, se pide al usuario elegir cuál conservar (no se mezclan perfiles). Un perfil vinculado no se desvincula sin borrar los datos locales.
  3. **Subida (push)**: se envían las filas `PENDING` en orden de dependencia (perfil → hábitos → programación → registros → revisiones) con su `server_revision` conocida. El servidor acepta si coincide con la suya (o es NULL en una fila nueva), asigna una revisión nueva y el cliente marca `SYNCED`.
  4. **Bajada (pull)**: se piden filas con `server_revision` mayor que la última vista; se aplican si la fila local está `SYNCED`.
  5. **Conflictos**: misma fila cambiada en ambos lados → para `habit_logs` gana el estado "cumplido" (un registro real no se pierde) salvo tombstone más reciente por `updated_at`; para `morning_reviews` gana la ya confirmada y se conservan sueño y momento no vacíos; para `habits` y `habit_schedules`, *last-write-wins* por `updated_at` con desempate por id. Los ids deterministas (v5) hacen que dos dispositivos que marcan lo mismo produzcan la misma fila.
  6. Las reglas de dominio (ventana, escudo, XP) se recalculan siempre en el cliente a partir de los datos; el servidor no guarda nivel ni racha.
- **Alternativas descartadas**: ids autoincrementales (chocan entre dispositivos); timestamps UTC para el día (rompen con zonas horarias).
- **Revisado por**: equipo + Codex (Obs. 1) + Claude (Opus 5.5).
