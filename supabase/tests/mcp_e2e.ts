// Prueba de punta a punta del servidor MCP desplegado (O-011): las 5 herramientas, la clave de
// idempotencia, el aislamiento entre dos cuentas y que un enlace anulado o rotado ya no entra.
// Solo funciona contra la función desplegada; no toca nada más que tareas con el prefijo "[e2e]",
// que borra al terminar.
//
// Preparación (dos cuentas de prueba en dos móviles o una tras otra en el mismo):
//   1. En la cuenta A: Ajustes > CUENTA > Asistente > CREAR ENLACE y copiar el enlace (A_OLD).
//   2. Volver a CREAR ENLACE en A (rota el enlace): copiar el nuevo (A). A_OLD queda anulado.
//   3. En la cuenta B: CREAR ENLACE y copiar el enlace (B).
//
// Ejecución (PowerShell):
//   $env:MCP_URL_A = "https://<ref>.supabase.co/functions/v1/mcp?key=isk_..."
//   $env:MCP_URL_B = "https://<ref>.supabase.co/functions/v1/mcp?key=isk_..."
//   $env:MCP_URL_A_OLD = "https://<ref>.supabase.co/functions/v1/mcp?key=isk_..."   # opcional
//   deno run --allow-net --allow-env supabase/tests/mcp_e2e.ts
// Debe terminar con "MCP E2E OK".
//
// Anulación: en A, tocar ANULAR y repetir con `$env:MCP_EXPECT_REVOKED = "1"`: solo comprueba que el
// enlace A da 401 y termina con "MCP E2E ANULADO OK".
//
// Registros (O-015, hallazgo 9): el secreto viaja en la URL. Tras ejecutar esto con enlaces
// desechables, abrir en el panel de Supabase Logs > Edge Functions (y Logs > API Gateway), buscar las
// peticiones a /functions/v1/mcp y comprobar si la URL guardada incluye `key=isk_...`. Si aparece, el
// riesgo queda como lo acepta D-045 (solo el equipo del proyecto ve los registros) y basta con ANULAR
// los enlaces usados en la prueba; anotar el resultado en docs/OBSERVACIONES.md.

const urlA = Deno.env.get("MCP_URL_A");
const urlB = Deno.env.get("MCP_URL_B");
const urlAOld = Deno.env.get("MCP_URL_A_OLD");
const expectRevoked = Deno.env.get("MCP_EXPECT_REVOKED") === "1";

let nextId = 1;

function check(condition: unknown, message: string): asserts condition {
  if (!condition) throw new Error(`FALLO: ${message}`);
}

async function post(url: string, body: unknown): Promise<Response> {
  return await fetch(url, {
    method: "POST",
    headers: {
      "content-type": "application/json",
      accept: "application/json, text/event-stream",
      "mcp-protocol-version": "2025-06-18",
    },
    body: JSON.stringify(body),
  });
}

async function rpc(url: string, method: string, params: unknown = {}) {
  const res = await post(url, { jsonrpc: "2.0", id: nextId++, method, params });
  check(res.ok, `${method} respondió ${res.status}: ${await res.clone().text()}`);
  const json = await res.json();
  check(!json.error, `${method} dio error: ${JSON.stringify(json.error)}`);
  return json.result;
}

type ToolResult = { isError: boolean; text: string; data: Record<string, unknown> | null };

async function tool(url: string, name: string, args: Record<string, unknown> = {}): Promise<ToolResult> {
  const result = await rpc(url, "tools/call", { name, arguments: args });
  const text = result.content?.[0]?.text ?? "";
  let data: Record<string, unknown> | null = null;
  try {
    data = JSON.parse(text);
  } catch {
    data = null;
  }
  return { isError: Boolean(result.isError), text, data };
}

async function status(url: string): Promise<number> {
  const res = await post(url, { jsonrpc: "2.0", id: nextId++, method: "tools/list", params: {} });
  await res.body?.cancel();
  return res.status;
}

function withKey(url: string, key: string): string {
  const u = new URL(url);
  u.searchParams.set("key", key);
  return u.toString();
}

type View = { id: string; title: string; status: string; due_date: string | null; due_time: string | null; alarm: boolean };

async function listAll(url: string): Promise<{ today: string; tasks: View[] }> {
  const r = await tool(url, "list_tasks", { view: "all" });
  check(!r.isError && r.data, `list_tasks: ${r.text}`);
  return r.data as unknown as { today: string; tasks: View[] };
}

function addDays(day: string, n: number): string {
  const d = new Date(`${day}T00:00:00Z`);
  d.setUTCDate(d.getUTCDate() + n);
  return d.toISOString().slice(0, 10);
}

