alter table public.profiles add column if not exists status_text text check (char_length(status_text) <= 80);
grant select (status_text), update (status_text) on public.profiles to authenticated;
notify pgrst, 'reload schema';
