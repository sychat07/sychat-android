-- SyChat V20 : réactions, médias, personnalisation des groupes, Boosts.
-- Supabase > SQL Editor > coller > Run. Peut être relancé sans risque.

-- list_groups() peut renvoyer des lignes ou un tableau JSON
create or replace function public.sychat_groups()
returns setof jsonb language sql security definer set search_path = public as $$
  select jsonb_array_elements(case when jsonb_typeof(to_jsonb(x)) = 'array'
    then to_jsonb(x) else jsonb_build_array(to_jsonb(x)) end) from public.list_groups() x
$$;
create or replace function public.sychat_group_row(p_group text)
returns jsonb language sql security definer set search_path = public as $$
  select g from public.sychat_groups() g where g->>'id' = p_group limit 1
$$;
create or replace function public.sychat_member(p_group text)
returns boolean language sql security definer set search_path = public as $$
  select coalesce((public.sychat_group_row(p_group)->>'joined')::boolean, false)
$$;
create or replace function public.sychat_manages(p_group text)
returns boolean language sql security definer set search_path = public as $$
  select coalesce(public.sychat_group_row(p_group)->>'owner_id' = auth.uid()::text, false)
      or (public.sychat_is_admin() and public.sychat_member(p_group))
$$;
-- Conversation : p_<uid>_<uid> (privé) ou g_<groupe>
create or replace function public.sychat_can_conv(p_conv text)
returns boolean language sql security definer set search_path = public as $$
  select case
    when p_conv like 'p\_%' then auth.uid()::text in (split_part(p_conv,'_',2), split_part(p_conv,'_',3))
    when p_conv like 'g\_%' then public.sychat_member(substr(p_conv,3))
    else false end
$$;

create table if not exists public.sychat_reactions (
  conv text not null, msg text not null,
  user_id uuid not null references auth.users(id) on delete cascade,
  emoji text not null check (char_length(emoji) <= 8),
  primary key (conv, msg, user_id));
alter table public.sychat_reactions enable row level security;

create or replace function public.sychat_reactions_of(p_conv text)
returns jsonb language plpgsql security definer set search_path = public as $$
begin
  if not public.sychat_can_conv(p_conv) then raise exception 'Refusé' using errcode='42501'; end if;
  return coalesce((select jsonb_agg(jsonb_build_object('msg', r.msg, 'user', r.user_id, 'emoji', r.emoji,
      'pseudo', p.pseudo) order by r.msg, r.emoji, r.user_id)
    from public.sychat_reactions r left join public.profiles p on p.id = r.user_id
    where r.conv = p_conv), '[]'::jsonb);
end $$;

-- emoji vide = retirer sa réaction
create or replace function public.sychat_react(p_conv text, p_msg text, p_emoji text)
returns void language plpgsql security definer set search_path = public as $$
begin
  if not public.sychat_can_conv(p_conv) then raise exception 'Refusé' using errcode='42501'; end if;
  if p_emoji = '' then
    delete from public.sychat_reactions where conv=p_conv and msg=p_msg and user_id=auth.uid();
  else
    insert into public.sychat_reactions values (p_conv, p_msg, auth.uid(), p_emoji)
    on conflict (conv, msg, user_id) do update set emoji = excluded.emoji;
  end if;
end $$;

-- Médias privés (20 Mo maximum)
insert into storage.buckets (id, name, public, file_size_limit)
values ('sychat-media','sychat-media', false, 20971520) on conflict (id) do nothing;
drop policy if exists sychat_media_read on storage.objects;
create policy sychat_media_read on storage.objects for select to authenticated
  using (bucket_id = 'sychat-media' and public.sychat_can_conv(split_part(name,'/',1)));
drop policy if exists sychat_media_write on storage.objects;
create policy sychat_media_write on storage.objects for insert to authenticated
  with check (bucket_id = 'sychat-media' and public.sychat_can_conv(split_part(name,'/',1)));

-- Abonnements et Boosts
create table if not exists public.sychat_boosts (
  user_id uuid primary key references auth.users(id) on delete cascade,
  balance int not null default 0 check (balance >= 0),
  expires_at timestamptz, next_grant timestamptz);
