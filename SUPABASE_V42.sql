alter table public.sychat_custom_roles add column if not exists perms int not null default 0;

-- 1 = administrateur, 2 = gérer les rôles, 4 = expulser
create or replace function public.sychat_bits(p_group text, p_user uuid)
returns int language sql security definer set search_path to 'public' as $$
  select coalesce((select case when r.perms & 1 = 1 then 7 else r.perms end
    from public.sychat_group_tags t
    join public.sychat_custom_roles r on r.group_id = p_group and r.name = t.tag
    join public.group_members m on m.group_id::text = p_group and m.user_id = p_user and not coalesce(m.banned, false)
    where t.group_id::text = p_group and t.user_id::text = p_user::text limit 1), 0)
$$;

create or replace function public.sychat_manages(p_group text)
returns boolean language sql security definer set search_path to 'public' as $$
  select coalesce(public.sychat_group_row(p_group)->>'owner_id' = auth.uid()::text, false)
      or (public.sychat_is_admin() and public.sychat_member(p_group))
      or public.sychat_bits(p_group, auth.uid()) = 7
$$;

create or replace function public.sychat_mine(p_group text)
returns int language sql security definer set search_path to 'public' as $$
  select case when public.sychat_manages(p_group) then 7 else public.sychat_bits(p_group, auth.uid()) end
$$;

create or replace function public.sychat_role_put(p_group text, p_old text, p_name text, p_color1 text, p_color2 text, p_perms int)
returns void language plpgsql security definer set search_path to 'public' as $$
declare mine int := public.sychat_mine(p_group); before int;
begin
  select perms into before from public.sychat_custom_roles where group_id = p_group and name = p_old;
  if mine & 2 = 0 or (coalesce(before, 0) | coalesce(p_perms, 0)) & ~mine <> 0 then raise exception 'Refusé' using errcode='42501'; end if;
  if coalesce(char_length(trim(p_name)), 0) not between 1 and 16 or p_color1 !~ '^#[0-9A-Fa-f]{6}$' or p_color2 !~ '^#[0-9A-Fa-f]{6}$' then raise exception 'Valeur invalide'; end if;
  if p_color2 is not null and not public.sychat_is_admin()
     and coalesce((select boosts from public.sychat_group_style where group_id::text = p_group), 0) < 3 then
    raise exception 'Le dégradé demande 3 Boosts';
  end if;
  if p_old is null then
    insert into public.sychat_custom_roles (group_id, name, color1, color2, perms) values (p_group, trim(p_name), p_color1, p_color2, coalesce(p_perms, 0));
  else
    update public.sychat_custom_roles set name = trim(p_name), color1 = p_color1, color2 = p_color2, perms = coalesce(p_perms, 0) where group_id = p_group and name = p_old;
    update public.sychat_group_tags set tag = trim(p_name), color1 = p_color1, color2 = p_color2 where group_id::text = p_group and tag = p_old;
  end if;
end $$;

create or replace function public.sychat_role_drop(p_group text, p_name text)
returns void language plpgsql security definer set search_path to 'public' as $$
declare mine int := public.sychat_mine(p_group);
begin
  if mine & 2 = 0 or exists (select 1 from public.sychat_custom_roles where group_id = p_group and name = p_name and perms & ~mine <> 0) then
    raise exception 'Refusé' using errcode='42501';
  end if;
  delete from public.sychat_group_tags where group_id::text = p_group and tag = p_name;
  delete from public.sychat_custom_roles where group_id = p_group and name = p_name;
end $$;

create or replace function public.sychat_role_assign(p_group text, p_user uuid, p_name text)
returns void language plpgsql security definer set search_path to 'public' as $$
declare mine int := public.sychat_mine(p_group); r public.sychat_custom_roles;
begin
  if mine & 2 = 0 or public.sychat_bits(p_group, p_user) & ~mine <> 0 then raise exception 'Refusé' using errcode='42501'; end if;
  delete from public.sychat_group_tags where group_id::text = p_group and user_id::text = p_user::text;
  if p_name = '' then return; end if;
  select * into r from public.sychat_custom_roles where group_id = p_group and name = p_name;
  if r.id is null or r.perms & ~mine <> 0 then raise exception 'Refusé' using errcode='42501'; end if;
  perform 1 from public.group_members where group_id::text = p_group and user_id = p_user and not coalesce(banned, false);
  if not found then raise exception 'Pas membre'; end if;
  insert into public.sychat_group_tags values (p_group, p_user, r.name, r.color1, r.color2);
end $$;

create or replace function public.sychat_role_kick(p_group text, p_user uuid)
returns void language plpgsql security definer set search_path to 'public' as $$
declare mine int := public.sychat_mine(p_group);
begin
  if mine & 4 = 0 or p_user = auth.uid() or public.sychat_bits(p_group, p_user) & ~mine <> 0
     or public.sychat_group_row(p_group)->>'owner_id' = p_user::text then raise exception 'Refusé' using errcode='42501'; end if;
  update public.group_members set banned = true where group_id::text = p_group and user_id = p_user;
  delete from public.sychat_group_tags where group_id::text = p_group and user_id::text = p_user::text;
end $$;

revoke all on function public.sychat_bits(text,uuid), public.sychat_mine(text), public.sychat_role_put(text,text,text,text,text,int),
  public.sychat_role_drop(text,text), public.sychat_role_assign(text,uuid,text), public.sychat_role_kick(text,uuid) from public, anon, authenticated;
grant execute on function public.sychat_mine(text), public.sychat_role_put(text,text,text,text,text,int),
  public.sychat_role_drop(text,text), public.sychat_role_assign(text,uuid,text), public.sychat_role_kick(text,uuid) to authenticated;
notify pgrst, 'reload schema';
