-- SyChat V22 : demandes de Boost. A lancer après V20.
create table if not exists public.sychat_requests (
  id bigint generated always as identity primary key,
  user_id uuid not null references auth.users(id) on delete cascade,
  requester uuid not null references auth.users(id) on delete cascade,
  status text not null default 'pending',
  created_at timestamptz not null default now());
alter table public.sychat_requests enable row level security;

create or replace function public.sychat_request_boost(p_code text)
returns void language plpgsql security definer set search_path = public as $$
declare target uuid;
begin
  if auth.uid() is null then raise exception 'Non connecté'; end if;
  select id into target from public.profiles where upper(code::text) = upper(trim(p_code)) limit 1;
  if target is null then raise exception 'ID introuvable'; end if;
  if not exists (select 1 from public.sychat_requests
      where user_id = target and requester = auth.uid() and status = 'pending') then
    if (select count(*) from public.sychat_requests where requester = auth.uid() and status = 'pending') >= 5 then
      raise exception 'Trop de demandes en attente';
    end if;
    insert into public.sychat_requests (user_id, requester) values (target, auth.uid());
  end if;
end $$;

create or replace function public.sychat_requests_list()
returns jsonb language plpgsql security definer set search_path = public as $$
begin
  if not public.sychat_is_admin() then raise exception 'Réservé aux administrateurs' using errcode='42501'; end if;
  return coalesce((select jsonb_agg(jsonb_build_object('id', r.id, 'pseudo', p.pseudo, 'code', p.code,
      'from_pseudo', q.pseudo, 'date', to_char(r.created_at,'DD/MM HH24:MI')) order by r.created_at)
    from public.sychat_requests r
    join public.profiles p on p.id = r.user_id
    join public.profiles q on q.id = r.requester
    where r.status = 'pending'), '[]'::jsonb);
end $$;

create or replace function public.sychat_request_done(p_id bigint, p_ok boolean)
returns void language plpgsql security definer set search_path = public as $$
declare target uuid;
begin
  if not public.sychat_is_admin() then raise exception 'Réservé aux administrateurs' using errcode='42501'; end if;
  update public.sychat_requests set status = case when p_ok then 'done' else 'refused' end
    where id = p_id and status = 'pending' returning user_id into target;
  if target is not null and p_ok then perform public.sychat_admin_boost(target, 1, 0); end if;
end $$;

revoke all on function public.sychat_request_boost(text), public.sychat_requests_list(),
  public.sychat_request_done(bigint, boolean) from public, anon;
grant execute on function public.sychat_request_boost(text), public.sychat_requests_list(),
  public.sychat_request_done(bigint, boolean) to authenticated;
notify pgrst, 'reload schema';
