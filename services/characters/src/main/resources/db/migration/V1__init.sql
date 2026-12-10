-- Service characters : personnages, chronologie, Bingo Book. Chaque ligne métier porte workspace_id.
-- Les références vers catalog (livre, série, chapitre, univers) sont des UUID logiques : pas de clé étrangère inter-services.

create table narrative_dates (
  id uuid primary key,
  workspace_id uuid not null,
  year int not null,
  month smallint,
  day smallint,
  precision text not null check (precision in ('EXACT','MOIS','SAISON','ANNEE','PERIODE','INCONNU')),
  label text,                      -- « Début d'été », « Après Manhattan »
  ordinal int not null default 0 check (ordinal between 0 and 9999),  -- ordre explicite dans l'année
  sort_key int not null            -- année * 10000 + ordinal
);
create unique index narrative_dates_uq on narrative_dates (workspace_id, year, coalesce(label, ''));
create index on narrative_dates (workspace_id, sort_key);

create table characters (
  id uuid primary key,
  workspace_id uuid not null,
  origin_universe_id uuid,
  display_name text not null,
  normalized_name text not null,
  gender text,
  species text,
  birth_year int,
  importance int not null default 0 check (importance between 0 and 5),
  description text,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  deleted_at timestamptz
);
create index on characters (workspace_id, normalized_name);

-- Plusieurs prénoms et plusieurs noms sont possibles.
create table character_names (
  id uuid primary key,
  character_id uuid not null references characters,
  kind text not null check (kind in ('PRENOM','DEUXIEME_PRENOM','NOM')),
  value text not null,
  position int not null,
  unique (character_id, kind, position)
);

create table character_aliases (
  id uuid primary key,
  workspace_id uuid not null,
  character_id uuid not null references characters,
  value text not null,
  normalized_value text not null,
  category text not null default 'ALIAS',   -- PRENOM, NOM, NOM_COMPLET, SURNOM, NOM_DE_CODE, TITRE, ALIAS
  source text not null default 'MANUAL' check (source in ('NAMES','MANUAL')),
  language text,
  is_active boolean not null default true,
  unique (character_id, normalized_value)
);
create index on character_aliases (workspace_id, normalized_value);

create table character_books (
  character_id uuid not null references characters,
  workspace_id uuid not null,
  book_id uuid not null,
  series_id uuid,
  link_type text not null default 'MEMBER' check (link_type in ('MEMBER','MENTIONED')),
  primary key (character_id, book_id)
);
create index on character_books (workspace_id, series_id);

create table organizations (
  id uuid primary key,
  workspace_id uuid not null,
  name text not null,
  normalized_name text not null,
  org_type text not null default 'BUNGALOW',  -- BUNGALOW, FACTION, ARMEE, FAMILLE, DIVINITE, ...
  description text,
  parent_org_id uuid references organizations,
  unique (workspace_id, normalized_name, org_type)
);

-- Appartenances et filiations (parent divin, famille noble...) dans le temps
create table organization_memberships (
  id uuid primary key,
  workspace_id uuid not null,
  character_id uuid not null references characters,
  organization_id uuid not null references organizations,
  relation_kind text not null default 'AFFILIATION' check (relation_kind in ('AFFILIATION','PARENT')),
  role text,
  from_date_id uuid references narrative_dates,
  to_date_id uuid references narrative_dates,
  validation_status text not null default 'CONFIRME',
  comment text
);
create index on organization_memberships (character_id);

create table command_positions (
  id uuid primary key,
  workspace_id uuid not null,
  character_id uuid not null references characters,
  organization_id uuid references organizations,
  function text not null,
  from_date_id uuid references narrative_dates,
  to_date_id uuid references narrative_dates,
  validation_status text not null default 'CONFIRME',
  comment text
);
create index on command_positions (character_id);

-- Échelle de rangs modifiable : positions décimales, aucune énumération figée
create table ranking_systems (
  id uuid primary key,
  workspace_id uuid not null,
  name text not null,
  is_default boolean not null default false
);
create table ranks (
  id uuid primary key,
  ranking_system_id uuid not null references ranking_systems,
  code text not null,
  position numeric not null,
  description text,
  unique (ranking_system_id, code),
  unique (ranking_system_id, position)
);
create table events (
  id uuid primary key,
  workspace_id uuid not null,
  name text not null,
  description text,
  category text not null default 'AUTRE',  -- BATAILLE, DECES, DEFECTION, DEPART, RETOUR, SAUVETAGE, ...
  date_id uuid references narrative_dates,
  validation_status text not null default 'CONFIRME'
);
create index on events (workspace_id);
create table event_participants (
  event_id uuid not null references events,
  character_id uuid not null references characters,
  role text,
  comment text,
  primary key (event_id, character_id)
);
create table character_rank_history (
  id uuid primary key,
  workspace_id uuid not null,
  character_id uuid not null references characters,
  rank_id uuid not null references ranks,
  date_id uuid not null references narrative_dates,
  event_id uuid references events,
  validation_status text not null default 'CONFIRME',
  comment text
);
create index on character_rank_history (character_id);

