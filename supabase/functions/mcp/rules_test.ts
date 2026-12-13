// Tests de las reglas del servidor MCP (D-045). Uso: `deno test supabase/functions/mcp/rules_test.ts`.
import { assertEquals } from "jsr:@std/assert@1";
import { isRequestKey, localDate, normalizeTitle, replayOf, requestFingerprint, sortTasks, statusOf, type Task, validate, view } from "./rules.ts";

function task(values: Partial<Task>): Task {
  return {
    id: "t",
    title: "Tarea",
    created_on: "2026-12-12",
    due_date: null,
    due_time: null,
    completed_on: null,
    completed_at: null,
    alarm: false,
    is_deleted: false,
    created_at: 0,
    updated_at: 0,
    revision: 1,
    ...values,
  };
}

Deno.test("el estado sale de la fecha y de si está hecha", () => {
  assertEquals(statusOf(task({}), "2026-12-12"), "inbox");
  assertEquals(statusOf(task({ due_date: "2026-12-11" }), "2026-12-12"), "overdue");
  assertEquals(statusOf(task({ due_date: "2026-12-12" }), "2026-12-12"), "scheduled");
  assertEquals(statusOf(task({ due_date: "2026-12-11", completed_on: "2026-12-12" }), "2026-12-12"), "done");
});

Deno.test("hoy es el día local del usuario, no el de UTC", () => {
  const now = new Date("2026-12-12T23:30:00Z");
  assertEquals(localDate(now, "UTC"), "2026-12-12");
  assertEquals(localDate(now, "Europe/Madrid"), "2026-12-13");
  assertEquals(localDate(now, "America/Mexico_City"), "2026-12-12");
});

Deno.test("el título queda en una línea y vacío es null", () => {
  assertEquals(normalizeTitle("  Llamar\n al   banco "), "Llamar al banco");
  assertEquals(normalizeTitle(" \n\t "), null);
});

Deno.test("validar como validateTask del móvil", () => {
  const today = "2026-12-12";
  assertEquals(validate("Ok", null, null, today), []);
  assertEquals(validate("Ok", "2026-12-12", "09:30", today), []);
  assertEquals(validate(null, null, null, today), ["El título está vacío."]);
  assertEquals(validate("x".repeat(81), null, null, today), ["El título tiene más de 80 caracteres."]);
  // 80 emojis simples o compuestos caben (80 grafemas, menos de 640 puntos de código).
  assertEquals(validate("😀".repeat(80), null, null, today), []);
  assertEquals(validate("👨‍👩‍👧".repeat(80), null, null, today), []);
  assertEquals(validate("Ok", "2026-02-30", null, today), ["La fecha debe ser AAAA-MM-DD."]);
  assertEquals(validate("Ok", "2026-12-11", null, today), ["La fecha ya pasó."]);
  // Una atrasada puede conservar su fecha al cambiar otra cosa.
  assertEquals(validate("Ok", "2026-12-11", null, today, "2026-12-11"), []);
  assertEquals(validate("Ok", "2026-12-12", "24:00", today), ["La hora debe ser HH:mm (24 h)."]);
  assertEquals(validate("Ok", null, "09:00", today), ["Una hora necesita fecha."]);
});

Deno.test("la vista recorta los segundos de la hora", () => {
  const v = view(task({ due_date: "2026-12-12", due_time: "09:30:00" }), "2026-12-12");
  assertEquals(v.due_time, "09:30");
  assertEquals(v.status, "scheduled");
});

Deno.test("orden como el móvil: por fecha y agenda, luego el inbox con lo último arriba", () => {
  const sorted = sortTasks([
    task({ id: "inbox-viejo", created_at: 1 }),
    task({ id: "inbox-nuevo", created_at: 2 }),
    task({ id: "manana", due_date: "2026-12-13" }),
    task({ id: "hoy-sin-hora", due_date: "2026-12-12", created_at: 0 }),
    task({ id: "hoy-tarde", due_date: "2026-12-12", due_time: "18:00:00" }),
    task({ id: "hoy-pronto-nueva", due_date: "2026-12-12", due_time: "08:00:00", created_at: 9 }),
    task({ id: "hoy-pronto-vieja", due_date: "2026-12-12", due_time: "08:00:00", created_at: 3 }),
  ]);
  assertEquals(sorted.map((t) => t.id), [
    "hoy-pronto-vieja",
    "hoy-pronto-nueva",
    "hoy-tarde",
    "hoy-sin-hora",
    "manana",
    "inbox-nuevo",
    "inbox-viejo",
  ]);
});

Deno.test("hechas hoy: solo orden de agenda, sin mirar la fecha", () => {
  const sorted = sortTasks([
    task({ id: "ayer-tarde", due_date: "2026-12-11", due_time: "20:00:00", completed_on: "2026-12-12" }),
    task({ id: "hoy-pronto", due_date: "2026-12-12", due_time: "07:00:00", completed_on: "2026-12-12" }),
    task({ id: "sin-hora", completed_on: "2026-12-12" }),
  ], true);
  assertEquals(sorted.map((t) => t.id), ["hoy-pronto", "ayer-tarde", "sin-hora"]);
});

Deno.test("la clave de idempotencia es corta y sin espacios", () => {
  assertEquals(isRequestKey("alta-2026-12-13:1"), true);
  assertEquals(isRequestKey("a".repeat(100)), true);
  assertEquals(isRequestKey("a".repeat(101)), false);
  assertEquals(isRequestKey(""), false);
  assertEquals(isRequestKey("con espacio"), false);
});

Deno.test("la huella de un alta cambia con el título, la fecha, la hora o la alarma", () => {
  const base = requestFingerprint("Banco", "2026-12-14", "09:30", true);
  assertEquals(base, requestFingerprint("Banco", "2026-12-14", "09:30", true));
  for (const other of [
    requestFingerprint("Banco 2", "2026-12-14", "09:30", true),
    requestFingerprint("Banco", "2026-12-15", "09:30", true),
    requestFingerprint("Banco", "2026-12-14", "10:00", true),
    requestFingerprint("Banco", "2026-12-14", "09:30", false),
  ]) assertEquals(other === base, false);
  // Sin hora no hay alarma: pedirla o no es la misma alta.
  assertEquals(requestFingerprint("Banco", null, null, true), requestFingerprint("Banco", null, null, false));
});

Deno.test("una clave repetida se reconoce, se rechaza con otra petición y avisa si se borró", () => {
  const fp = requestFingerprint("Banco", "2026-12-12", null, false);
  // Un reintento pasada la medianoche: la fecha ya pasó, pero es la misma alta.
  const live = task({ id: "a", title: "Banco", due_date: "2026-12-12" });
  assertEquals(replayOf(null, fp), { kind: "none" });
  assertEquals(replayOf({ fingerprint: fp, task: live }, fp), { kind: "replayed", task: live });
  assertEquals(replayOf({ fingerprint: "otra", task: live }, fp), { kind: "mismatch" });
  const gone = task({ id: "a", is_deleted: true });
  assertEquals(replayOf({ fingerprint: fp, task: gone }, fp), { kind: "deleted", task: gone });
  assertEquals(replayOf({ fingerprint: fp, task: null }, fp), { kind: "none" });
});
