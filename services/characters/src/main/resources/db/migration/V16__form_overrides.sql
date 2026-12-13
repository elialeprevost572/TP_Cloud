-- Personnalisation des formulaires par univers, série ou tome :
--  - champs supplémentaires (custom_fields) rattachés à un univers, une série ou un tome ;
--  - réglages des champs existants (field_overrides) : masqués, renommés, ou à choix dans une liste de propositions fixes.
alter table custom_fields add column series_id uuid;
alter table custom_fields add column book_id uuid;
drop index custom_fields_unique;
create unique index custom_fields_unique on custom_fields (workspace_id, entity,
  coalesce(universe_id, '00000000-0000-0000-0000-000000000000'::uuid), coalesce(series_id, '00000000-0000-0000-0000-000000000000'::uuid),
  coalesce(book_id, '00000000-0000-0000-0000-000000000000'::uuid), key);
-- Le type d'élément n'est plus limité à une liste fixe (les formulaires de la biographie, des relations… s'y ajoutent)
alter table custom_fields drop constraint if exists custom_fields_entity_check;

create table field_overrides (
  id uuid primary key,
  workspace_id uuid not null,
  entity text not null,                          -- formulaire : WEAPON, POWER, CHARACTER, TRAIT…
  field_key text not null,                       -- champ existant (ex. material, gender, divineParent)
  scope_kind text not null check (scope_kind in ('GLOBAL','UNIVERSE','SERIES','BOOK')),
  scope_id uuid,                                 -- référence logique vers catalog (vide pour GLOBAL)
  hidden boolean not null default false,
  label text,                                    -- nom affiché (vide : nom d'origine)
  created_at timestamptz not null default now(),
  check ((scope_kind = 'GLOBAL') = (scope_id is null))
);
create unique index field_overrides_unique on field_overrides (workspace_id, entity, field_key, scope_kind, coalesce(scope_id, '00000000-0000-0000-0000-000000000000'::uuid));
create index on field_overrides (workspace_id, entity);

-- Propositions fixes d'un champ existant (liste à choix)
create table field_override_options (
  override_id uuid not null references field_overrides on delete cascade,
  value text not null,
  position int not null default 0,
  primary key (override_id, value)
);
