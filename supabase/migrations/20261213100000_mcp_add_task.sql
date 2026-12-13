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
-- creada en vez de crear otra. Solo las lee y escribe el servidor; caducan a los 7 días.
create table if not exists public.mcp_task_requests (
  user_id uuid not null references auth.users (id) on delete cascade,
  request_key text not null check (char_length(request_key) between 1 and 100),
  task_id uuid not null,
  created_at timestamptz not null default now(),
  primary key (user_id, request_key)
);

alter table public.mcp_task_requests enable row level security;
-- Sin políticas: ningún usuario las ve. Solo el servidor, por la función de abajo.
revoke all on public.mcp_task_requests from public, anon, authenticated;

-- Alta de una tarea por el asistente. La validación del título, la fecha y la hora la hace antes el
-- servidor (`rules.ts`, las mismas reglas que `TaskRules.kt`). Devuelve
-- {"status": "created" | "replayed" | "full", "task": fila | null}.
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
  v_open integer;
begin
  if p_user is null then
    raise exception 'Sin usuario' using errcode = '22004';
  end if;
  -- El mismo bloqueo que `tasks_before_write`: las escrituras de la cuenta esperan a esta.
  perform pg_advisory_xact_lock(hashtextextended('tasks:' || p_user::text, 0));

  if p_request_key is not null then
    delete from public.mcp_task_requests
     where user_id = p_user and created_at < now() - interval '7 days';
    select r.task_id into v_existing
      from public.mcp_task_requests r
     where r.user_id = p_user and r.request_key = p_request_key;
    if v_existing is not null then
      select * into v_task from public.tasks t where t.id = v_existing and t.user_id = p_user;
      return jsonb_build_object('status', 'replayed', 'task', to_jsonb(v_task));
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
    insert into public.mcp_task_requests (user_id, request_key, task_id) values (p_user, p_request_key, p_id);
  end if;
  return jsonb_build_object('status', 'created', 'task', to_jsonb(v_task));
end;
$$;

revoke all on function public.mcp_add_task(uuid, uuid, text, date, date, time, boolean, bigint, text, integer)
  from public, anon, authenticated;
grant execute on function public.mcp_add_task(uuid, uuid, text, date, date, time, boolean, bigint, text, integer)
  to service_role;
