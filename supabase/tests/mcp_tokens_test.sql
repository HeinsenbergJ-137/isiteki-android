-- Prueba de aceptación de D-045: el enlace secreto del asistente. Solo el servidor (service_role)
-- cambia un secreto por su usuario; crear un enlace anula el anterior; anular corta el acceso; una
-- cuenta no ve los enlaces de otra ni la huella. Se ejecuta dentro de una transacción que se deshace.
-- Uso: pegar en el editor SQL del proyecto (o psql) y comprobar que termina con "MCP OK".
begin;

insert into auth.users (id, email) values
  ('00000000-0000-4000-8000-0000000000a1', 'a@isiteki.test'),
  ('00000000-0000-4000-8000-0000000000b2', 'b@isiteki.test');

-- Como A: dos enlaces seguidos; el primero queda anulado. Una zona desconocida cae en UTC.
set local role authenticated;
select set_config('request.jwt.claims', '{"sub":"00000000-0000-4000-8000-0000000000a1","role":"authenticated"}', true);
select set_config('isiteki.a1', public.create_mcp_token('Europe/Madrid'), true);
select set_config('isiteki.a2', public.create_mcp_token('Marte/Olympus'), true);
do $$
declare n int;
begin
  if current_setting('isiteki.a1') !~ '^isk_[0-9a-f]{64}$' then raise exception 'Secreto mal formado'; end if;
  select count(*) into n from public.mcp_tokens where revoked_at is null;
  if n <> 1 then raise exception 'A tiene % enlaces vivos', n; end if;
  if (select time_zone from public.mcp_tokens where revoked_at is null) <> 'UTC' then raise exception 'Zona no válida aceptada'; end if;
  begin
    perform token_hash from public.mcp_tokens;
    raise exception 'A lee la huella del secreto';
  exception when insufficient_privilege then null;
  end;
  begin
    perform public.mcp_user_for_token(current_setting('isiteki.a2'));
    raise exception 'Un usuario llama a mcp_user_for_token';
  exception when insufficient_privilege then null;
  end;
end $$;

-- Como B: no ve los enlaces de A.
select set_config('request.jwt.claims', '{"sub":"00000000-0000-4000-8000-0000000000b2","role":"authenticated"}', true);
do $$
begin
  if exists (select 1 from public.mcp_tokens) then raise exception 'B ve los enlaces de A'; end if;
end $$;

-- Como el servidor: el enlace vivo da A; el anulado y uno inventado, nada.
reset role;
set local role service_role;
do $$
declare u uuid;
begin
  select user_id into u from public.mcp_user_for_token(current_setting('isiteki.a2'));
  if u is distinct from '00000000-0000-4000-8000-0000000000a1' then raise exception 'El enlace vivo no da A'; end if;
  if exists (select 1 from public.mcp_user_for_token(current_setting('isiteki.a1'))) then
    raise exception 'Un enlace anulado sigue entrando';
  end if;
  if exists (select 1 from public.mcp_user_for_token('isk_' || repeat('0', 64))) then raise exception 'Un secreto inventado entra'; end if;
end $$;

-- Como A: anular corta también el enlace vivo.
reset role;
set local role authenticated;
select set_config('request.jwt.claims', '{"sub":"00000000-0000-4000-8000-0000000000a1","role":"authenticated"}', true);
select public.revoke_mcp_tokens();
reset role;
set local role service_role;
do $$
begin
  if exists (select 1 from public.mcp_user_for_token(current_setting('isiteki.a2'))) then
    raise exception 'Anular no cortó el acceso';
  end if;
  raise notice 'MCP OK';
end $$;

rollback;
