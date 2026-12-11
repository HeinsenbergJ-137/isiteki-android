# Revisión de Codex · Fase 8.1 (2026-12-11)

Modelo `gpt-6.2-sol` (por defecto), esfuerzo medio, solo lectura (`codex exec -s read-only`), sobre `git diff main..0339e32` (enlaces relativos en las auditorías, `MorningReviewScreen.kt` partido, `AppWatchers.kt` y el aviso de optimización de batería). Codex CLI 0.174.0.

---

Encontré un fallo de manejo de errores en `AJUSTAR` y dos referencias documentales que corregir. Revisé `git diff main..HEAD` de `feat/fase8b-observaciones` (`0339e32`) en solo lectura, con `AGENTS.md`, `ARCHITECTURE.md` y D-038 como referencia.

| Severidad | Archivo y línea | Escenario concreto y corrección propuesta |
|---|---|---|
| MEDIA | [SettingsScreen.kt:151](../../app/src/main/java/com/isiteki/app/feature/settings/SettingsScreen.kt#L151) · [fallback:159](../../app/src/main/java/com/isiteki/app/feature/settings/SettingsScreen.kt#L159) | Si Android rechaza la apertura de la lista de batería con `SecurityException`, `AJUSTAR` puede cerrar la app antes de intentar abrir la ficha. Si ambas pantallas carecen de una actividad compatible, el botón queda sin respuesta visible. Manejar `ActivityNotFoundException` y `SecurityException` en ambos intentos, pasar a la ficha si falla el primero y mostrar un aviso en línea si también falla la ficha. [Permisos al abrir actividades](https://developer.android.com/training/permissions/restrict-interactions) · [Ficha de la aplicación](https://developer.android.com/reference/android/provider/Settings#ACTION_APPLICATION_DETAILS_SETTINGS). |
| BAJA | [codex-fase8-review-2026-12-09.md:12](../../docs/audit/codex-fase8-review-2026-12-09.md#L12) | El enlace a `AppContainer.kt#L276` pierde su ancla tras la extracción. En `HEAD` el archivo termina en la línea 264. Usar un enlace permanente a `AppContainer.kt#L276` en `0d01690`, donde comprobé que esa línea contiene el `collectLatest` citado por la auditoría. |
| BAJA | [AGENTS.md:146](../../AGENTS.md#L146) | El estado de la Fase 8.1 da por disponible `docs/audit/codex-fase8b-review-2026-12-11.md`, pero el archivo todavía no existe en `HEAD`. Marcar la revisión como pendiente de incorporar hasta que el informe esté en la rama. |

**Verificado sin hallazgos**

- El editor de revisión conserva el orden, los textos y las acciones de ánimo, misiones, sueño y nota. Los vigilantes conservan el `appScope`, `collectLatest` y la cancelación al cambiar de modo.
- `BatteryOptimization` mantiene Android fuera del dominio. El aviso está en Ajustes > Avisos, en mono y entre corchetes. `LifecycleResumeEffect` relee batería y avisos puntuales en `ON_RESUME`. Los tests del ViewModel cubren el estado inicial y ambos sentidos del cambio de batería. [Ciclo de vida en Compose](https://developer.android.com/topic/libraries/architecture/lifecycle).
- Comprobé los 154 enlaces convertidos contra `main` y `HEAD`. Aparte del ancla señalada, los destinos ausentes o fuera de rango ya estaban así en `main`. `git diff --check` pasó.

La revisión fue estática. No modifiqué archivos ni ejecuté Gradle o pruebas en el móvil.
---

## Resolución (Claude, 2026-12-11)

| Hallazgo | Resolución | Test |
|---|---|---|
| **MEDIA** · `AJUSTAR` se cierra con `SecurityException` y no responde si tampoco abre la ficha | Corregido en `8433e9a`. `openFirstAvailable` (`SettingsSystemScreens.kt`) prueba cada pantalla en orden y trata `ActivityNotFoundException` y `SecurityException` como intento fallido. Batería y «Avisos puntuales» prueban su pantalla y después la ficha de la app. Si no se abre ninguna, `SettingsViewModel.onSystemSettingsUnavailable` muestra `No se pudieron abrir los ajustes.` en la ventana de sistema. | `SettingsSystemScreensTest` (3 casos) y `SettingsRemindersTest`: `si no se abre ninguna pantalla del sistema se avisa` |
| **BAJA** · el ancla `AppContainer.kt#L276` de la auditoría de la Fase 8 queda fuera del archivo tras sacar los vigilantes | Corregido: enlace permanente al commit `0d01690`, donde esa línea es el `collectLatest` citado. | Sin test automático para el ancla. `DocsLinksTest` comprueba que ningún enlace de `docs/audit` vuelve a una ruta absoluta local. |
| **BAJA** · `AGENTS.md` cita este informe antes de que exista | Resuelto al añadir este archivo en la misma rama. | No aplica (documento) |
