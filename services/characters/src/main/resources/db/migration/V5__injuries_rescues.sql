-- Blessures (cahier des charges §7.10) : registre propre, en plus de l'état physique noté dans un relevé.
create table injuries (
  id uuid primary key,
  workspace_id uuid not null,
  character_id uuid not null references characters,
  date_id uuid references narrative_dates,
  injury_type text not null,
  location text,
  severity text check (severity in ('LEGERE', 'MODEREE', 'GRAVE', 'CRITIQUE')),
  consequences text,
  treatment text,
  healer_id uuid references characters,          -- personnage ayant prodigué les soins
  healed_date_id uuid references narrative_dates,
  permanent_effects text,
  validation_status text not null default 'CONFIRME',
  comment text,
  created_at timestamptz not null default now()
);
create index on injuries (character_id);

-- Sauvetages (§7.11) : conséquences et autres participants
alter table rescues add column consequences text;
create table rescue_participants (
  rescue_id uuid not null references rescues on delete cascade,
  character_id uuid not null references characters,
  role text,
  primary key (rescue_id, character_id)
);
