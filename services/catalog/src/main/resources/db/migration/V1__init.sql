-- Service catalog : identité, espaces de travail, bibliothèque, manuscrits.
create table users (
  id uuid primary key,
  email text not null unique,
  password_hash text not null,
  display_name text not null,
  created_at timestamptz not null default now()
);

create table workspaces (
  id uuid primary key,
  name text not null,
  is_demo boolean not null default false,
  created_at timestamptz not null default now(),
  deleted_at timestamptz
);

create table workspace_members (
  workspace_id uuid not null references workspaces,
  user_id uuid not null references users,
  role text not null check (role in ('OWNER','AUTHOR','READER')),
  primary key (workspace_id, user_id)
);
create index on workspace_members (user_id);

create table universes (
  id uuid primary key,
  workspace_id uuid not null references workspaces,
  name text not null,
  description text,
  genre text,
  status text not null default 'ACTIF',
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  deleted_at timestamptz
);
create index on universes (workspace_id);

create table series (
  id uuid primary key,
  workspace_id uuid not null references workspaces,
  universe_id uuid references universes,
  title text not null,
  description text,
  genre text,
  synopsis text,
  writing_status text not null default 'BROUILLON',
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  deleted_at timestamptz
);
create index on series (workspace_id);
create index on series (universe_id);

-- Un livre indépendant n'a ni série ni univers, mais toujours un espace de travail.
create table books (
  id uuid primary key,
  workspace_id uuid not null references workspaces,
  universe_id uuid references universes,
  series_id uuid references series,
  title text not null,
  subtitle text,
  volume_number int,
  synopsis text,
  writing_status text not null default 'BROUILLON',
  reading_order int not null default 0,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  deleted_at timestamptz
);
create index on books (workspace_id);
create index on books (series_id);

create table parts (
  id uuid primary key,
  workspace_id uuid not null references workspaces,
  book_id uuid not null references books,
  parent_part_id uuid references parts,
  number int,
  title text not null,
  description text,
  position int not null default 0,
  deleted_at timestamptz
);
create index on parts (book_id);

create table chapters (
  id uuid primary key,
  workspace_id uuid not null references workspaces,
  book_id uuid not null references books,
  part_id uuid references parts,
  display_number text,
  title text not null,
  position int not null default 0,
  pov_character_id uuid,                -- référence logique vers le service characters
  narrative_label text,                 -- « Début d'été 2007 » : texte libre, jamais une date inventée
  narrative_sort_key int,               -- clé de tri narrative (année*10000 + ordre dans l'année), optionnelle
  summary text,
  writing_status text not null default 'BROUILLON',
  analysis_status text not null default 'AUCUNE',
  candidates_count int not null default 0,
  ambiguous_count int not null default 0,
  current_version_id uuid,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  deleted_at timestamptz
);
create index on chapters (book_id);
create index on chapters (workspace_id);

create table chapter_versions (
  id uuid primary key,
  workspace_id uuid not null references workspaces,
  chapter_id uuid not null references chapters,
  version_number int not null,
  word_count int not null,
  sha256 text not null,
  original_filename text,
  created_by uuid references users,
  created_at timestamptz not null default now(),
  unique (chapter_id, version_number)
);
alter table chapters add constraint fk_current_version
  foreign key (current_version_id) references chapter_versions deferrable initially deferred;

-- Le texte est stocké en blocs (paragraphes) : identifiants stables pour les ancres d'annotation.
create table chapter_blocks (
  id uuid primary key,
  version_id uuid not null references chapter_versions,
  position int not null,
  text text not null,
  text_hash text not null,
  unique (version_id, position)
);
create index on chapter_blocks using gin (to_tsvector('french', text));

create table outbox (
  id uuid primary key,
  event_type text not null,
  workspace_id uuid not null,
  body text not null,
  created_at timestamptz not null default now(),
  published_at timestamptz
);
create index on outbox (created_at) where published_at is null;

create table processed_messages (
  event_id uuid primary key,
  processed_at timestamptz not null default now()
);
