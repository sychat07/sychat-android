-- SyChat V21 : modifier et supprimer les messages. A lancer après V20.
create table if not exists public.sychat_edits (
  conv text not null, msg text not null,
  user_id uuid not null references auth.users(id) on delete cascade,
  content text not null default '' check (char_length(content) <= 4000),
  deleted boolean not null default false,
  manager boolean not null default false,
  primary key (conv, msg, user_id));
alter table public.sychat_edits enable row level security;

create or replace function public.sychat_edit(p_conv text, p_msg text, p_content text, p_deleted boolean)
returns void language plpgsql security definer set search_path = public as $$
declare boss boolean := false;
begin
  if not public.sychat_can_conv(p_conv) then raise exception 'Refusé' using errcode='42501'; end if;
  if p_conv like 'g\_%' then boss := public.sychat_manages(substr(p_conv,3)); end if;
  insert into public.sychat_edits values (p_conv, p_msg, auth.uid(), p_content, p_deleted, boss)
  on conflict (conv, msg, user_id) do update
    set content = excluded.content, deleted = excluded.deleted, manager = excluded.manager;
end $$;

create or replace function public.sychat_edits_of(p_conv text)
returns jsonb language plpgsql security definer set search_path = public as $$
begin
  if not public.sychat_can_conv(p_conv) then raise exception 'Refusé' using errcode='42501'; end if;
  return coalesce((select jsonb_agg(jsonb_build_object('msg', msg, 'user', user_id, 'content', content,
      'deleted', deleted, 'manager', manager) order by msg, user_id)
    from public.sychat_edits where conv = p_conv), '[]'::jsonb);
end $$;

revoke all on function public.sychat_edit(text,text,text,boolean), public.sychat_edits_of(text) from public, anon;
grant execute on function public.sychat_edit(text,text,text,boolean), public.sychat_edits_of(text) to authenticated;

drop policy if exists sychat_media_delete on storage.objects;
create policy sychat_media_delete on storage.objects for delete to authenticated
  using (bucket_id = 'sychat-media' and owner_id = auth.uid()::text);
notify pgrst, 'reload schema';
