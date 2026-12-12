# Revisión de Codex · Fase 10 (Alarmas fuertes): código

**Fecha** 2026-12-12 · **Modelo** `gpt-6.2-astra` (el más capaz, `-s read-only`) · **Esfuerzo** alto.

> Informe tal como lo entregó Codex, con los enlaces pasados a rutas relativas (D-038). Revisó `feat/fase9-tareas..feat/fase10-alarmas` en el commit `b17e296`; los números de línea son de ese commit.

**Corregiría el apagado antes de aprobar la Fase 10.** El canal `alarmas` configura el tono del sistema, `USAGE_ALARM` y `FLAG_INSISTENT`. El fallo está en cómo termina el timbre.

1. **ALTA · La alarma puede superar los tres minutos.** Con el móvil en reposo, `scheduleQuiet` usa `setAndAllowWhileIdle`, que Android puede retrasar incluso con «Avisos puntuales» concedido. Además, «Disparar el siguiente aviso ahora» llama directamente a `show` y omite el apagado. Unificar ambas rutas y poner la caducidad de 180 segundos en la propia notificación sonora. Conservar los botones en un aviso silencioso y retirar ambos al atenderlo. [AlarmReminderScheduler.kt:85](../../app/src/main/java/com/isiteki/app/data/reminders/AlarmReminderScheduler.kt#L85) · [DebugToolsImpl.kt:72](../../app/src/debug/java/com/isiteki/app/debugtools/DebugToolsImpl.kt#L72) · [Garantías de AlarmManager](https://developer.android.com/develop/background-work/services/alarms)

2. **MEDIA · La pantalla puede seguir ofreciendo `HECHO` y `+10 MIN` después de atender la alarma.** Al pulsar `HECHO` en la bandeja, la confirmación conserva el mismo identificador durante cuatro segundos. `AlarmActivity` solo comprueba ese identificador en `onResume`. Si la comprobación coincide con la confirmación, la pantalla permanece abierta incluso después de que esta desaparezca. Cerrar la actividad al atender, descartar o silenciar esa entrega y comprobar que sigue siendo la alarma que está sonando. [AlarmActivity.kt:47](../../app/src/main/java/com/isiteki/app/reminders/AlarmActivity.kt#L47) · [ReminderNotifier.kt:159](../../app/src/main/java/com/isiteki/app/data/reminders/ReminderNotifier.kt#L159)

3. **MEDIA · Una alarma de hábito ya visible sobrevive al archivo o al cambio de modo.** El observador retira únicamente notificaciones de tareas. Si el hábito ya está sonando, puede seguir en la bandeja tras archivarlo o activar modo prueba. Además, sus botones omiten el modo de origen y el receptor tramita la orden con el contenedor activo. Retirar las alarmas visibles que pierdan vigencia y validar modo e instante de entrega también en los botones. [AppWatchers.kt:24](../../app/src/main/java/com/isiteki/app/AppWatchers.kt#L24) · [AlarmActivity.kt:78](../../app/src/main/java/com/isiteki/app/reminders/AlarmActivity.kt#L78) · [ReminderReceiver.kt:38](../../app/src/main/java/com/isiteki/app/reminders/ReminderReceiver.kt#L38)

4. **MEDIA · Un reinicio nocturno puede hacer perder la primera alarma.** Si el móvil reinicia a las 06:50 y se desbloquea por primera vez a las 07:10, la alarma de las 07:00 se pierde. El receptor espera `BOOT_COMPLETED` y la reprogramación solo agenda instantes futuros. Para cubrir ese intervalo, guardar la próxima alarma en almacenamiento protegido del dispositivo y restaurarla con `LOCKED_BOOT_COMPLETED`. [AndroidManifest.xml:66](../../app/src/main/AndroidManifest.xml#L66) · [RescheduleReminders.kt:87](../../app/src/main/java/com/isiteki/app/domain/usecase/RescheduleReminders.kt#L87) · [Direct Boot en Android](https://developer.android.com/privacy-and-security/direct-boot)

5. **MEDIA · Android 8.0 puede dejar los controles detrás del bloqueo.** La app admite API 26, pero `showWhenLocked` y `turnScreenOn` requieren API 27. En API 26, aplicar `FLAG_SHOW_WHEN_LOCKED` y `FLAG_TURN_SCREEN_ON` al crear `AlarmActivity`. [AndroidManifest.xml:47](../../app/src/main/AndroidManifest.xml#L47) · [AlarmActivity.kt:36](../../app/src/main/java/com/isiteki/app/reminders/AlarmActivity.kt#L36) · [Referencia de Android](https://developer.android.com/reference/android/view/WindowManager.LayoutParams#FLAG_SHOW_WHEN_LOCKED)

6. **BAJA · Hoy oculta qué compromisos sonarán fuerte.** Un hábito o tarea configurado como `ALARMA` sigue mostrando solo `07:00` en Hoy. Aplicar `withAlarmLabel` a ambas filas para mostrar `07:00 · ALARMA`, como pide D-042. [TodayRender.kt:172](../../app/src/main/java/com/isiteki/app/feature/today/TodayRender.kt#L172) · [TodayTasksViewModel.kt:124](../../app/src/main/java/com/isiteki/app/feature/today/TodayTasksViewModel.kt#L124)

**Pruebas.** Ejecuté **133 pruebas JUnit**, todas en verde, sobre las clases ya compiladas. Ejecuté también `MIGRATION_10_11` en SQLite en memoria con filas existentes. Las columnas, índices y claves foráneas coincidieron con `11.json`, y el hábito y la tarea conservaron sus datos con `alarm = 0`. La revisión fue de solo lectura. Quedan sin verificar en móvil el timbre real, la pantalla completa y el `MigrationTest` instrumentado. [Migrations.kt:204](../../app/src/main/java/com/isiteki/app/data/local/Migrations.kt#L204) · [MigrationTest.kt:325](../../app/src/androidTest/java/com/isiteki/app/data/local/MigrationTest.kt#L325)

---

## Correcciones (Claude, 2026-12-12)

| # | Estado | Qué se hizo |
| --- | --- | --- |
| 1 | Corregido | El silenciado de los 3 min se programa puntual (`setExactAndAllowWhileIdle`) si hay «Avisos puntuales», y la notificación sonora lleva además un tope de seguridad de 5 min (`ALARM_HARD_STOP_MINUTES`, `setTimeoutAfter`): si el silenciado se retrasa, la alarma caduca sola. Al callarla se quita el tope y queda en la bandeja con sus botones. «Disparar el siguiente aviso» de DEPURACIÓN también programa el silenciado. |
| 2 | Corregido | La pantalla de alarma comprueba cada segundo, mientras está abierta, que sigue habiendo una **alarma** con ese id (`isAlarmShown`, por el extra de alarma): la confirmación de `HECHO` ya no cuenta, así que se cierra al atenderla desde la bandeja. |
| 3 | Corregido | Los avisos de hábito y de tarea llevan su hora; tras cada reprogramación se retiran los que ya no están en `remindersOn` de su día con esa hora (`liveShownReminders`, con test): hábito registrado o archivado, tarea hecha o movida, día cerrado o modo cambiado. Los botones llevan el modo de datos y el receptor descarta los de otro modo. |
| 4 | **Pendiente** | Arranque directo (`LOCKED_BOOT_COMPLETED` con almacenamiento protegido): queda como O-008. Hoy, tras reiniciar, las alarmas se reprograman al primer desbloqueo. |
| 5 | Corregido | En API 26, `AlarmActivity` pone `FLAG_SHOW_WHEN_LOCKED` y `FLAG_TURN_SCREEN_ON`. |
| 6 | Corregido | Hoy marca `07:00 · ALARMA` en las filas de hábito y de tarea (`withAlarmLabel`). |

Tras las correcciones: 824 tests JVM en verde, `ktlintCheck` y `assembleDebug` sin errores. Sin comprobar en el móvil: el timbre real, la pantalla completa y `MigrationTest` (10 → 11).
