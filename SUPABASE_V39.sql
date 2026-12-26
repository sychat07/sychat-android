create table if not exists public.sychat_group_roles (
  id bigint generated always as identity primary key,
  group_id text not null, name text not null, color1 text not null, color2 text,
  unique (group_id, name));
alter table public.sychat_group_roles enable row level security;

create or replace function public.sychat_members(p_group text)
returns jsonb language plpgsql security definer set search_path to 'public' as $$
begin
  if not coalesce(public.sychat_member(p_group), false) then raise exception 'Refusé' using errcode='42501'; end if;
  return jsonb_build_object(
    'manage', coalesce(public.sychat_manages(p_group), false),
    'roles', coalesce((select jsonb_agg(to_jsonb(r) order by r.id) from public.sychat_group_roles r where r.group_id = p_group), '[]'::jsonb),
    'members', coalesce((select jsonb_agg(jsonb_build_object('id', p.id, 'pseudo', p.pseudo, 'avatar', p.avatar,
        'owner', g.owner_id = p.id, 'tag', t.tag) order by p.pseudo)
      from public.group_members m
      join public.groups g on g.id = m.group_id
      join public.profiles p on p.id = m.user_id
      left join public.sychat_group_tags t on t.group_id = p_group and t.user_id = p.id
      where m.group_id::text = p_group and not coalesce(m.banned, false)), '[]'::jsonb));
end $$;

create or replace function public.sychat_role_save(p_group text, p_name text, p_color1 text, p_color2 text)
returns void language plpgsql security definer set search_path to 'public' as $$
begin
  if not coalesce(public.sychat_manages(p_group), false) then raise exception 'Refusé' using errcode='42501'; end if;
  if coalesce(char_length(trim(p_name)), 0) not between 1 and 16 or p_color1 !~ '^#[0-9A-Fa-f]{6}$' or p_color2 !~ '^#[0-9A-Fa-f]{6}$' then raise exception 'Valeur invalide'; end if;
  if p_color2 is not null and not public.sychat_is_admin()
     and coalesce((select boosts from public.sychat_group_style where group_id = p_group), 0) < 3 then
    raise exception 'Le dégradé demande 3 Boosts';
  end if;
  insert into public.sychat_group_roles (group_id, name, color1, color2) values (p_group, trim(p_name), p_color1, p_color2)
  on conflict (group_id, name) do update set color1 = excluded.color1, color2 = excluded.color2;
  update public.sychat_group_tags set color1 = p_color1, color2 = p_color2 where group_id = p_group and tag = trim(p_name);
end $$;

create or replace function public.sychat_role_delete(p_group text, p_name text)
returns void language plpgsql security definer set search_path to 'public' as $$
begin
  if not coalesce(public.sychat_manages(p_group), false) then raise exception 'Refusé' using errcode='42501'; end if;
  delete from public.sychat_group_tags where group_id = p_group and tag = p_name;
  delete from public.sychat_group_roles where group_id = p_group and name = p_name;
end $$;

revoke all on function public.sychat_members(text), public.sychat_role_save(text,text,text,text), public.sychat_role_delete(text,text) from public, anon;
grant execute on function public.sychat_members(text), public.sychat_role_save(text,text,text,text), public.sychat_role_delete(text,text) to authenticated;
notify pgrst, 'reload schema';
