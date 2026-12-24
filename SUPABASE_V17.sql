-- Badges visibles à côté des pseudos, et bio modifiable.
alter table public.profiles add column if not exists bio text;

grant select on public.user_badges, public.badge_definitions to authenticated;
drop policy if exists sychat_badges_select on public.user_badges;
create policy sychat_badges_select on public.user_badges for select to authenticated using (true);

do $$
begin
  if (select relrowsecurity from pg_class where oid = 'public.profiles'::regclass) then
    grant update (bio) on public.profiles to authenticated;
  end if;
end $$;


-- Statut en ligne / hors ligne
create table if not exists public.sychat_presence (
  user_id uuid primary key references auth.users(id) on delete cascade,
  last_seen timestamptz not null default now()
);
alter table public.sychat_presence enable row level security;

create or replace function public.sychat_ping()
returns void language sql security definer set search_path = public as $$
  insert into public.sychat_presence (user_id, last_seen) values (auth.uid(), now())
  on conflict (user_id) do update set last_seen = now()
$$;
create or replace function public.sychat_offline()
returns void language sql security definer set search_path = public as $$
  delete from public.sychat_presence where user_id = auth.uid()
$$;
create or replace function public.sychat_online()
returns table (user_id uuid) language sql security definer set search_path = public as $$
  select p.user_id from public.sychat_presence p where p.last_seen > now() - interval '60 seconds'
$$;
revoke all on function public.sychat_ping(), public.sychat_offline(), public.sychat_online() from public, anon;
grant execute on function public.sychat_ping(), public.sychat_offline(), public.sychat_online() to authenticated;

notify pgrst, 'reload schema';
