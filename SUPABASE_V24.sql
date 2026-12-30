-- Tous les membres peuvent utiliser des boosts
create or replace function public.sychat_boost_group(p_group text, p_n integer)
returns void language plpgsql security definer set search_path to 'public' as $$
begin
  if not coalesce(public.sychat_member(p_group), false) or p_n is null or p_n < 1 then raise exception 'Refusé' using errcode='42501'; end if;
  if not public.sychat_is_admin() then
    perform public.sychat_accrue(auth.uid());
    update public.sychat_boosts set balance = balance - p_n where user_id = auth.uid() and balance >= p_n;
    if not found then raise exception 'Pas assez de Syras'; end if;
  end if;
  insert into public.sychat_group_style (group_id, boosts) values (p_group, p_n)
  on conflict (group_id) do update set boosts = sychat_group_style.boosts + p_n;
end $$;

-- Tag du groupe (dégradé à 3 Boosts)
alter table public.sychat_group_style
  add column if not exists tag text,
  add column if not exists tag_color1 text,
  add column if not exists tag_color2 text;

create or replace function public.sychat_set_group_tag(p_group text, p_tag text, p_color1 text, p_color2 text)
returns void language plpgsql security definer set search_path to 'public' as $$
begin
  if not coalesce(public.sychat_manages(p_group), false) then raise exception 'Refusé' using errcode='42501'; end if;
  if char_length(p_tag) > 6 or p_color1 !~ '^#[0-9A-Fa-f]{6}$' or p_color2 !~ '^#[0-9A-Fa-f]{6}$' then raise exception 'Valeur invalide'; end if;
  if p_color2 is not null and not public.sychat_is_admin()
     and coalesce((select boosts from public.sychat_group_style where group_id=p_group),0) < 3 then
    raise exception 'Le dégradé demande 3 Syras';
  end if;
  insert into public.sychat_group_style (group_id, tag, tag_color1, tag_color2) values (p_group, p_tag, p_color1, p_color2)
  on conflict (group_id) do update set tag=excluded.tag, tag_color1=excluded.tag_color1, tag_color2=excluded.tag_color2;
end $$;
revoke all on function public.sychat_set_group_tag(text,text,text,text) from public, anon;
grant execute on function public.sychat_set_group_tag(text,text,text,text) to authenticated;
notify pgrst, 'reload schema';
