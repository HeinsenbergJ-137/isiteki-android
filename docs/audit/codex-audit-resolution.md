# Resolución de la auditoría de Codex · Fase 2 · Bloque 1

- **Auditoría**: `docs/audit/codex-audit-result.md` (salida literal de Codex; solicitud en `codex-audit-request.md`).
- **Ejecución**: `codex exec -m gpt-6.2-astra -c model_reasoning_effort="high" -s read-only` (codex-cli 0.174.0), 2026-12-07, rango `73cfa6c..8aac436`. La CLI aceptó el modelo; respuesta en ~3 min.
- **Veredicto de Codex**: Obs. 1, 2 y 4 → **Sí**; Obs. 3 y 5 → **Parcial**.

## Hallazgos y arreglos

| Sev. | Hallazgo | Arreglo | Test |
| --- | --- | --- | --- |
| Alta | Un toque a las 00:00:05, antes del refresco de 30 s, escribía en **ayer** con la fecha de la pantalla | `TodayViewModel.toggle` lee el reloj **al tocar**; si no coincide con el día mostrado, descarta el toque, refresca la lista y avisa «NUEVO DÍA». El toque real de las 23:59:59 que termina tras medianoche sigue siendo válido (ventana de 2 días) | `ViewModelTest`: «toque a las 00 00 05…» |
| Alta | La revisión comparaba la selección con la base de datos **actual** y podía borrar una marca llegada después de abrir el formulario | `ReviewDraft` lleva lo que el usuario **vio** (`initiallyDoneHabitIds`); el repositorio aplica solo las correcciones explícitas (`reviewCorrections`) | `RepositoryTest`: «una marca que llega después…» |
| Media | Volver atrás de zona horaria reabría un día ya revisado | `isDayOpen`: el cierre persistido manda (`date !in reviewedDates && enVentana`) | `CodexEdgeCasesTest`, `RepositoryTest`: «volver atrás de zona horaria…» |
| Media | Restaurar la revisión tras matar el proceso recalculaba el objetivo (lunes en vez de domingo) | La fecha objetivo viaja en la ruta `review/{date}` y en `SavedStateHandle`; se revalida al restaurar → EXPIRADA | `ViewModelTest`: «restaurar el martes…» |
| Media | Un registro de un hábito archivado ese mismo día desaparecía del editor | El editor muestra programados ∪ con registro activo; el repositorio permite retirar un registro activo aunque ya no esté programado (las altas siguen exigiendo programación) | `RepositoryTest` y `ViewModelTest`: «…archivado ese mismo día» |
| Baja | Doble toque en CONFIRMAR antes de publicar SAVING | Guarda síncrona sobre `outcome` antes de lanzar la corrutina | `ViewModelTest`: «doble toque en confirmar…» |

## Objetivo < 30 s

Codex lo ve plausible en el recorrido mínimo (3 toques) y señala dos fricciones: con 5 misiones el botón de confirmar quedaba debajo de todo, y en el alta había que pasar las 7 plantillas para llegar a INICIAR. **Arreglo**: los botones INICIAR SISTEMA y CONFIRMAR REVISIÓN quedan **fijos abajo**, siempre visibles. Queda pendiente **cronometrarlo en el HONOR 400**.

## Pendiente (no bloqueante)

- **Tests con Room real en memoria** (atomicidad con SQLite de verdad, dos confirmaciones concurrentes): requieren test instrumentado o Robolectric. Hoy la atomicidad se prueba con una base en memoria con rollback, y en producción la garantiza `withTransaction`.
- **Toques rápidos con emisiones retrasadas de Room**: hay una guarda por hábito en vuelo; falta un test con `StandardTestDispatcher` que intercale emisiones.
- **Borrador de la revisión tras matar el proceso**: se conserva la fecha objetivo, no las marcas sin guardar (se recargan desde la base de datos).
