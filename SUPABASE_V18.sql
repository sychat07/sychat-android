-- Appareils à réveiller
create table if not exists public.sychat_devices (
  token text primary key,
  user_id uuid not null references auth.users(id) on delete cascade,
  groups text[] not null default '{}'
);
alter table public.sychat_devices enable row level security;
grant select, delete on public.sychat_devices to service_role;

create or replace function public.sychat_register_device(p_token text)
returns void language plpgsql security definer set search_path = public as $$
declare mine text[] := '{}';
begin
  if auth.uid() is null then return; end if;
  begin
    select coalesce(array_agg(e->>'id'), '{}') into mine from (
      select jsonb_array_elements(case when jsonb_typeof(to_jsonb(x)) = 'array'
             then to_jsonb(x) else jsonb_build_array(to_jsonb(x)) end) as e
      from public.list_groups() x) s
    where (e->>'joined')::boolean;
  exception when others then
    raise warning 'Sychat groupes : %', sqlerrm;
  end;
  insert into public.sychat_devices (token, user_id, groups) values (p_token, auth.uid(), mine)
  on conflict (token) do update set user_id = excluded.user_id, groups = excluded.groups;
end $$;
revoke all on function public.sychat_register_device(text) from public, anon;
grant execute on function public.sychat_register_device(text) to authenticated;

-- Badge "Premier inscrit" pour les 50 premiers comptes
insert into public.badge_definitions (badge_key, name, description, color)
select 'early', 'Premier inscrit', 'Fait partie des 50 premiers inscrits', '#FF8A3D'
where not exists (select 1 from public.badge_definitions where badge_key = 'early');

insert into public.user_badges (user_id, badge_key, awarded_by)
select u.id, 'early', u.id
from (select id from auth.users order by created_at, id limit 50) u
where not exists (select 1 from public.user_badges b where b.user_id = u.id and b.badge_key = 'early');

create or replace function public.sychat_award_early()
returns trigger language plpgsql security definer set search_path = public as $$
begin
  begin
    perform pg_advisory_xact_lock(hashtext('sychat_early'));
    if (select count(*) from auth.users) <= 50 then
      insert into public.user_badges (user_id, badge_key, awarded_by) values (new.id, 'early', new.id);
    end if;
  exception when others then
    -- Un souci de badge ne doit jamais empêcher une inscription.
    raise warning 'Sychat badge : %', sqlerrm;
  end;
  return new;
end $$;
drop trigger if exists zz_sychat_early on auth.users;
create trigger zz_sychat_early after insert on auth.users
  for each row execute function public.sychat_award_early();

notify pgrst, 'reload schema';
