-- Boutons "modérateur" du panneau admin
create or replace function public.sychat_set_moderator(p_user uuid, p_on boolean)
returns void language plpgsql security definer set search_path = public as $$
begin
  if not public.sychat_is_admin() then
    raise exception 'Réservé aux administrateurs' using errcode = '42501';
  end if;
  if p_on then
    update public.user_roles set role = 'moderator' where user_id = p_user and role::text <> 'admin';
    if not found and not exists (select 1 from public.user_roles where user_id = p_user) then
      insert into public.user_roles (user_id, role) values (p_user, 'moderator');
    end if;
  else
    delete from public.user_roles where user_id = p_user and role::text = 'moderator';
  end if;
end $$;
revoke all on function public.sychat_set_moderator(uuid, boolean) from public, anon;
grant execute on function public.sychat_set_moderator(uuid, boolean) to authenticated;
notify pgrst, 'reload schema';