-- Relevés : valeur inconnue = absence de ligne dans stat_values (jamais zéro). Pas de plafond global.
create table stat_systems (
  id uuid primary key,
  workspace_id uuid not null,
  name text not null,
  min_value numeric not null default 0,
  max_value numeric,
  is_default boolean not null default false
);
create table stat_indicators (
  id uuid primary key,
  stat_system_id uuid not null references stat_systems,
  code text not null,
  label text not null,
  position int not null,
  unique (stat_system_id, code)
);
create table stat_snapshots (
  id uuid primary key,
  workspace_id uuid not null,
  character_id uuid not null references characters,
  stat_system_id uuid not null references stat_systems,
  date_id uuid not null references narrative_dates,
  event_id uuid references events,
  age_stated int,
  observed_rank_id uuid references ranks,
  physical_state text,
  role_in_event text,
  comment text,
  validation_status text not null default 'CONFIRME',
  source_chapter_id uuid,
  created_at timestamptz not null default now()
);
create index on stat_snapshots (character_id);
create table stat_values (
  snapshot_id uuid not null references stat_snapshots on delete cascade,
  indicator_id uuid not null references stat_indicators,
  value numeric not null,
  primary key (snapshot_id, indicator_id)
);

create table rescues (
  id uuid primary key,
  workspace_id uuid not null,
  rescued_id uuid not null references characters,
  rescuer_id uuid not null references characters,
  date_id uuid references narrative_dates,
  event_id uuid references events,
  danger text,
  validation_status text not null default 'CONFIRME'
);
create index on rescues (rescued_id);
create index on rescues (rescuer_id);

create table weapons (
  id uuid primary key, workspace_id uuid not null, name text not null, normalized_name text not null,
  weapon_type text, description text, unique (workspace_id, normalized_name)
);
create table weapon_ownership (
  id uuid primary key, workspace_id uuid not null,
  weapon_id uuid not null references weapons, character_id uuid not null references characters,
  from_date_id uuid references narrative_dates, to_date_id uuid references narrative_dates,
  validation_status text not null default 'CONFIRME', comment text
);
create index on weapon_ownership (character_id);

create table powers (
  id uuid primary key, workspace_id uuid not null, name text not null, normalized_name text not null,
  description text, unique (workspace_id, normalized_name)
);
create table character_powers (
  id uuid primary key, workspace_id uuid not null,
  character_id uuid not null references characters, power_id uuid not null references powers,
  from_date_id uuid references narrative_dates, validation_status text not null default 'CONFIRME', comment text,
  unique (character_id, power_id)
);

create table techniques (
  id uuid primary key, workspace_id uuid not null, name text not null, normalized_name text not null,
  description text, category text, is_ultimate boolean not null default false,
  unique (workspace_id, normalized_name)
);
create table technique_users (
  technique_id uuid not null references techniques, character_id uuid not null references characters,
  first_mastery_date_id uuid references narrative_dates, validation_status text not null default 'CONFIRME',
  primary key (technique_id, character_id)
);

create table specialties (
  id uuid primary key, workspace_id uuid not null, name text not null, normalized_name text not null,
  unique (workspace_id, normalized_name)
);
create table character_specialties (
  character_id uuid not null references characters, specialty_id uuid not null references specialties,
  primary key (character_id, specialty_id)
);

-- Apparitions (narratif) : distinctes des mentions (textuel, service analysis)
create table appearance_types (code text primary key, label text not null);
insert into appearance_types(code, label) values
  ('P','Présence physique'),('D','Dialogue'),('POV','Point de vue narratif'),('C','Participation à un combat'),
  ('M','Mention'),('F','Flashback'),('R','Rêve ou vision'),('L','Lettre ou message'),('I','Illustration ou photographie');
create table character_appearances (
  id uuid primary key,
  workspace_id uuid not null,
  character_id uuid not null references characters,
  chapter_id uuid not null,
  book_id uuid,
  importance int not null default 0 check (importance between 0 and 5),
  description text,
  mention_count int not null default 0,
  validation_status text not null default 'CONFIRME',
  unique (character_id, chapter_id)
);
create table character_appearance_types (
  appearance_id uuid not null references character_appearances on delete cascade,
  type_code text not null references appearance_types,
  primary key (appearance_id, type_code)
);

create table outbox (
  id uuid primary key, event_type text not null, workspace_id uuid not null, body text not null,
  created_at timestamptz not null default now(), published_at timestamptz
);
create index on outbox (created_at) where published_at is null;
create table processed_messages (event_id uuid primary key, processed_at timestamptz not null default now());
