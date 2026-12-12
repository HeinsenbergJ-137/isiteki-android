-- Isiteki · Fase 12 (D-045): enlace secreto del asistente. Cada usuario tiene como mucho un enlace
-- vivo; la nube guarda solo su huella (sha256), nunca el secreto. El servidor MCP (Edge Function
-- `mcp`) cambia el secreto por el usuario con `mcp_user_for_token`, que solo puede llamar el servidor.

create extension if not exists pgcrypto with schema extensions;

create table if not exists public.mcp_tokens (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users (id) on delete cascade,
  token_hash text not null unique,
  -- Zona horaria del móvil al crear el enlace: decide qué es "hoy" para el asistente.
  time_zone text not null default 'UTC',
  created_at timestamptz not null default now(),
  last_used_at timestamptz,
  revoked_at timestamptz
);

create index if not exists mcp_tokens_user on public.mcp_tokens (user_id);
-- Como mucho un enlace vivo por usuario, aunque dos móviles creen uno a la vez.
create unique index if not exists mcp_tokens_one_live on public.mcp_tokens (user_id) where revoked_at is null;

alter table public.mcp_tokens enable row level security;

-- Cada usuario ve sus enlaces (sin el secreto, que no se guarda). Se crean y anulan por funciones.
drop policy if exists "mcp_tokens_select_own" on public.mcp_tokens;
create policy "mcp_tokens_select_own" on public.mcp_tokens
  for select to authenticated using ((select auth.uid()) = user_id);

revoke all on public.mcp_tokens from anon, authenticated;
grant select (id, time_zone, created_at, last_used_at, revoked_at) on public.mcp_tokens to authenticated;

-- Crea un enlace nuevo para la sesión y anula los anteriores. Devuelve el secreto una sola vez.
create or replace function public.create_mcp_token(p_time_zone text default 'UTC')
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_user uuid := auth.uid();
  v_token text;
  v_zone text := coalesce(nullif(p_time_zone, ''), 'UTC');
begin
  if v_user is null then
    raise exception 'Sin sesión' using errcode = '42501';
  end if;
  -- Una zona que Postgres no conoce cae en UTC.
  if not exists (select 1 from pg_catalog.pg_timezone_names where name = v_zone) then
    v_zone := 'UTC';
  end if;
  -- Crear y anular van en fila por usuario.
  perform pg_advisory_xact_lock(hashtextextended('mcp:' || v_user::text, 0));
  update public.mcp_tokens set revoked_at = now() where user_id = v_user and revoked_at is null;
  v_token := 'isk_' || encode(extensions.gen_random_bytes(32), 'hex');
  insert into public.mcp_tokens (user_id, token_hash, time_zone)
  values (v_user, encode(extensions.digest(v_token, 'sha256'), 'hex'), v_zone);
  return v_token;
end;
$$;

-- Anula todos los enlaces de la sesión.
create or replace function public.revoke_mcp_tokens()
returns void
language plpgsql
security definer
set search_path = ''
as $$
begin
  if auth.uid() is null then
    raise exception 'Sin sesión' using errcode = '42501';
  end if;
  perform pg_advisory_xact_lock(hashtextextended('mcp:' || auth.uid()::text, 0));
  update public.mcp_tokens set revoked_at = now() where user_id = auth.uid() and revoked_at is null;
end;
$$;

-- Solo para el servidor MCP (rol service_role): el usuario y su zona a partir del secreto.
create or replace function public.mcp_user_for_token(p_token text)
returns table (user_id uuid, time_zone text)
language plpgsql
security definer
set search_path = ''
as $$
begin
  return query
  update public.mcp_tokens t
     set last_used_at = now()
   where t.token_hash = encode(extensions.digest(p_token, 'sha256'), 'hex')
     and t.revoked_at is null
  returning t.user_id, t.time_zone;
end;
$$;

revoke all on function public.create_mcp_token(text) from public, anon;
revoke all on function public.revoke_mcp_tokens() from public, anon;
revoke all on function public.mcp_user_for_token(text) from public, anon, authenticated;
grant execute on function public.create_mcp_token(text) to authenticated;
grant execute on function public.revoke_mcp_tokens() to authenticated;
grant execute on function public.mcp_user_for_token(text) to service_role;

-- El servidor MCP usa service_role: permisos explícitos, por si el proyecto no los da solos.
grant select, insert, update on public.tasks to service_role;
grant usage on sequence public.task_revision_seq to service_role;
