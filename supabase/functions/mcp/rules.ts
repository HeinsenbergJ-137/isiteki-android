// Reglas de las tareas para el servidor MCP (D-045): las mismas que `TaskRules.kt` del móvil (D-041).
// Funciones puras, sin red ni base.

export const TITLE_MAX = 80;
export const OPEN_MAX = 200;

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
  else if (graphemes(title) > TITLE_MAX) errors.push(`El título tiene más de ${TITLE_MAX} caracteres.`);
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

/** Orden de una lista: con fecha primero (por fecha y hora), luego el inbox, lo último capturado arriba. */
export function sortTasks(tasks: Task[]): Task[] {
  return [...tasks].sort((a, b) => {
    const ka = `${a.due_date ?? "9999-99-99"} ${a.due_time ?? "99:99"}`;
    const kb = `${b.due_date ?? "9999-99-99"} ${b.due_time ?? "99:99"}`;
    if (ka !== kb) return ka < kb ? -1 : 1;
    return b.created_at - a.created_at;
  });
}
