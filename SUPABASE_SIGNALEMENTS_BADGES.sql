-- Sychat : droits des signalements (erreur 42501) et des badges.
-- A exécuter dans Supabase > SQL Editor. Peut être relancé sans risque.

-- Vérifie le rôle admin sans dépendre des règles de user_roles.
create or replace function public.sychat_is_admin()
returns boolean language sql stable security definer set search_path = public as $$
  select exists (select 1 from public.user_roles where user_id = auth.uid() and role::text = 'admin')
$$;
revoke all on function public.sychat_is_admin() from public, anon;
grant execute on function public.sychat_is_admin() to authenticated;

-- Signalements
alter table public.reports add column if not exists status text not null default 'pending';
alter table public.reports alter column reporter_id set default auth.uid();
alter table public.reports enable row level security;
grant usage on schema public to authenticated;
grant select, insert on public.reports to authenticated;
grant update (status) on public.reports to authenticated;

drop policy if exists sychat_reports_insert_own on public.reports;
create policy sychat_reports_insert_own on public.reports for insert to authenticated
  with check (reporter_id = auth.uid() and status = 'pending');
drop policy if exists sychat_reports_admin_select on public.reports;
create policy sychat_reports_admin_select on public.reports for select to authenticated
  using (public.sychat_is_admin());
drop policy if exists sychat_reports_admin_update on public.reports;
create policy sychat_reports_admin_update on public.reports for update to authenticated
  using (public.sychat_is_admin()) with check (public.sychat_is_admin());

do $$
declare seq text;
begin
  seq := pg_get_serial_sequence('public.reports', 'id');
  if seq is not null then execute 'grant usage on sequence ' || seq || ' to authenticated'; end if;

  if to_regclass('public.sychat_reports') is not null then
    alter table public.sychat_reports enable row level security;
    grant select on public.sychat_reports to authenticated;
    grant update (status) on public.sychat_reports to authenticated;
    drop policy if exists sychat_detail_admin_select on public.sychat_reports;
    create policy sychat_detail_admin_select on public.sychat_reports for select to authenticated
      using (public.sychat_is_admin());
    drop policy if exists sychat_detail_admin_update on public.sychat_reports;
    create policy sychat_detail_admin_update on public.sychat_reports for update to authenticated
      using (public.sychat_is_admin()) with check (public.sychat_is_admin());
  end if;
end $$;

-- Badges : chacun voit les siens, seul un admin peut en donner ou en retirer.
alter table public.user_badges enable row level security;
grant select, insert, delete on public.user_badges to authenticated;
drop policy if exists sychat_badges_select on public.user_badges;
create policy sychat_badges_select on public.user_badges for select to authenticated
  using (user_id = auth.uid() or public.sychat_is_admin());
drop policy if exists sychat_badges_insert on public.user_badges;
create policy sychat_badges_insert on public.user_badges for insert to authenticated
  with check (public.sychat_is_admin());
drop policy if exists sychat_badges_delete on public.user_badges;
create policy sychat_badges_delete on public.user_badges for delete to authenticated
  using (public.sychat_is_admin());

notify pgrst, 'reload schema';
