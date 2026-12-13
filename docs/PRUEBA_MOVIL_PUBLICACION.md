# Prueba en el móvil: publicación (2026-12-13)

Una sola prueba sobre la punta de la pila (`feat/cierre-publicacion`), en lugar de una por rama: Fases 8.1, 8.2, 8.3, 9, 10, APK firmado, 11, 12 y el cierre de observaciones. Si todo pasa, se fusionan las PR en orden (#11 → #12 → #13 → #14 → 10 → firma → 11 → 12 → cierre).

## 0. Antes de instalar (5 min, con el HONOR conectado)

- [ ] Copia de la base real: `adb exec-out run-as com.isiteki.app tar c databases files shared_prefs > isiteki-backups/2026-12-13-publicacion.tar`.
- [ ] `.\gradlew.bat connectedDebugAndroidTest "-Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true"`: `MigrationTest` (incluidos 8→9, 9→10 y 10→11), `RoomContractTest`, `TaskSyncRoomTest` (501 filas), `BackupFilesTest` (5 casos) y `SupabaseAccountCancelTest` en verde. Después, borrar `databases/migration-test.db*` y desinstalar `com.isiteki.app.test`.
- [ ] `.\gradlew.bat installDebug` y abrir: tus hábitos y registros siguen ahí (migración a la v11).

## 1. Fase 8.1: batería (O-001, O-002)

- [ ] Onboarding (modo prueba, perfil nuevo): el paso de avisos abre la **lista general** de batería, no el diálogo directo.
- [ ] Pon Isiteki en «optimizar batería» y vuelve a Ajustes > Avisos: sale `[Optimización de batería activa. Los avisos pueden llegar tarde.]` con `AJUSTAR`. Quítala desde `AJUSTAR` y la línea desaparece.

## 2. Fase 8.2: rangos, reflexión, protagonista y VIDA

- [ ] Personaje: `NV 03 · E` (o el que toque) en cada área.
- [ ] Protagonista en Mes: brilla su columna y su fila en Hoy lleva borde blanco. `NINGUNO` lo quita.
- [ ] VIDA: `MARCAR FECHA` en una semana, se ve el contorno; borrarla lo deja como estaba.
- [ ] DEPURACIÓN «Rangos y marcas» y salir del modo prueba: los datos reales intactos.

## 3. Fase 8.3: Mes de un vistazo

- [ ] Mes se abre en SEMANA; las tres cifras y la barra del 70 % se entienden sin leer.
- [ ] Hoja del día: marcar ayer desde Mes; un día de la semana pasada se ve, pero no se marca.
- [ ] HORAS DE ESTE MES coincide con Personaje. HÁBITOS > TARJETAS y CUADRÍCULA se ven bien.

## 4. Fase 9: tareas

- [ ] TAREAS: captura una tarea, prográmala para HOY con hora dentro de 3 min. Suena el aviso; `HECHO` la completa y `+10 MIN` la aplaza.
- [ ] Completar: vibración corta, sonido y `1 de N hoy.` Desmarcar solo el mismo día.
- [ ] El bloque de tareas sale en Hoy, bajo los hábitos.

## 5. Fase 10: alarmas fuertes

- [ ] Tarea con `ALARMA` dentro de 2 min, con el móvil en silencio y la pantalla apagada: suena a pantalla completa y se corta como mucho a los 3 min.
- [ ] Reinicia el móvil con una alarma programada para 5 min después y **no lo desbloquees**: suena en la pantalla de bloqueo unos 3 min, sin pantalla completa (O-008). Repite desbloqueando antes: suena la alarma normal, a pantalla completa. Durante el arranque bloqueado, `adb logcat` sin `SQLiteCantOpenDatabase` ni cierres de la app (WorkManager espera al desbloqueo).
- [ ] Quita «Avisos puntuales» en el sistema: una alarma no suena más de 3 min (O-015.17).

## 6. Datos: exportar y restaurar (O-014), antes de pasar a release

- [ ] Ajustes > DATOS > `EXPORTAR`: guarda el archivo en Descargas (y cópialo al PC).
- [ ] Primero en la misma debug: `RESTAURAR` esa copia. La app se cierra y se abre sola con todo igual (racha, horas, hitos sin volver a celebrarse).
- [ ] Prueba a restaurar un ZIP cualquiera y un PDF: sale el error en una línea y no se toca nada.
- [ ] Instala el APK firmado (`assembleRelease`): obliga a desinstalar la debug.
- [ ] En la release limpia: en el paso 1 del onboarding, `RESTAURAR` con ese archivo. Entra directo en Hoy con hábitos, registros, revisiones, horas, hitos, plan del mes y tareas.

## 7. Fases 11 y 12: cuentas y asistente (después de crear Supabase)

- [ ] Ajustes > CUENTA: el código llega por correo (SMTP propio) a las **dos** cuentas.
- [ ] Una tarea creada en un móvil aparece en el otro solo si es la misma cuenta; nunca entre cuentas.
- [ ] Sin red, la línea de CUENTA cambia sola, sin tocar `SINCRONIZAR` (O-015.15).
- [ ] Escribe el código, toca `ENTRAR` y cancela enseguida: no queda sesión abierta (auditoría, punto 19).
- [ ] `adb shell dumpsys jobscheduler | findstr isiteki` muestra el trabajo con sesión, y desaparece al salir o al pasar a modo prueba. `dumpsys alarm` ya no tiene `com.isiteki.app.SYNC`.
- [ ] Con la app cerrada, una tarea creada desde el asistente llega en menos de una hora (WorkManager, O-013).
- [ ] `CREAR ENLACE`, conectar en Claude, y desde el chat: listar, crear, editar, completar y borrar una tarea. `ANULAR` corta el acceso.
- [ ] Despliegue y pruebas de la nube: pasos 1 a 9 de `supabase/README.md` (`RLS OK`, `MCP OK`, `ALTAS OK`, `MCP E2E OK`, `MCP E2E ANULADO OK` y revisar los registros, O-011 y O-015.9).

## 8. Comprobaciones en pantalla sin test automático

- [ ] Gira la pantalla tras completar una tarea en Hoy y en TAREAS: no vuelve a vibrar.
- [ ] Mes (8.2 y 8.3): la cabecera del protagonista brilla, la cuadrícula se abre en hoy con la cabecera visible y los nombres de las tarjetas se leen enteros.
- [ ] Onboarding completo en menos de 3 min.

## 9. Lo de siempre

- [ ] Marcar un hábito: racha, semana, horas y celebración como antes.
- [ ] Revisión matutina con ánimo; la pestaña AYER queda en solo lectura.
