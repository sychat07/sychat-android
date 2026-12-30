create table if not exists public.sychat_join_requests (
  group_id uuid not null references public.groups(id) on delete cascade,
  user_id uuid not null references auth.users(id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (group_id, user_id));
alter table public.sychat_join_requests enable row level security;

create or replace function public.sychat_search(p_q text)
returns jsonb language plpgsql security definer set search_path to 'public' as $$
declare q text := replace(replace(replace(trim(p_q), '\', '\\'), '%', '\%'), '_', '\_');
begin
  if auth.uid() is null or char_length(trim(p_q)) < 2 then return '{"users":[],"groups":[]}'::jsonb; end if;
  return jsonb_build_object(
    'users', coalesce((select jsonb_agg(x) from (
        select p.id, p.pseudo, p.avatar from public.profiles p
        where p.id <> auth.uid() and (p.pseudo::text ilike '%' || q || '%' or upper(p.code::text) = upper(trim(p_q)))
        order by p.pseudo limit 15) x), '[]'::jsonb),
    'groups', coalesce((select jsonb_agg(x) from (
        select g.id, g.name, g.is_public,
          exists(select 1 from public.group_members m where m.group_id = g.id and m.user_id = auth.uid() and not coalesce(m.banned, false)) as joined,
          exists(select 1 from public.sychat_join_requests r where r.group_id = g.id and r.user_id = auth.uid()) as pending
        from public.groups g
        where g.name::text ilike '%' || q || '%' order by g.name limit 15) x), '[]'::jsonb));
end $$;

create or replace function public.sychat_join(p_group uuid)
returns text language plpgsql security definer set search_path to 'public' as $$
declare open_group boolean;
begin
  if auth.uid() is null then raise exception 'Non connecté'; end if;
  select is_public into open_group from public.groups where id = p_group;
  if not found then raise exception 'Groupe introuvable'; end if;
  if exists(select 1 from public.group_members where group_id = p_group and user_id = auth.uid() and banned) then
    raise exception 'Tu as été exclu de ce groupe' using errcode='42501'; end if;
  if open_group then
    insert into public.group_members (group_id, user_id) values (p_group, auth.uid()) on conflict do nothing;
    return 'joined';
  end if;
  insert into public.sychat_join_requests (group_id, user_id) values (p_group, auth.uid()) on conflict do nothing;
  return 'asked';
end $$;

create or replace function public.sychat_join_list(p_group text)
returns jsonb language plpgsql security definer set search_path to 'public' as $$
begin
  if not coalesce(public.sychat_manages(p_group), false) then return '[]'::jsonb; end if;
  return coalesce((select jsonb_agg(jsonb_build_object('id', p.id, 'pseudo', p.pseudo) order by r.created_at)
    from public.sychat_join_requests r join public.profiles p on p.id = r.user_id
    where r.group_id::text = p_group), '[]'::jsonb);
end $$;

create or replace function public.sychat_join_answer(p_group text, p_user uuid, p_ok boolean)
returns void language plpgsql security definer set search_path to 'public' as $$
declare g uuid;
begin
  if not coalesce(public.sychat_manages(p_group), false) then raise exception 'Refusé' using errcode='42501'; end if;
  delete from public.sychat_join_requests where group_id::text = p_group and user_id = p_user returning group_id into g;
  if g is not null and p_ok then
    insert into public.group_members (group_id, user_id) values (g, p_user) on conflict do nothing;
  end if;
end $$;

revoke all on function public.sychat_search(text), public.sychat_join(uuid), public.sychat_join_list(text),
  public.sychat_join_answer(text,uuid,boolean) from public, anon;
grant execute on function public.sychat_search(text), public.sychat_join(uuid), public.sychat_join_list(text),
  public.sychat_join_answer(text,uuid,boolean) to authenticated;
notify pgrst, 'reload schema';
