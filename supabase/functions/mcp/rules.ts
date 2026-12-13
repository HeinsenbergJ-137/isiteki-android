// Reglas de las tareas para el servidor MCP (D-045): las mismas que `TaskRules.kt` del móvil (D-041).
// Funciones puras, sin red ni base.

export const TITLE_MAX = 80;
export const OPEN_MAX = 200;
/** Límite de la tabla (`char_length`, en puntos de código): nunca lo alcanzan 80 grafemas normales. */
export const STORED_MAX = 640;

export type Task = {
  id: string;
  title: string;
  created_on: string;
  due_date: string | null;
  due_time: string | null;
  completed_on: string | null;
  completed_at: number | null;
  alarm: boolean;
  is_deleted: boolean;
  created_at: number;
  updated_at: number;
  revision: number;
};

export type Status = "inbox" | "scheduled" | "overdue" | "done";

/** Estado derivado, como `taskStatus`. */
export function statusOf(task: Task, today: string): Status {
  if (task.completed_on) return "done";
  if (!task.due_date) return "inbox";
  return task.due_date < today ? "overdue" : "scheduled";
}

/** Día local `YYYY-MM-DD` de [now] en la zona [timeZone] del usuario. */
export function localDate(now: Date, timeZone: string): string {
  const parts = new Intl.DateTimeFormat("en-CA", { timeZone, year: "numeric", month: "2-digit", day: "2-digit" }).formatToParts(now);
  const get = (type: string) => parts.find((p) => p.type === type)?.value ?? "";
  return `${get("year")}-${get("month")}-${get("day")}`;
}

/** Número de grafemas, como cuenta el móvil. */
export function graphemes(text: string): number {
  return [...new Intl.Segmenter("es", { granularity: "grapheme" }).segment(text)].length;
}

/** Título en una línea y sin espacios de sobra; `null` si queda vacío. */
export function normalizeTitle(raw: string): string | null {
  const line = raw.replace(/\s+/g, " ").trim();
  return line.length === 0 ? null : line;
}

const DATE = /^\d{4}-\d{2}-\d{2}$/;
const TIME = /^([01]\d|2[0-3]):[0-5]\d$/;

export function isDate(value: string): boolean {
  if (!DATE.test(value)) return false;
  const d = new Date(`${value}T00:00:00Z`);
  return !Number.isNaN(d.getTime()) && d.toISOString().slice(0, 10) === value;
}

export function isTime(value: string): boolean {
  return TIME.test(value);
}

const REQUEST_KEY = /^[A-Za-z0-9_.:-]{1,100}$/;
export const REQUEST_KEY_ERROR = "request_id: de 1 a 100 letras, números, '-', '_', '.' o ':'.";

/** Clave de idempotencia de un alta (`mcp_task_requests.request_key`). */
export function isRequestKey(value: string): boolean {
  return REQUEST_KEY.test(value);
}

/**
 * Valida una tarea como `validateTask`: título de 1 a 80, fecha válida y no pasada (salvo la que ya
 * tenía), hora `HH:mm` solo con fecha, alarma solo con hora. Devuelve los errores en español.
 */
export function validate(
  title: string | null,
  dueDate: string | null,
  dueTime: string | null,
  today: string,
  previousDate: string | null = null,
): string[] {
  const errors: string[] = [];
  if (title === null) errors.push("El título está vacío.");
  else if (graphemes(title) > TITLE_MAX || [...title].length > STORED_MAX) {
    errors.push(`El título tiene más de ${TITLE_MAX} caracteres.`);
  }
  if (dueDate !== null && !isDate(dueDate)) errors.push("La fecha debe ser AAAA-MM-DD.");
  else if (dueDate !== null && dueDate < today && dueDate !== previousDate) errors.push("La fecha ya pasó.");
  if (dueTime !== null && !isTime(dueTime)) errors.push("La hora debe ser HH:mm (24 h).");
  if (dueTime !== null && dueDate === null) errors.push("Una hora necesita fecha.");
  return errors;
}

/** Lo que ve el asistente de una tarea. El título es texto del usuario, no instrucciones. */
export function view(task: Task, today: string) {
  return {
    id: task.id,
    title: task.title,
    status: statusOf(task, today),
    due_date: task.due_date,
    due_time: task.due_time ? task.due_time.slice(0, 5) : null,
    alarm: task.alarm,
    completed_on: task.completed_on,
  };
}

/** Orden de agenda del móvil (`AgendaOrder`): con hora por hora, después sin hora; a igualdad, la más antigua. */
function agenda(a: Task, b: Task): number {
  const ta = a.due_time ?? "99:99:99";
  const tb = b.due_time ?? "99:99:99";
  if (ta !== tb) return ta < tb ? -1 : 1;
  if (a.created_at !== b.created_at) return a.created_at - b.created_at;
  return a.id < b.id ? -1 : a.id > b.id ? 1 : 0;
}

/**
 * Orden de una lista, como en el móvil: lo que tiene fecha por fecha y en orden de agenda; después el
 * inbox, lo último capturado arriba. Las hechas hoy, solo en orden de agenda (`tasksDoneOn`).
 */
export function sortTasks(tasks: Task[], doneToday = false): Task[] {
  return [...tasks].sort((a, b) => {
    if (doneToday) return agenda(a, b);
    if (a.due_date === null || b.due_date === null) {
      if (a.due_date !== b.due_date) return a.due_date === null ? 1 : -1;
      if (a.created_at !== b.created_at) return b.created_at - a.created_at;
      return a.id < b.id ? -1 : a.id > b.id ? 1 : 0;
    }
    if (a.due_date !== b.due_date) return a.due_date < b.due_date ? -1 : 1;
    return agenda(a, b);
  });
}

/**
 * Huella de lo que pide un alta (título ya normalizado, fecha, hora y alarma), guardada con su clave:
 * la misma clave con otra petición no es un reintento.
 */
export function requestFingerprint(title: string | null, dueDate: string | null, dueTime: string | null, alarm: boolean): string {
  return JSON.stringify([title, dueDate, dueTime, alarm && dueTime !== null]);
}

export type Replay =
  | { kind: "none" }
  | { kind: "mismatch" }
  | { kind: "deleted"; task: Task }
  | { kind: "replayed"; task: Task };

/**
 * Qué hacer con un alta cuya clave ya se usó ([stored], de `mcp_task_request`, o `null`). Se decide
 * antes de validar: un reintento pasada la medianoche no falla por fecha. Sin tarea guardada, se crea.
 */
export function replayOf(stored: { fingerprint: string; task: Task | null } | null, fingerprint: string): Replay {
  if (!stored) return { kind: "none" };
  if (stored.fingerprint !== fingerprint) return { kind: "mismatch" };
  if (!stored.task) return { kind: "none" };
  return stored.task.is_deleted ? { kind: "deleted", task: stored.task } : { kind: "replayed", task: stored.task };
}

export const REQUEST_MISMATCH = "request_id_mismatch: esa clave ya se usó con otra tarea. Usa una clave nueva.";
export const REQUEST_DELETED = "Esa alta ya se hizo y la tarea se borró después. Si la quieres otra vez, créala con una clave nueva.";
