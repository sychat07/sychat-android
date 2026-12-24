alter table public.profiles add column if not exists status_text text check (char_length(status_text) <= 80);
notify pgrst, 'reload schema';
