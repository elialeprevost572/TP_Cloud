-- Service analysis : copie locale du dictionnaire et des textes, suggestions, mentions confirmées.

-- Copie locale des alias (alimentée par CharacterDictionaryChanged) : l'analyse ne dépend pas de characters à chaud.
create table dictionary_entries (
  workspace_id uuid not null,
  character_id uuid not null,
  display_name text not null,
  value text not null,
  normalized_value text not null,
  category text not null,
  primary key (character_id, normalized_value)
);
create index on dictionary_entries (workspace_id, normalized_value);

create table chapter_versions (
  version_id uuid primary key,
  chapter_id uuid not null,
  workspace_id uuid not null,
  book_id uuid,
  series_id uuid,
  title text,
  received_at timestamptz not null default now()
);
create index on chapter_versions (chapter_id, received_at desc);

create table chapter_blocks (
  block_id uuid primary key,
  version_id uuid not null references chapter_versions,
  position int not null,
  text text not null,
  text_hash text not null
);
create index on chapter_blocks (version_id, position);

create table analysis_runs (
  id uuid primary key,
  workspace_id uuid not null,
  chapter_id uuid not null,
  version_id uuid not null references chapter_versions,
  started_at timestamptz not null default now(),
  finished_at timestamptz,
  candidates_count int not null default 0,
  ambiguous_count int not null default 0
);
create index on analysis_runs (chapter_id, started_at desc);

create table detection_candidates (
  id uuid primary key,
  run_id uuid not null references analysis_runs,
  workspace_id uuid not null,
  chapter_id uuid not null,
  version_id uuid not null,
  block_id uuid not null,
  block_hash text not null,
  start_offset int not null,
  end_offset int not null,
  quote text not null,
  prefix text not null,
  suffix text not null,
  matched_alias text not null,
  confidence numeric(4,3) not null,
  status text not null check (status in ('SUGGERE','AMBIGU','A_REVOIR','CONFIRME','REJETE')),
  suggested_character_id uuid,
  resolved_character_id uuid,
  origin text not null default 'REGLES' check (origin in ('REGLES','MANUEL','REANCRAGE')),
  decided_by uuid,
  decided_at timestamptz
);
create index on detection_candidates (run_id);
create index on detection_candidates (chapter_id, status);

create table candidate_options (
  candidate_id uuid not null references detection_candidates on delete cascade,
  character_id uuid not null,
  score numeric(4,3) not null,
  primary key (candidate_id, character_id)
);

-- Occurrences textuelles confirmées (distinctes des apparitions narratives, gérées par characters)
create table mention_occurrences (
  id uuid primary key,
  candidate_id uuid not null unique references detection_candidates on delete cascade,
  workspace_id uuid not null,
  chapter_id uuid not null,
  version_id uuid not null,
  block_id uuid not null,
  start_offset int not null,
  end_offset int not null,
  quote text not null,
  character_id uuid not null,
  created_at timestamptz not null default now()
);
create index on mention_occurrences (chapter_id, character_id);
create index on mention_occurrences (workspace_id, character_id);

create table outbox (
  id uuid primary key, event_type text not null, workspace_id uuid not null, body text not null,
  created_at timestamptz not null default now(), published_at timestamptz
);
create index on outbox (created_at) where published_at is null;
create table processed_messages (event_id uuid primary key, processed_at timestamptz not null default now());
