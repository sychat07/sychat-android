create table if not exists public.sychat_keys (
  user_id uuid primary key references auth.users(id) on delete cascade,
  pub text not null check (char_length(pub) < 300));
alter table public.sychat_keys enable row level security;
drop policy if exists keys_read on public.sychat_keys;
create policy keys_read on public.sychat_keys for select to authenticated using (true);
drop policy if exists keys_add on public.sychat_keys;
create policy keys_add on public.sychat_keys for insert to authenticated with check (user_id = auth.uid());
drop policy if exists keys_change on public.sychat_keys;
create policy keys_change on public.sychat_keys for update to authenticated using (user_id = auth.uid()) with check (user_id = auth.uid());
grant select, insert, update on public.sychat_keys to authenticated;
notify pgrst, 'reload schema';