create table if not exists public.sychat_price (
  id int primary key default 1 check (id = 1), price text not null default '2,99 €');
insert into public.sychat_price (id) values (1) on conflict do nothing;
create table if not exists public.sychat_group_style (
  group_id text primary key, name text, description text, avatar text, banner text,
  boosts int not null default 0);
create table if not exists public.sychat_group_tags (
  group_id text not null, user_id uuid not null references auth.users(id) on delete cascade,
  tag text not null check (char_length(tag) between 1 and 16),
  color1 text not null check (color1 ~ '^#[0-9A-Fa-f]{6}$'),
  color2 text check (color2 ~ '^#[0-9A-Fa-f]{6}$'),
  primary key (group_id, user_id));
alter table public.sychat_boosts enable row level security;
alter table public.sychat_price enable row level security;
alter table public.sychat_group_style enable row level security;
alter table public.sychat_group_tags enable row level security;

-- 2 Boosts par mois d'abonnement commencé, cumulables
create or replace function public.sychat_accrue(p_user uuid)
returns void language plpgsql security definer set search_path = public as $$
declare r public.sychat_boosts;
begin
  select * into r from public.sychat_boosts where user_id = p_user for update;
  if not found then return; end if;
  while r.next_grant is not null and r.next_grant <= now() and r.next_grant < r.expires_at loop
    r.balance := r.balance + 2;
    r.next_grant := r.next_grant + interval '1 month';
  end loop;
  update public.sychat_boosts set balance=r.balance, next_grant=r.next_grant where user_id=p_user;
end $$;

create or replace function public.sychat_boost_status(p_user uuid default null)
returns jsonb language plpgsql security definer set search_path = public as $$
declare u uuid := coalesce(p_user, auth.uid());
begin
  if u <> auth.uid() and not public.sychat_is_admin() then raise exception 'Refusé' using errcode='42501'; end if;
  perform public.sychat_accrue(u);
  return jsonb_build_object('price', (select price from public.sychat_price),
    'admin', public.sychat_is_admin(),
    'balance', coalesce((select balance from public.sychat_boosts where user_id=u),0),
    'expires', (select to_char(expires_at,'DD/MM/YYYY') from public.sychat_boosts where user_id=u and expires_at > now()));
end $$;

-- p_months > 0 : prolonge ; 0 : arrête ; null : inchangé. p_delta : ajoute ou retire des Boosts.
create or replace function public.sychat_admin_boost(p_user uuid, p_months int, p_delta int)
returns void language plpgsql security definer set search_path = public as $$
begin
  if not public.sychat_is_admin() then raise exception 'Réservé aux administrateurs' using errcode='42501'; end if;
  insert into public.sychat_boosts (user_id) values (p_user) on conflict do nothing;
  perform public.sychat_accrue(p_user);
  if p_months > 0 then
    update public.sychat_boosts set
      next_grant = case when expires_at > now() then next_grant else now() end,
      expires_at = greatest(coalesce(expires_at, now()), now()) + make_interval(months => p_months)
    where user_id = p_user;
  elsif p_months = 0 then
    update public.sychat_boosts set expires_at = null, next_grant = null where user_id = p_user;
  end if;
  update public.sychat_boosts set balance = greatest(0, balance + coalesce(p_delta,0)) where user_id = p_user;
  perform public.sychat_accrue(p_user);
end $$;

create or replace function public.sychat_set_price(p_price text)
returns void language plpgsql security definer set search_path = public as $$
begin
  if not public.sychat_is_admin() then raise exception 'Réservé aux administrateurs' using errcode='42501'; end if;
  update public.sychat_price set price = left(p_price, 20) where id = 1;
end $$;

create or replace function public.sychat_boost_group(p_group text, p_n int)
returns void language plpgsql security definer set search_path = public as $$
begin
  if not public.sychat_manages(p_group) or p_n < 1 then raise exception 'Refusé' using errcode='42501'; end if;
  if not public.sychat_is_admin() then
    perform public.sychat_accrue(auth.uid());
    update public.sychat_boosts set balance = balance - p_n where user_id = auth.uid() and balance >= p_n;
    if not found then raise exception 'Pas assez de Boosts'; end if;
  end if;
  insert into public.sychat_group_style (group_id, boosts) values (p_group, p_n)
  on conflict (group_id) do update set boosts = sychat_group_style.boosts + p_n;
