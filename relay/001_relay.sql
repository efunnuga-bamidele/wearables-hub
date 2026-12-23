-- Message relay for the Wearables Hub bridge (Supabase / Postgres).
-- It only ever holds encrypted messages, for at most 35 minutes.
-- The phone reaches it through four functions. The tables are not exposed to the API.

create schema if not exists bridge;
revoke all on schema bridge from public, anon, authenticated;

create table bridge.sessions (
  id          uuid primary key,
  token_hash  bytea not null,
  created_at  timestamptz not null default now(),
  expires_at  timestamptz not null default now() + interval '35 minutes'
);

create table bridge.messages (
  id          bigint generated always as identity primary key,
  session_id  uuid not null references bridge.sessions(id) on delete cascade,
  to_phone    boolean not null,
  body        text not null check (length(body) <= 400000),
  created_at  timestamptz not null default now()
);
create index messages_session_idx on bridge.messages (session_id, to_phone, id);

alter table bridge.sessions enable row level security;
alter table bridge.messages enable row level security;

create function bridge.check_session(p_id uuid, p_token text) returns void
language plpgsql security definer set search_path = '' as $$
begin
  if not exists (
    select 1 from bridge.sessions s
    where s.id = p_id and s.expires_at > now()
      and s.token_hash = pg_catalog.sha256(pg_catalog.convert_to(p_token, 'UTF8'))
  ) then
    raise exception 'session not found or ended' using errcode = 'P0002';
  end if;
end $$;

create function public.bridge_start(p_id uuid, p_token text) returns void
language plpgsql security definer set search_path = '' as $$
begin
  if pg_catalog.length(p_token) < 40 then
    raise exception 'token too short' using errcode = '22023';
  end if;
  delete from bridge.sessions where expires_at <= now();
  if (select count(*) from bridge.sessions) >= 5 then
    raise exception 'too many open sessions' using errcode = '53400';
  end if;
  insert into bridge.sessions (id, token_hash)
  values (p_id, pg_catalog.sha256(pg_catalog.convert_to(p_token, 'UTF8')));
end $$;

-- Returns messages after p_ack, and deletes those the phone has already handled.
create function public.bridge_poll(p_id uuid, p_token text, p_ack bigint) returns jsonb
language plpgsql security definer set search_path = '' as $$
begin
  perform bridge.check_session(p_id, p_token);
  delete from bridge.messages where session_id = p_id and to_phone and id <= p_ack;
  return coalesce((
    select pg_catalog.jsonb_agg(pg_catalog.jsonb_build_object('id', m.id, 'body', m.body) order by m.id)
    from (select id, body from bridge.messages
          where session_id = p_id and to_phone and id > p_ack order by id limit 10) m
  ), '[]'::jsonb);
end $$;

create function public.bridge_send(p_id uuid, p_token text, p_body text) returns void
language plpgsql security definer set search_path = '' as $$
begin
  perform bridge.check_session(p_id, p_token);
  if (select count(*) from bridge.messages where session_id = p_id and not to_phone) >= 200 then
    raise exception 'too many waiting messages' using errcode = '53400';
  end if;
  insert into bridge.messages (session_id, to_phone, body) values (p_id, false, p_body);
end $$;

create function public.bridge_end(p_id uuid, p_token text) returns void
language plpgsql security definer set search_path = '' as $$
begin
  perform bridge.check_session(p_id, p_token);
  delete from bridge.sessions where id = p_id;
end $$;

revoke all on function bridge.check_session(uuid, text) from public, anon, authenticated;
revoke all on function public.bridge_start(uuid, text) from public, authenticated;
revoke all on function public.bridge_poll(uuid, text, bigint) from public, authenticated;
revoke all on function public.bridge_send(uuid, text, text) from public, authenticated;
revoke all on function public.bridge_end(uuid, text) from public, authenticated;
grant execute on function public.bridge_start(uuid, text) to anon;
grant execute on function public.bridge_poll(uuid, text, bigint) to anon;
grant execute on function public.bridge_send(uuid, text, text) to anon;
grant execute on function public.bridge_end(uuid, text) to anon;
