-- Relations entre personnages (cahier des charges §9).
-- Une relation commune par couple et par type ; les sentiments de A envers B et de B envers A sont des relevés séparés.
-- Un indicateur non renseigné est NULL (inconnu), jamais 0.

create table relationships (
  id uuid primary key,
  workspace_id uuid not null,
  character_a_id uuid not null references characters,
  character_b_id uuid not null references characters,
  kind text not null,                                   -- AMITIE, RIVALITE, MENTORAT… (liste libre et configurable)
  visibility text not null default 'PUBLIQUE' check (visibility in ('PUBLIQUE','SECRETE')),
  state text not null default 'ACTIVE' check (state in ('ACTIVE','ROMPUE','CONFLICTUELLE','TERMINEE')),
  reciprocal boolean not null default true,             -- false : relation à sens unique (A vers B seulement)
  from_date_id uuid references narrative_dates,
  to_date_id uuid references narrative_dates,
  description text,
  validation_status text not null default 'CONFIRME',
  created_at timestamptz not null default now(),
  deleted_at timestamptz,
  check (character_a_id <> character_b_id)
);
create index on relationships (workspace_id);
create index on relationships (character_a_id);
create index on relationships (character_b_id);
-- Un seul enregistrement par couple (non ordonné) et par type
create unique index relationships_pair_kind on relationships
  (workspace_id, least(character_a_id, character_b_id), greatest(character_a_id, character_b_id), kind) where deleted_at is null;

create table relationship_snapshots (
  id uuid primary key,
  workspace_id uuid not null,
  relationship_id uuid not null references relationships on delete cascade,
  source_id uuid not null references characters,        -- qui ressent
  target_id uuid not null references characters,        -- envers qui
  date_id uuid references narrative_dates,
  event_id uuid references events,
  att int check (att between 0 and 100),                -- attachement
  con int check (con between 0 and 100),                -- confiance
  res int check (res between 0 and 100),                -- respect
  loy int check (loy between 0 and 100),                -- loyauté
  ten int check (ten between 0 and 100),                -- tension
  amo int check (amo between 0 and 100),                -- amour romantique
  dep int check (dep between 0 and 100),                -- dépendance
  com int check (com between 0 and 100),                -- complémentarité
  description text,
  chapter_id uuid,                                      -- référence logique vers catalog
  validation_status text not null default 'CONFIRME',
  created_at timestamptz not null default now()
);
create index on relationship_snapshots (relationship_id);

-- Événements relationnels : concernent plusieurs personnages et plusieurs relations
create table relationship_events (
  id uuid primary key,
  workspace_id uuid not null,
  kind text not null,                                   -- PREMIERE_RENCONTRE, RAPPROCHEMENT, DECLARATION, RUPTURE, TRAHISON…
  date_id uuid references narrative_dates,
  description text,
  chapter_id uuid,
  validation_status text not null default 'CONFIRME',
  created_at timestamptz not null default now(),
  deleted_at timestamptz
);
create index on relationship_events (workspace_id);
create table relationship_event_characters (
  event_id uuid not null references relationship_events on delete cascade,
  character_id uuid not null references characters,
  primary key (event_id, character_id)
);
create table relationship_event_links (
  event_id uuid not null references relationship_events on delete cascade,
  relationship_id uuid not null references relationships on delete cascade,
  primary key (event_id, relationship_id)
);
