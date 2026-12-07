# Solicitud de auditoría a Codex · Fase 2 · Bloque 1 (Hitos 1-3)

**Modelo recomendado** (según `AGENTS.md`): nivel **más capaz**, esfuerzo **alto** (cambia `domain/rules`).
**Rama**: `feat/fase2-v01`. **Diff a revisar**: `git diff 73cfa6c..HEAD` (commits `746472e`, `45f8243`, `8aac436`).

## Contexto

Eres el partner técnico y de producto de Isiteki (lee `AGENTS.md`). Auditaste `docs/plans/fase2-bloque1.md` y el equipo aprobó tus 5 observaciones con las decisiones D-001 a D-009 de `docs/DECISIONS.md`. Claude las ha implementado en 3 commits:

1. `feat(domain)`: reglas puras en `app/src/main/java/com/isiteki/app/domain/rules/` (`XpRules.kt`, `ScheduleRules.kt`, `ReviewRules.kt`, `OnboardingRules.kt`, `Progress.kt`, `Ids.kt`) y tests en `app/src/test/.../domain/rules/` (sobre todo `CodexEdgeCasesTest.kt`).
2. `feat(data)`: Room v2 (`data/local/Entities.kt`, `Daos.kt`, `IsitekiDatabase.kt`), repositorios (`data/repository/RoomRepositories.kt`, interfaces en `domain/repository/Repositories.kt`), `data/time/SystemDateProvider.kt`, `AppContainer` en `IsitekiApp.kt`; tests con base en memoria y rollback (`app/src/test/.../data/`).
3. `feat(ui)`: onboarding de 1 pantalla, Hoy, revisión matutina (`ui/screens/...`), ViewModels y `ViewModelTest.kt`.

## Qué pedimos

Revisión **solo lectura** (no modifiques archivos). Responde en español, en Markdown, con:

1. **Verificación de tus 5 observaciones**: para cada una, ¿quedó bien resuelta? (Sí / Parcial / No) con la evidencia (archivo y línea).
   - Obs. 1: campos de sync en Room (UUID en cliente, `local_date`, `updated_at`, `server_revision` nullable, `sync_status`) y contrato offline-first documentado en D-001, sin cliente de red.
   - Obs. 2: programación versionada por `effective_from`; archivar o editar no reescribe el pasado; registrar ayer un hábito archivado hoy si la revisión sigue abierta.
   - Obs. 3: ventana de 2 días calendario; fecha objetivo fijada al abrir la revisión; revalidación dentro de una transacción atómica; estado EXPIRADA si la pantalla queda abierta de domingo a martes.
   - Obs. 4: escudo imputado a la semana del día fallado; días abiertos con ≥ 1 registro cuentan ya y se recalculan al desmarcar; días abiertos sin registros son pendientes.
   - Obs. 5: sin XP por la revisión; XP 20/15/15; onboarding de 1 pantalla < 30 s; revisión en 1 pantalla con corrección + sueño + momento.
2. **Bugs** de fechas, zona horaria, medianoche, concurrencia (toques rápidos, transacciones, flujos de Room) o de lógica de racha/escudo. Para cada uno: severidad (**alta / media / baja**), archivo:línea, escenario concreto que lo dispara y arreglo propuesto.
3. **Objetivo de sesiones < 30 s**: ¿el flujo diario (abrir → marcar en Hoy → revisión matutina) lo cumple? Fricciones concretas.
4. **Tests que faltan** para los casos límite.

Sé concreto y breve. Prioriza hallazgos reales sobre estilo. No propongas implementar ideas del buzón (`docs/IDEAS_INBOX.md`).
