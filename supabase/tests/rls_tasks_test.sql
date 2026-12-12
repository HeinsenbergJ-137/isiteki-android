-- Prueba de aceptación de D-041/D-044: una segunda cuenta que conoce el id de una tarea no puede
-- leerla, cambiarla ni revivirla. Se ejecuta entera dentro de una transacción que se deshace.
-- Uso: pegar en el editor SQL del proyecto (o psql) y comprobar que termina con "RLS OK".
begin;

insert into auth.users (id, email) values
  ('00000000-0000-4000-8000-0000000000a1', 'a@isiteki.test'),
  ('00000000-0000-4000-8000-0000000000b2', 'b@isiteki.test');

-- Como la cuenta A: crea su tarea.
set local role authenticated;
select set_config('request.jwt.claims', '{"sub":"00000000-0000-4000-8000-0000000000a1","role":"authenticated"}', true);
insert into public.tasks (id, title, created_on, created_at, updated_at)
values ('11111111-1111-4111-8111-111111111111', 'Tarea de A', '2026-12-12', 1, 1);

-- Como la cuenta B: no la ve, no la cambia y no puede crear una con el mismo id.
select set_config('request.jwt.claims', '{"sub":"00000000-0000-4000-8000-0000000000b2","role":"authenticated"}', true);
do $$
declare n int;
begin
  select count(*) into n from public.tasks;
  if n <> 0 then raise exception 'B ve tareas de A'; end if;
  update public.tasks set title = 'Robada', updated_at = 99 where id = '11111111-1111-4111-8111-111111111111';
  get diagnostics n = row_count;
  if n <> 0 then raise exception 'B cambió una tarea de A'; end if;
  begin
    insert into public.tasks (id, title, created_on, created_at, updated_at)
    values ('11111111-1111-4111-8111-111111111111', 'Robada', '2026-12-12', 1, 99)
    on conflict (id) do update set title = excluded.title, updated_at = excluded.updated_at;
    raise exception 'B escribió sobre el id de A';
  exception when insufficient_privilege then null;
  end;
end $$;

-- Como A otra vez: su tarea sigue intacta; un borrado es definitivo; una escritura vieja no pisa.
select set_config('request.jwt.claims', '{"sub":"00000000-0000-4000-8000-0000000000a1","role":"authenticated"}', true);
do $$
declare t text; d boolean;
begin
  select title into t from public.tasks where id = '11111111-1111-4111-8111-111111111111';
  if t <> 'Tarea de A' then raise exception 'La tarea de A cambió: %', t; end if;
  update public.tasks set title = 'Vieja', updated_at = 0 where id = '11111111-1111-4111-8111-111111111111';
  select title into t from public.tasks where id = '11111111-1111-4111-8111-111111111111';
  if t <> 'Tarea de A' then raise exception 'Una escritura más antigua pisó la guardada'; end if;
  update public.tasks set is_deleted = true, updated_at = 5 where id = '11111111-1111-4111-8111-111111111111';
  update public.tasks set is_deleted = false, title = 'Revivida', updated_at = 9 where id = '11111111-1111-4111-8111-111111111111';
  select is_deleted into d from public.tasks where id = '11111111-1111-4111-8111-111111111111';
  if not d then raise exception 'Un borrado se revivió'; end if;
  raise notice 'RLS OK';
end $$;

rollback;
