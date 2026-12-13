-- Prueba de O-009: las altas del asistente (`mcp_add_task`). El tope de 200 abiertas lo impone la base,
-- una clave repetida devuelve la misma tarea, otra cuenta no ve la clave ni la tarea, un usuario no
-- puede llamar a la función, y las escrituras del móvil (upsert) nunca se rechazan por el tope.
-- Se ejecuta dentro de una transacción que se deshace.
-- También: la misma clave con otra huella es `mismatch`, el reintento de una tarea borrada la devuelve
-- borrada, y las claves caducadas se limpian en todas las cuentas.
-- Uso: pegar en el editor SQL del proyecto (o psql) y comprobar que termina con "ALTAS OK".
begin;

insert into auth.users (id, email) values
  ('00000000-0000-4000-8000-0000000000a1', 'a@isiteki.test'),
  ('00000000-0000-4000-8000-0000000000b2', 'b@isiteki.test');

-- A tiene 199 abiertas, una hecha y una borrada (las dos últimas no cuentan).
insert into public.tasks (id, user_id, title, created_on, created_at, updated_at)
select gen_random_uuid(), '00000000-0000-4000-8000-0000000000a1', 'Abierta ' || n, date '2026-12-13', 0, 0
  from generate_series(1, 199) n;
insert into public.tasks (id, user_id, title, created_on, completed_on, completed_at, created_at, updated_at)
values (gen_random_uuid(), '00000000-0000-4000-8000-0000000000a1', 'Hecha', date '2026-12-13', date '2026-12-13', 1, 0, 0);
insert into public.tasks (id, user_id, title, created_on, is_deleted, created_at, updated_at)
values (gen_random_uuid(), '00000000-0000-4000-8000-0000000000a1', 'Borrada', date '2026-12-13', true, 0, 0);

set local role service_role;
do $$
declare
  r jsonb;
  again jsonb;
  n int;
