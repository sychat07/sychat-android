
-- CORRECTION SYCHAT : rôles UUID

create table if not exists public.sychat_group_role_assignments (
  group_id text not null,
  role_id uuid not null references public.sychat_group_roles(id) on delete cascade,
  user_id uuid not null references auth.users(id) on delete cascade,
  assigned_at timestamptz not null default now(),
  primary key (group_id, user_id)
);

alter table public.sychat_group_role_assignments enable row level security;

create or replace function public.sychat_group_roles(p_group text)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
begin
  if not coalesce(public.sychat_member(p_group), false) then
    raise exception 'Réservé aux membres du groupe' using errcode = '42501';
  end if;

  return coalesce((
    select jsonb_agg(jsonb_build_object(
      'role_id', r.id,
      'role_name', r.role_name,
      'user_id', a.user_id
    ) order by r.role_name)
    from public.sychat_group_roles r
    left join public.sychat_group_role_assignments a
      on a.role_id = r.id and a.group_id = r.group_id
    where r.group_id = p_group
  ), '[]'::jsonb);
end;
$$;

create or replace function public.sychat_group_role_create(
  p_group text,
  p_name text
)
returns uuid
language plpgsql
security definer
set search_path = public
as $$
declare
  new_id uuid;
begin
  if not coalesce(public.sychat_manages(p_group), false) then
    raise exception 'Réservé aux administrateurs' using errcode = '42501';
  end if;

  if p_name is null or char_length(trim(p_name)) not between 1 and 24 then
    raise exception 'Nom invalide';
  end if;

  insert into public.sychat_group_roles(group_id, role_name)
  values (p_group, trim(p_name))
  returning id into new_id;

  return new_id;
end;
$$;

create or replace function public.sychat_group_role_assign(
  p_group text,
  p_user uuid,
  p_role uuid
)
returns void
language plpgsql
security definer
set search_path = public
as $$
begin
  if not coalesce(public.sychat_manages(p_group), false) then
    raise exception 'Réservé aux administrateurs' using errcode = '42501';
  end if;

  if p_role is null then
    delete from public.sychat_group_role_assignments
    where group_id = p_group and user_id = p_user;
    return;
  end if;

  if not exists (
    select 1 from public.sychat_group_roles
    where id = p_role and group_id = p_group
  ) then
    raise exception 'Rôle introuvable';
  end if;

  insert into public.sychat_group_role_assignments(group_id, role_id, user_id)
  values (p_group, p_role, p_user)
  on conflict (group_id, user_id)
  do update set role_id = excluded.role_id, assigned_at = now();
end;
$$;

revoke all on function public.sychat_group_roles(text),
public.sychat_group_role_create(text,text),
public.sychat_group_role_assign(text,uuid,uuid)
from public, anon;

grant execute on function public.sychat_group_roles(text),
public.sychat_group_role_create(text,text),
public.sychat_group_role_assign(text,uuid,uuid)
to authenticated;

notify pgrst, 'reload schema';

