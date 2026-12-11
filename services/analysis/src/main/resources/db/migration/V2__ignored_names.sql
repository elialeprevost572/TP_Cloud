-- Noms que l'utilisateur a décidé d'ignorer dans la détection des personnages inconnus.
create table ignored_names (
  workspace_id uuid not null,
  normalized_name text not null,
  name text not null,
  created_at timestamptz not null default now(),
  primary key (workspace_id, normalized_name)
);
