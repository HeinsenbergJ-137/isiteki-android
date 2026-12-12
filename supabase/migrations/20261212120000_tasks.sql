-- Isiteki · Fase 11 (D-044): tareas en la nube, una fila por tarea y por usuario.
-- El dueño sale siempre de la sesión (auth.uid()), nunca del cliente. Nada se borra: un borrado es un
-- tombstone (is_deleted) y gana a cualquier otro cambio. Cada escritura recibe una revisión nueva de una
-- secuencia global: el móvil baja "lo que cambió desde la revisión N".

create sequence if not exists public.task_revision_seq;

create table if not exists public.tasks (
  id uuid primary key,
  user_id uuid not null default auth.uid() references auth.users (id) on delete cascade,
  -- 80 grafemas en el móvil (D-041); 640 puntos de código caben hasta 80 emojis compuestos (O-010).
  title text not null check (char_length(title) between 1 and 640),
  created_on date not null,
  due_date date,
  due_time time,
  completed_on date,
  completed_at bigint,
  alarm boolean not null default false,
  is_deleted boolean not null default false,
  -- Instantes del cliente en ms (los mismos que Room): deciden el último que escribe.
  created_at bigint not null,
  updated_at bigint not null,
  revision bigint not null default nextval('public.task_revision_seq'),
  check (due_time is null or due_date is not null),
  check ((completed_on is null) = (completed_at is null)),
  check (not alarm or due_time is not null)
);

create index if not exists tasks_user_revision on public.tasks (user_id, revision);

-- Reglas de escritura (también para el servidor MCP de la Fase 12):
--  · el dueño no cambia nunca;
--  · un tombstone es definitivo: una actualización posterior no lo revive;
--  · una escritura más antigua que la guardada (updated_at menor) no pisa la guardada;
--  · toda escritura aceptada lleva una revisión nueva;
--  · las escrituras de una misma cuenta se ponen en fila hasta el commit (bloqueo por cuenta), así
--    las revisiones de una cuenta se confirman en orden y el cursor del móvil nunca salta una.
create or replace function public.tasks_before_write()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  perform pg_advisory_xact_lock(hashtextextended('tasks:' || coalesce(old.user_id, new.user_id)::text, 0));
  if tg_op = 'UPDATE' then
    new.user_id := old.user_id;
    if old.is_deleted then
      return null;
    end if;
    if new.updated_at < old.updated_at and not new.is_deleted then
      return null;
    end if;
  end if;
  new.revision := nextval('public.task_revision_seq');
  return new;
end;
$$;

drop trigger if exists tasks_before_write on public.tasks;
create trigger tasks_before_write
  before insert or update on public.tasks
  for each row execute function public.tasks_before_write();

alter table public.tasks enable row level security;

-- Cada usuario ve y escribe solo lo suyo. Sin política de DELETE: nadie borra filas.
drop policy if exists "tasks_select_own" on public.tasks;
create policy "tasks_select_own" on public.tasks
  for select to authenticated using ((select auth.uid()) = user_id);

drop policy if exists "tasks_insert_own" on public.tasks;
create policy "tasks_insert_own" on public.tasks
  for insert to authenticated with check ((select auth.uid()) = user_id);

drop policy if exists "tasks_update_own" on public.tasks;
create policy "tasks_update_own" on public.tasks
  for update to authenticated using ((select auth.uid()) = user_id) with check ((select auth.uid()) = user_id);

revoke all on public.tasks from anon;
grant select, insert, update on public.tasks to authenticated;
grant usage on sequence public.task_revision_seq to authenticated;