async function main() {
  check(urlA, "falta MCP_URL_A");

  if (expectRevoked) {
    check((await status(urlA)) === 401, "el enlace anulado sigue entrando");
    console.log("MCP E2E ANULADO OK");
    return;
  }
  check(urlB, "falta MCP_URL_B");

  // Enlaces que no valen.
  check((await status(withKey(urlA, "isk_" + "0".repeat(64)))) === 401, "un secreto inventado entra");
  check((await status(withKey(urlA, "nada"))) === 401, "un secreto mal formado entra");
  const get = await fetch(urlA, { method: "GET" });
  await get.body?.cancel();
  check(get.status === 405, `GET dio ${get.status}`);
  if (urlAOld) check((await status(urlAOld)) === 401, "el enlace rotado (A_OLD) sigue entrando");

  // Las 5 herramientas están.
  await rpc(urlA, "initialize", {
    protocolVersion: "2025-06-18",
    capabilities: {},
    clientInfo: { name: "isiteki-e2e", version: "1" },
  });
  const tools = (await rpc(urlA, "tools/list")).tools.map((t: { name: string }) => t.name).sort();
  check(
    JSON.stringify(tools) === JSON.stringify(["add_task", "complete_task", "delete_task", "list_tasks", "update_task"]),
    `herramientas: ${tools}`,
  );

  const { today } = await listAll(urlA);
  const tomorrow = addDays(today, 1);
  const key = `e2e-${crypto.randomUUID()}`;

  // add_task con clave; el reintento no duplica.
  const added = await tool(urlA, "add_task", { title: "[e2e] Llamar al banco", due_date: tomorrow, due_time: "09:30", alarm: true, request_id: key });
  check(!added.isError, `add_task: ${added.text}`);
  const task = (added.data!.created as View);
  check(task.alarm && task.due_time === "09:30" && task.status === "scheduled", `alta: ${added.text}`);
  const replay = await tool(urlA, "add_task", { title: "[e2e] Llamar al banco", due_date: tomorrow, due_time: "09:30", alarm: true, request_id: key });
  check(!replay.isError && (replay.data!.already_created as View).id === task.id, `reintento: ${replay.text}`);
  const copies = (await listAll(urlA)).tasks.filter((t) => t.title === "[e2e] Llamar al banco");
  check(copies.length === 1, `el reintento duplicó: ${copies.length}`);

  // Reglas: pasado, hora sin fecha, título vacío o largo.
  for (const bad of [
    { title: "[e2e] Ayer", due_date: addDays(today, -1) },
    { title: "[e2e] Sin fecha", due_time: "10:00" },
    { title: "   " },
    { title: "[e2e] " + "x".repeat(80) },
    { title: "[e2e] Clave", request_id: "con espacio" },
  ]) {
    const r = await tool(urlA, "add_task", bad);
    check(r.isError, `aceptó ${JSON.stringify(bad)}`);
  }

  // Aislamiento: B no ve ni toca la tarea de A.
  check(!(await listAll(urlB)).tasks.some((t) => t.id === task.id), "B ve la tarea de A");
  for (const name of ["update_task", "complete_task", "delete_task"]) {
    const r = await tool(urlB, name, name === "update_task" ? { id: task.id, title: "[e2e] Robada" } : { id: task.id });
    check(r.isError, `B usó ${name} sobre la tarea de A`);
  }

  // update_task: al inbox (quita la hora y la alarma) y otra vez programada.
  const toInbox = await tool(urlA, "update_task", { id: task.id, due_date: null });
  const inbox = toInbox.data?.updated as View;
  check(!toInbox.isError && inbox.status === "inbox" && inbox.due_time === null && !inbox.alarm, `al inbox: ${toInbox.text}`);
  const moved = await tool(urlA, "update_task", { id: task.id, title: "[e2e] Llamar al banco hoy", due_date: today });
  check(!moved.isError && (moved.data!.updated as View).due_date === today, `programar: ${moved.text}`);

  // complete_task: aparece en done_today; repetir no falla.
  const done = await tool(urlA, "complete_task", { id: task.id });
  check(!done.isError && (done.data!.done as View).status === "done", `completar: ${done.text}`);
  const doneAgain = await tool(urlA, "complete_task", { id: task.id });
  check(!doneAgain.isError && doneAgain.data!.already_done, `completar dos veces: ${doneAgain.text}`);
  const doneToday = await tool(urlA, "list_tasks", { view: "done_today" });
  check(((doneToday.data!.tasks as View[]).some((t) => t.id === task.id)), "no sale en done_today");
  const changeDone = await tool(urlA, "update_task", { id: task.id, title: "[e2e] Otra" });
  check(changeDone.isError, "se cambió una tarea hecha");

  // delete_task: borra la hecha y otra abierta; después ya no se encuentran.
  const extra = await tool(urlA, "add_task", { title: "[e2e] Para borrar" });
  const extraId = (extra.data!.created as View).id;
  for (const id of [task.id, extraId]) {
    const del = await tool(urlA, "delete_task", { id });
    check(!del.isError, `borrar: ${del.text}`);
  }
  check(!(await listAll(urlA)).tasks.some((t) => t.id === extraId), "la borrada sigue en la lista");
  check((await tool(urlA, "delete_task", { id: extraId })).isError, "se borró dos veces");

  console.log("MCP E2E OK");
}

try {
  await main();
} catch (e) {
  console.error(e instanceof Error ? e.message : e);
  Deno.exit(1);
}
