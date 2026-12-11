-- Lieux, intrigues, secrets (cahier des charges §5, §8) et indicateurs psychologiques (§8.4).

-- Lieux : registre indépendant, hiérarchique (un bâtiment dans une ville dans une région)
create table places (
  id uuid primary key,
  workspace_id uuid not null,
  name text not null,
  normalized_name text not null,
  place_type text,                                   -- VILLE, BATIMENT, REGION, CAMP, MONDE…
  description text,
  parent_id uuid references places,
  validation_status text not null default 'CONFIRME',
  created_at timestamptz not null default now(),
  unique (workspace_id, normalized_name)
);
create index on places (workspace_id);

create table character_places (
  id uuid primary key,
  workspace_id uuid not null,
  character_id uuid not null references characters,
  place_id uuid not null references places,
  relation text not null default 'SEJOUR' check (relation in ('NAISSANCE','RESIDENCE','SEJOUR','VISITE','DECES','AUTRE')),
  from_date_id uuid references narrative_dates,
  to_date_id uuid references narrative_dates,
  validation_status text not null default 'CONFIRME',
  created_at timestamptz not null default now()
);
create index on character_places (character_id);

-- Intrigues principales, secondaires ou personnelles
create table plotlines (
  id uuid primary key,
  workspace_id uuid not null,
  title text not null,
  plot_type text not null default 'SECONDAIRE' check (plot_type in ('PRINCIPALE','SECONDAIRE','PERSONNELLE')),
  status text not null default 'EN_COURS' check (status in ('EN_COURS','RESOLUE','ABANDONNEE','SUSPENDUE')),
  description text,
  start_date_id uuid references narrative_dates,
  end_date_id uuid references narrative_dates,
  validation_status text not null default 'CONFIRME',
  created_at timestamptz not null default now(),
  deleted_at timestamptz
);
create index on plotlines (workspace_id);
create table plotline_characters (
  plotline_id uuid not null references plotlines on delete cascade,
  character_id uuid not null references characters,
  role text,
  primary key (plotline_id, character_id)
);

-- Secrets : connus d'un personnage, révélés au lecteur à une date narrative (jamais avant en mode chronologique)
create table character_secrets (
  id uuid primary key,
  workspace_id uuid not null,
  character_id uuid not null references characters,
  title text not null,
  description text,
  known_by text,                                     -- qui connaît ce secret (texte libre)
  revealed_date_id uuid references narrative_dates,  -- NULL : pas (encore) révélé
  validation_status text not null default 'CONFIRME',
  created_at timestamptz not null default now()
);
create index on character_secrets (character_id);

-- Indicateurs psychologiques configurables (facultatifs, distincts des statistiques militaires)
create table psych_indicators (
  id uuid primary key,
  workspace_id uuid not null,
  code text not null,
  label text not null,
  position int not null,
  unique (workspace_id, code)
);
create table psych_snapshots (
  id uuid primary key,
  workspace_id uuid not null,
  character_id uuid not null references characters,
  date_id uuid references narrative_dates,
  event_text text,
  comment text,
  validation_status text not null default 'CONFIRME',
  created_at timestamptz not null default now()
);
create index on psych_snapshots (character_id);
create table psych_values (
  snapshot_id uuid not null references psych_snapshots on delete cascade,
  indicator_id uuid not null references psych_indicators,
  value int not null check (value between 0 and 100),
  primary key (snapshot_id, indicator_id)
);
