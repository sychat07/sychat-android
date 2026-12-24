-- Sychat: conservation de la suppression d'une conversation sur le compte courant.
-- À exécuter une seule fois dans Supabase > SQL Editor.

create table if not exists public.conversation_hidden (
  user_id uuid not null references auth.users(id) on delete cascade,
  other_user_id uuid not null references auth.users(id) on delete cascade,
  hidden_at timestamptz not null default now(),
  constraint conversation_hidden_not_self check (user_id <> other_user_id)
);

create unique index if not exists conversation_hidden_user_other_uidx
  on public.conversation_hidden (user_id, other_user_id);

alter table public.conversation_hidden enable row level security;

drop policy if exists conversation_hidden_select_own on public.conversation_hidden;
create policy conversation_hidden_select_own
  on public.conversation_hidden for select
  using (auth.uid() = user_id);

drop policy if exists conversation_hidden_insert_own on public.conversation_hidden;
create policy conversation_hidden_insert_own
  on public.conversation_hidden for insert
  with check (auth.uid() = user_id);

drop policy if exists conversation_hidden_update_own on public.conversation_hidden;
create policy conversation_hidden_update_own
  on public.conversation_hidden for update
  using (auth.uid() = user_id)
  with check (auth.uid() = user_id);

drop policy if exists conversation_hidden_delete_own on public.conversation_hidden;
create policy conversation_hidden_delete_own
  on public.conversation_hidden for delete
  using (auth.uid() = user_id);
