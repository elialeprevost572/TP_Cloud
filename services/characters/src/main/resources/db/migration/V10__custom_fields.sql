-- Champs personnalisés (définis par l'utilisateur, communs ou propres à un univers) et valeurs.
create table custom_fields (
  id uuid primary key,
  workspace_id uuid not null,
  universe_id uuid,                                   -- NULL : champ commun à tous les univers (référence logique vers catalog)
  entity text not null check (entity in ('CHARACTER','WEAPON','POWER','TECHNIQUE','SPECIALTY','ORGANIZATION','PLACE','PLOTLINE')),
  key text not null,
  label text not null,
  field_type text not null check (field_type in ('TEXT','LONG_TEXT','NUMBER','CHOICE','BOOLEAN')),
  position int not null default 0,
  created_at timestamptz not null default now()
);
create unique index custom_fields_unique on custom_fields (workspace_id, entity, coalesce(universe_id, '00000000-0000-0000-0000-000000000000'::uuid), key);
create index on custom_fields (workspace_id, entity);

-- Valeurs proposées pour un champ à choix (matériaux, domaines…), enrichies au fil de la saisie
create table custom_field_options (
  field_id uuid not null references custom_fields on delete cascade,
  value text not null,
  position int not null default 0,
  primary key (field_id, value)
);

create table custom_field_values (
  field_id uuid not null references custom_fields on delete cascade,
  entity_id uuid not null,
  workspace_id uuid not null,
  value text not null,
  primary key (field_id, entity_id)
);
create index on custom_field_values (workspace_id, entity_id);
