-- Isiteki · O-009 y O-015 (hallazgo 16): altas del asistente con el tope de 200 abiertas impuesto en
-- la base y con clave de idempotencia.
--
-- Antes, `add_task` contaba las abiertas y después insertaba: dos llamadas a la vez con 199 abiertas
-- dejaban 201, y si se perdía la respuesta de un alta, el reintento creaba otra tarea. Ahora el alta
-- es una sola función que toma el mismo bloqueo por cuenta que `tasks_before_write`, así que cuenta e
-- inserta sin que ninguna otra escritura de la cuenta (del móvil o del asistente) se cuele en medio.
--
-- El tope solo se impone a las altas del asistente. Las subidas del móvil no se rechazan nunca: van en
-- lotes y un rechazo atascaría su sincronización. El móvil impone su propio tope (`TaskRules.kt`) y,
-- al bajar las tareas de la nube, ya no deja crear más mientras haya 200 abiertas.

-- Claves de las altas ya hechas por el asistente: un reintento con la misma clave devuelve la tarea
-- creada en vez de crear otra. `fingerprint` guarda lo que se pidió (título, fecha, hora, alarma): la
-- misma clave con otra petición es un error, no un reintento. Solo las lee y escribe el servidor;
-- caducan a los 7 días.
create table if not exists public.mcp_task_requests (
  user_id uuid not null references auth.users (id) on delete cascade,
  request_key text not null check (char_length(request_key) between 1 and 100),
  task_id uuid not null,
  fingerprint text not null check (char_length(fingerprint) <= 2000),
  created_at timestamptz not null default now(),
  primary key (user_id, request_key)
);

create index if not exists mcp_task_requests_created on public.mcp_task_requests (created_at);

alter table public.mcp_task_requests enable row level security;
-- Sin políticas: ningún usuario las ve. Solo el servidor, por la función de abajo.
revoke all on public.mcp_task_requests from public, anon, authenticated;

-- Lo que ya se hizo con una clave: {"fingerprint": …, "task": fila | null}, o null si la clave no existe.
-- El servidor lo mira antes de validar, para que un reintento pasada la medianoche no falle por fecha.
create or replace function public.mcp_task_request(p_user uuid, p_request_key text)
returns jsonb
language sql
stable
security definer
set search_path = ''
as $$
  select jsonb_build_object('fingerprint', r.fingerprint, 'task', to_jsonb(t))
    from public.mcp_task_requests r
    left join public.tasks t on t.id = r.task_id and t.user_id = r.user_id
   where r.user_id = p_user and r.request_key = p_request_key
     and r.created_at >= now() - interval '7 days';
$$;

-- Alta de una tarea por el asistente. La validación del título, la fecha y la hora la hace antes el
-- servidor (`rules.ts`, las mismas reglas que `TaskRules.kt`). Devuelve
-- {"status": "created" | "replayed" | "mismatch" | "full", "task": fila | null}.
create or replace function public.mcp_add_task(
  p_user uuid,
  p_id uuid,
  p_title text,
  p_created_on date,
  p_due_date date,
  p_due_time time,
  p_alarm boolean,
  p_now bigint,
  p_request_key text default null,
  p_fingerprint text default null,
  p_open_max integer default 200
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_task public.tasks;
  v_existing uuid;
  v_fingerprint text;
  v_found boolean;
  v_open integer;
begin
  if p_user is null then
    raise exception 'Sin usuario' using errcode = '22004';
  end if;
  -- El mismo bloqueo que `tasks_before_write`: las escrituras de la cuenta esperan a esta.
  perform pg_advisory_xact_lock(hashtextextended('tasks:' || p_user::text, 0));

  if p_request_key is not null then
    if p_fingerprint is null then
      raise exception 'Una clave necesita su huella' using errcode = '22004';
    end if;
    -- Limpieza de claves caducadas de todas las cuentas, por tandas pequeñas.
    delete from public.mcp_task_requests
     where ctid in (select ctid from public.mcp_task_requests
                     where created_at < now() - interval '7 days' limit 100);
    -- La clave de esta alta, si caducó, se borra siempre (si no, chocaría al guardarla de nuevo).
    delete from public.mcp_task_requests
     where user_id = p_user and request_key = p_request_key and created_at < now() - interval '7 days';
    select r.task_id, r.fingerprint into v_existing, v_fingerprint
      from public.mcp_task_requests r
     where r.user_id = p_user and r.request_key = p_request_key;
    if v_existing is not null then
      select * into v_task from public.tasks t where t.id = v_existing and t.user_id = p_user;
      v_found := found;
      if v_fingerprint <> p_fingerprint then
        return jsonb_build_object('status', 'mismatch', 'task', null);
      end if;
      if v_found then
        return jsonb_build_object('status', 'replayed', 'task', to_jsonb(v_task));
      end if;
      -- La tarea ya no existe (no debería pasar: no se borran filas): la clave no vale, se crea de nuevo.
      delete from public.mcp_task_requests where user_id = p_user and request_key = p_request_key;
    end if;
  end if;

  select count(*) into v_open
    from public.tasks t
   where t.user_id = p_user and not t.is_deleted and t.completed_on is null;
  if v_open >= p_open_max then
    return jsonb_build_object('status', 'full', 'task', null);
  end if;

  insert into public.tasks (id, user_id, title, created_on, due_date, due_time, completed_on, completed_at,
                            alarm, is_deleted, created_at, updated_at)
  values (p_id, p_user, p_title, p_created_on, p_due_date, p_due_time, null, null,
          coalesce(p_alarm, false) and p_due_time is not null, false, p_now, p_now)
  returning * into v_task;

  if p_request_key is not null then
    insert into public.mcp_task_requests (user_id, request_key, task_id, fingerprint)
    values (p_user, p_request_key, p_id, p_fingerprint);
  end if;
  return jsonb_build_object('status', 'created', 'task', to_jsonb(v_task));
end;
$$;

revoke all on function public.mcp_add_task(uuid, uuid, text, date, date, time, boolean, bigint, text, text, integer)
  from public, anon, authenticated;
grant execute on function public.mcp_add_task(uuid, uuid, text, date, date, time, boolean, bigint, text, text, integer)
  to service_role;
revoke all on function public.mcp_task_request(uuid, text) from public, anon, authenticated;
grant execute on function public.mcp_task_request(uuid, text) to service_role;
