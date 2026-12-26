create or replace function public.sychat_role_edit(p_group text, p_old text, p_name text, p_color1 text, p_color2 text)
returns void language plpgsql security definer set search_path to 'public' as $$
begin
  if not coalesce(public.sychat_manages(p_group), false) then raise exception 'Refusé' using errcode='42501'; end if;
  if coalesce(char_length(trim(p_name)), 0) not between 1 and 16 or p_color1 !~ '^#[0-9A-Fa-f]{6}$' or p_color2 !~ '^#[0-9A-Fa-f]{6}$' then raise exception 'Valeur invalide'; end if;
  if p_color2 is not null and not public.sychat_is_admin()
     and coalesce((select boosts from public.sychat_group_style where group_id::text = p_group), 0) < 3 then
    raise exception 'Le dégradé demande 3 Boosts';
  end if;
  update public.sychat_custom_roles set name = trim(p_name), color1 = p_color1, color2 = p_color2 where group_id = p_group and name = p_old;
  update public.sychat_group_tags set tag = trim(p_name), color1 = p_color1, color2 = p_color2 where group_id::text = p_group and tag = p_old;
end $$;
revoke all on function public.sychat_role_edit(text,text,text,text,text) from public, anon;
grant execute on function public.sychat_role_edit(text,text,text,text,text) to authenticated;
notify pgrst, 'reload schema';