end $$;

-- null = ne pas modifier
create or replace function public.sychat_set_style(p_group text, p_name text default null,
  p_description text default null, p_avatar text default null, p_banner text default null)
returns void language plpgsql security definer set search_path = public as $$
begin
  if not public.sychat_manages(p_group) then raise exception 'Refusé' using errcode='42501'; end if;
  if p_banner is not null and not public.sychat_is_admin()
     and coalesce((select boosts from public.sychat_group_style where group_id=p_group),0) < 10 then
    raise exception 'La bannière demande 10 Boosts';
  end if;
  if char_length(p_name) > 30 or char_length(p_description) > 200
     or char_length(p_avatar) > 100000 or char_length(p_banner) > 300000 then
    raise exception 'Valeur trop longue';
  end if;
  insert into public.sychat_group_style (group_id, name, description, avatar, banner)
  values (p_group, p_name, p_description, p_avatar, p_banner)
  on conflict (group_id) do update set
    name = coalesce(excluded.name, sychat_group_style.name),
    description = coalesce(excluded.description, sychat_group_style.description),
    avatar = coalesce(excluded.avatar, sychat_group_style.avatar),
    banner = coalesce(excluded.banner, sychat_group_style.banner);
end $$;

create or replace function public.sychat_set_tag(p_group text, p_user uuid, p_tag text, p_color1 text, p_color2 text)
returns void language plpgsql security definer set search_path = public as $$
begin
  if not public.sychat_manages(p_group) then raise exception 'Refusé' using errcode='42501'; end if;
  if p_tag = '' then
    delete from public.sychat_group_tags where group_id=p_group and user_id=p_user; return;
  end if;
  if p_color2 is not null and not public.sychat_is_admin()
     and coalesce((select boosts from public.sychat_group_style where group_id=p_group),0) < 3 then
    raise exception 'Le dégradé demande 3 Boosts';
  end if;
  insert into public.sychat_group_tags values (p_group, p_user, p_tag, p_color1, p_color2)
  on conflict (group_id, user_id) do update set tag=excluded.tag, color1=excluded.color1, color2=excluded.color2;
end $$;

create or replace function public.sychat_group_info(p_group text)
returns jsonb language plpgsql security definer set search_path = public as $$
begin
  if not public.sychat_member(p_group) then raise exception 'Refusé' using errcode='42501'; end if;
  return jsonb_build_object(
    'style', coalesce((select to_jsonb(s) from public.sychat_group_style s where group_id=p_group), '{}'::jsonb),
    'tags', coalesce((select jsonb_object_agg(user_id, to_jsonb(t)) from public.sychat_group_tags t where group_id=p_group), '{}'::jsonb),
    'manage', public.sychat_manages(p_group));
end $$;

create or replace function public.sychat_group_styles()
returns jsonb language sql security definer set search_path = public as $$
  select coalesce(jsonb_object_agg(s.group_id, jsonb_build_object('name', s.name, 'avatar', s.avatar)), '{}'::jsonb)
  from public.sychat_group_style s
  where exists (select 1 from public.sychat_groups() g where g->>'id' = s.group_id)
$$;

revoke all on function public.sychat_accrue(uuid), public.sychat_group_row(text), public.sychat_groups() from public, anon, authenticated;
do $$
declare f text;
begin
  for f in select p.oid::regprocedure::text from pg_proc p where p.pronamespace = 'public'::regnamespace
    and p.proname in ('sychat_member','sychat_manages','sychat_can_conv','sychat_reactions_of','sychat_react',
      'sychat_boost_status','sychat_admin_boost','sychat_set_price','sychat_boost_group','sychat_set_style',
      'sychat_set_tag','sychat_group_info','sychat_group_styles')
  loop
    execute 'revoke all on function ' || f || ' from public, anon';
    execute 'grant execute on function ' || f || ' to authenticated';
  end loop;
end $$;
notify pgrst, 'reload schema';