begin
  -- La 200 entra, con clave.
  r := public.mcp_add_task('00000000-0000-4000-8000-0000000000a1', '00000000-0000-4000-8000-00000000c200',
                           'La 200', date '2026-12-13', date '2026-12-14', time '09:30', true, 1000, 'alta-1', 'fp-1');
  if r->>'status' <> 'created' then raise exception 'La 200 no entró: %', r; end if;
  if (r->'task'->>'alarm')::boolean is not true then raise exception 'Se perdió la alarma'; end if;

  -- El reintento con la misma clave devuelve la misma tarea aunque ya haya 200.
  again := public.mcp_add_task('00000000-0000-4000-8000-0000000000a1', '00000000-0000-4000-8000-00000000c999',
                               'La 200', date '2026-12-13', date '2026-12-14', time '09:30', true, 2000, 'alta-1', 'fp-1');
  if again->>'status' <> 'replayed' then raise exception 'El reintento no se reconoció: %', again; end if;
  if again->'task'->>'id' <> '00000000-0000-4000-8000-00000000c200' then raise exception 'El reintento dio otra tarea'; end if;

  -- La misma clave con otra petición no es un reintento.
  again := public.mcp_add_task('00000000-0000-4000-8000-0000000000a1', gen_random_uuid(),
                               'Otra cosa', date '2026-12-13', null, null, false, 2000, 'alta-1', 'fp-otra');
  if again->>'status' <> 'mismatch' or again->'task' <> 'null'::jsonb then raise exception 'Clave con otra huella: %', again; end if;

  -- La consulta previa del servidor da la huella y la tarea.
  again := public.mcp_task_request('00000000-0000-4000-8000-0000000000a1', 'alta-1');
  if again->>'fingerprint' <> 'fp-1' or again->'task'->>'id' <> '00000000-0000-4000-8000-00000000c200' then
    raise exception 'mcp_task_request: %', again;
  end if;
  if public.mcp_task_request('00000000-0000-4000-8000-0000000000a1', 'no-existe') is not null then
    raise exception 'Una clave inventada da algo';
  end if;

  -- La 201, sin clave o con otra, no entra.
  r := public.mcp_add_task('00000000-0000-4000-8000-0000000000a1', gen_random_uuid(),
                           'La 201', date '2026-12-13', null, null, false, 3000);
  if r->>'status' <> 'full' then raise exception 'Se pasó el tope sin clave: %', r; end if;
  r := public.mcp_add_task('00000000-0000-4000-8000-0000000000a1', gen_random_uuid(),
                           'La 201', date '2026-12-13', null, null, false, 3000, 'alta-2', 'fp-2');
  if r->>'status' <> 'full' then raise exception 'Se pasó el tope con clave: %', r; end if;
  if exists (select 1 from public.mcp_task_requests where request_key = 'alta-2') then
    raise exception 'Un alta rechazada guardó su clave';
  end if;

  select count(*) into n from public.tasks
   where user_id = '00000000-0000-4000-8000-0000000000a1' and not is_deleted and completed_on is null;
  if n <> 200 then raise exception 'A tiene % abiertas', n; end if;

  -- La misma clave en otra cuenta es otra alta; una alarma sin hora se guarda sin alarma.
  r := public.mcp_add_task('00000000-0000-4000-8000-0000000000b2', '00000000-0000-4000-8000-00000000d001',
                           'De B', date '2026-12-13', null, null, true, 1000, 'alta-1', 'fp-b');
  if r->>'status' <> 'created' then raise exception 'B no pudo usar la misma clave: %', r; end if;
  if (r->'task'->>'alarm')::boolean then raise exception 'Alarma sin hora'; end if;

  -- Una tarea creada con clave y borrada después: el reintento la devuelve marcada como borrada.
  update public.tasks set is_deleted = true, updated_at = 9000 where id = '00000000-0000-4000-8000-00000000d001';
  r := public.mcp_add_task('00000000-0000-4000-8000-0000000000b2', gen_random_uuid(),
                           'De B', date '2026-12-13', null, null, true, 9500, 'alta-1', 'fp-b');
  if r->>'status' <> 'replayed' or (r->'task'->>'is_deleted')::boolean is not true then
    raise exception 'Reintento de una borrada: %', r;
  end if;

  -- Claves caducadas: se limpian las de cualquier cuenta, y la caducada de esta alta no choca.
  insert into public.mcp_task_requests (user_id, request_key, task_id, fingerprint, created_at) values
    ('00000000-0000-4000-8000-0000000000b2', 'vieja-b', gen_random_uuid(), 'x', now() - interval '8 days'),
    ('00000000-0000-4000-8000-0000000000b2', 'vieja-propia', gen_random_uuid(), 'x', now() - interval '8 days');
  if public.mcp_task_request('00000000-0000-4000-8000-0000000000b2', 'vieja-propia') is not null then
    raise exception 'Una clave caducada sigue valiendo';
  end if;
  r := public.mcp_add_task('00000000-0000-4000-8000-0000000000b2', gen_random_uuid(),
                           'Otra de B', date '2026-12-13', null, null, false, 9600, 'vieja-propia', 'fp-nueva');
  if r->>'status' <> 'created' then raise exception 'La clave caducada chocó: %', r; end if;
  if exists (select 1 from public.mcp_task_requests where request_key = 'vieja-b') then
    raise exception 'No se limpian las claves caducadas';
  end if;
end $$;

-- Un usuario no llama a la función ni ve las claves.
reset role;
set local role authenticated;
select set_config('request.jwt.claims', '{"sub":"00000000-0000-4000-8000-0000000000a1","role":"authenticated"}', true);
do $$
begin
  begin
    perform public.mcp_add_task('00000000-0000-4000-8000-0000000000a1', gen_random_uuid(),
                                'Colada', date '2026-12-13', null, null, false, 1);
    raise exception 'Un usuario llama a mcp_add_task';
  exception when insufficient_privilege then null;
  end;
  begin
    perform 1 from public.mcp_task_requests;
    raise exception 'Un usuario lee las claves';
  exception when insufficient_privilege then null;
  end;
  -- El móvil (upsert como el usuario) no se rechaza aunque haya 200 abiertas: nunca se atasca.
  insert into public.tasks (id, title, created_on, created_at, updated_at)
  values ('00000000-0000-4000-8000-00000000e201', 'Desde el móvil', date '2026-12-13', 5000, 5000)
  on conflict (id) do update set title = excluded.title, updated_at = excluded.updated_at;
  if not exists (select 1 from public.tasks where id = '00000000-0000-4000-8000-00000000e201') then
    raise exception 'Se rechazó una subida del móvil';
  end if;
  -- B ve solo lo suyo: A no ve la tarea de B creada con la misma clave.
  if exists (select 1 from public.tasks where id = '00000000-0000-4000-8000-00000000d001') then
    raise exception 'A ve la tarea de B';
  end if;
  raise notice 'ALTAS OK';
end $$;

rollback;
