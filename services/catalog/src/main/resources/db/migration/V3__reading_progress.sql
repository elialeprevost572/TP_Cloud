-- Progression de lecture : le dernier chapitre ouvert par chaque utilisateur dans chaque livre (cahier des charges §10.5).
create table reading_progress (
  user_id uuid not null references users,
  book_id uuid not null references books,
  workspace_id uuid not null,
  chapter_id uuid not null references chapters,
  updated_at timestamptz not null default now(),
  primary key (user_id, book_id)
);
create index on reading_progress (user_id, updated_at desc);
