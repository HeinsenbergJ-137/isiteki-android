# Reporte de sesión · Fase 2 (Bloques 1 y 2)

**Fecha**: 2026-12-07 · **Rama**: `feat/fase2-v01` (sin push) · **Autor**: Claude (Opus 5.5), en modo autónomo.

## 1. Commits creados

| Hito | Commit | Mensaje |
| --- | --- | --- |
| 1 | `746472e` | `feat(domain): apply codex audit rules and edge case tests` |
| 2 | `45f8243` | `feat(data): add versioned schedules, atomic review transactions and repositories` |
| 3 | `8aac436` | `feat(ui): implement 1-screen onboarding, Hoy screen and atomic morning review` |
| 4 | `cf342d0` | `fix: address codex audit findings on phase 2 block 1` |
| 5 | `0449166` | `feat(ui): implement Mes habit grid with sleep graph and live Personaje stats` |

Cada hito se verificó con `testDebugUnitTest assembleDebug` en verde **antes** de su commit.

## 2. Resultado de `./gradlew testDebugUnitTest assembleDebug`

Ejecución final tras `clean`, con `JAVA_HOME` = JBR de Android Studio (ver nota):

```
BUILD SUCCESSFUL in 2s
45 actionable tasks: 17 executed, 28 from cache
```

- **89 tests, 0 fallos, 0 errores, 0 omitidos**: `XpRulesTest` 20 · `CodexEdgeCasesTest` 16 · `ScheduleAndReviewRulesTest` 18 · `MonthRulesTest` 5 · `RepositoryTest` 17 · `ViewModelTest` 11 · `MonthCharacterViewModelTest` 2.
- Sin warnings del compilador de Kotlin ni de KSP/Room (también comprobado con `--rerun-tasks` en el Hito 3).
- APK: `app/build/outputs/apk/debug/app-debug.apk` (≈ 15,8 MB).

> **Nota de entorno**: el `java` del PATH es 1.8 y Gradle exige 17+. Antes de compilar: `$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"` (queda documentado en `AGENTS.md`).

## 3. Feedback de Codex

Codex **sí respondió** (no hizo falta el Plan B). Se lanzó en modo no interactivo y solo lectura con el modelo más capaz y esfuerzo alto: `codex exec -m gpt-6.2-astra -c model_reasoning_effort="high" -s read-only`.

- **Verificación de sus 5 observaciones**: Obs. 1 (sync), 2 (programación) y 4 (escudo) → **Sí**; Obs. 3 (ventana) y 5 (XP / < 30 s) → **Parcial**.
- **Bugs encontrados**: 2 de severidad alta (un toque justo después de medianoche escribía en ayer; la revisión podía borrar una marca llegada tras abrirla), 3 media (cambio de zona reabría un día revisado; restaurar la revisión cambiaba su fecha; un registro de un hábito archivado ese día desaparecía del editor) y 1 baja (doble toque en confirmar).
- **Todos corregidos** en `cf342d0`, con un test por caso y la decisión D-010. Además, para el objetivo de < 30 s, los botones INICIAR y CONFIRMAR quedan fijos abajo.
- Documentos: `docs/audit/codex-audit-request.md` (solicitud), `codex-audit-result.md` (respuesta literal) y `codex-audit-resolution.md` (hallazgo → arreglo → test).
- **Pendiente no bloqueante** que señaló Codex: tests con Room real en memoria (requieren test instrumentado o Robolectric), un test de toques con emisiones retrasadas, y cronometrar los < 30 s en el móvil.

## 4. Decisiones tomadas en tu ausencia (revísalas)

- D-001 a D-010 registradas en `docs/DECISIONS.md`. Las ideas 2 y 5 del buzón pasan a **APROBADA** (las pediste para el Bloque 2).
- La **revisión matutina se permite también en días sin hábitos programados** (para registrar sueño y momento), salvo antes del alta.
- **Sueño**: la revisión del día D guarda la noche de D a D+1 y el Mes la dibuja en **D+1**, el día al que afecta.
- **Onboarding**: máximo 5 hábitos, sin plantillas preseleccionadas; el hábito propio es No negociable por defecto (se puede cambiar el tipo con 1 toque).
- Base de datos v2 con **migración destructiva** hasta el primer APK firmado: la build de la Fase 1 instalada perderá sus datos de prueba.
- **No implementado** (fuera del alcance pedido): notificación de la revisión a la hora elegida (la hora ya se guarda en el perfil), animación del personaje y pantalla para editar o archivar hábitos (el dominio y el repositorio ya lo soportan).

## 5. Checklist para probar en el HONOR 400 por USB

1. **Prepara el móvil**: Ajustes → Acerca del teléfono → toca 7 veces «Número de compilación»; luego Ajustes → Sistema → Opciones de desarrollador → activa **Depuración USB** (y, en HONOR, también «Permitir depuración ADB solo en modo carga» si aparece). Conecta el cable, elige el modo **Transferencia de archivos** y acepta la huella RSA.
2. **Comprueba la conexión** en PowerShell, desde `C:\Users\LENOVO\isiteki`: `& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" devices` → debe salir el dispositivo como `device` (no `unauthorized`).
3. **Compila e instala**: `$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"; git switch feat/fase2-v01; .\gradlew.bat installDebug`. Si tenías la build de la Fase 1, la base de datos se recrea (migración destructiva).
4. **Recorre el flujo diario y cronométralo (< 30 s)**: onboarding (nombre, hora, 1 hábito, 1-2 plantillas, INICIAR) → en **Hoy** marca y desmarca (vibración, XP, nivel y racha cambian al momento) → **Mes** (cuadrícula, día de hoy seleccionado) → **Personaje** (nivel y 4 atributos).
5. **Prueba los casos límite cambiando la fecha** (Ajustes → Sistema → Fecha y hora → desactiva la automática): adelanta 1 día → aparece «REVISIÓN DE AYER» → corrige, elige horas de sueño, escribe un momento y confirma; luego, con la revisión de otro día abierta, adelanta 2 días y vuelve a la app → debe mostrar **REVISIÓN EXPIRADA** sin guardar nada. Al terminar, reactiva la fecha automática.
