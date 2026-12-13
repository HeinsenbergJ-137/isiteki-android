# Supabase de Isiteki (D-044, D-045)

## Desplegar

1. Crear el proyecto y copiar su URL y su clave publicable en `supabase.properties` (raíz, fuera de Git).
2. Aplicar las migraciones en orden (`supabase db push` o pegarlas en el editor SQL):
   `20261212120000_tasks.sql`, `20261212130000_mcp_tokens.sql`, `20261213100000_mcp_add_task.sql`.
3. Desplegar la función: `supabase functions deploy mcp` (`config.toml` ya quita la comprobación de JWT).
4. Auth: correo con código (plantilla con `{{ .Token }}`) y SMTP propio (O-012).

## Probar

| Prueba | Cómo | Debe terminar con |
| --- | --- | --- |
| RLS de tareas | `tests/rls_tasks_test.sql` en el editor SQL | `RLS OK` |
| Enlace del asistente | `tests/mcp_tokens_test.sql` | `MCP OK` |
| Altas del asistente (tope de 200 y clave) | `tests/mcp_add_task_test.sql` | `ALTAS OK` |
| Reglas del servidor | `deno test supabase/functions/mcp/` | todos en verde |
| Punta a punta, con dos cuentas | `deno run --allow-net --allow-env supabase/tests/mcp_e2e.ts` (cabecera del archivo) | `MCP E2E OK` y, tras ANULAR, `MCP E2E ANULADO OK` |

Las pruebas SQL corren en una transacción que se deshace: no dejan datos.

## Registros y el secreto en la URL (O-015, hallazgo 9)

Los conectores de Claude no admiten cabeceras propias, así que el secreto va en `?key=`. Después de la prueba de punta a punta con enlaces desechables, mirar en el panel Logs > Edge Functions y Logs > API Gateway si la URL guardada incluye `key=isk_…`. Solo el equipo del proyecto ve los registros (riesgo aceptado en D-045); tocar ANULAR en los enlaces usados en la prueba.
