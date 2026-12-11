-- Abécédaire biographique (cahier des charges §8) : apparence évolutive, traits, évolution personnelle, citations.
alter table characters add column final_situation text;   -- rubrique 20 : situation finale

-- Traits : personnalité, qualités, défauts, habitudes, centres d'intérêt, peurs, motivations, objectifs, faiblesses
create table character_traits (
  id uuid primary key,
  workspace_id uuid not null,
  character_id uuid not null references characters,
  category text not null check (category in ('PERSONNALITE','QUALITE','DEFAUT','HABITUDE','INTERET','PEUR','MOTIVATION','OBJECTIF','FAIBLESSE')),
  label text not null,
  description text,
  intensity int check (intensity between 0 and 100),       -- facultative
  from_date_id uuid references narrative_dates,
  to_date_id uuid references narrative_dates,
  trigger_event text,                                      -- événement déclencheur
  validation_status text not null default 'CONFIRME',
  created_at timestamptz not null default now()
);
create index on character_traits (character_id);

-- Apparence physique : un relevé par période (l'apparence évolue au cours du temps)
create table character_physical (
  id uuid primary key,
  workspace_id uuid not null,
  character_id uuid not null references characters,
  from_date_id uuid references narrative_dates,
  height_cm int check (height_cm between 0 and 1000),
  weight_kg int check (weight_kg between 0 and 2000),
  eye_color text, hair_color text, build text, distinguishing_marks text, scars text, clothing_style text, accessories text, notes text,
  validation_status text not null default 'CONFIRME',
  created_at timestamptz not null default now()
);
create index on character_physical (character_id);

-- Évolution personnelle (rubrique 14) et événements déterminants (rubrique 15)
create table character_development (
  id uuid primary key,
  workspace_id uuid not null,
  character_id uuid not null references characters,
  kind text not null default 'EVOLUTION' check (kind in ('EVOLUTION','EVENEMENT_DETERMINANT')),
  date_id uuid references narrative_dates,
  description text not null,
  trigger_event text, consequences text, emotional_state text, current_goals text, motivation_changes text,
  validation_status text not null default 'CONFIRME',
  created_at timestamptz not null default now()
);
create index on character_development (character_id);

-- Citations (rubrique 18)
create table quotations (
  id uuid primary key,
  workspace_id uuid not null,
  character_id uuid not null references characters,
  text text not null,
  date_id uuid references narrative_dates,
  context text,
  validation_status text not null default 'CONFIRME',
  created_at timestamptz not null default now()
);
create index on quotations (character_id);
