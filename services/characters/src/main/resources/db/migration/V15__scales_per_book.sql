-- Échelles, statistiques et moments propres à un tome ou à une série.
-- Les données existantes restent dans l'échelle globale (série et tome vides) ; un tome ou une série la remplace en la personnalisant.

-- Échelle de rangs et système de statistiques : un par périmètre (global, une série, un tome). Références logiques vers catalog.
alter table ranking_systems add column series_id uuid;
alter table ranking_systems add column book_id uuid;
alter table stat_systems add column series_id uuid;
alter table stat_systems add column book_id uuid;
create unique index ranking_systems_one_per_scope on ranking_systems (workspace_id, coalesce(series_id, '00000000-0000-0000-0000-000000000000'::uuid), coalesce(book_id, '00000000-0000-0000-0000-000000000000'::uuid)) where not is_default;
create unique index stat_systems_one_per_scope on stat_systems (workspace_id, coalesce(series_id, '00000000-0000-0000-0000-000000000000'::uuid), coalesce(book_id, '00000000-0000-0000-0000-000000000000'::uuid)) where not is_default;
alter table ranking_systems add check (is_default = (series_id is null and book_id is null));
alter table stat_systems add check (is_default = (series_id is null and book_id is null));

-- Dates narratives : « 2007 — Bataille de Manhattan » du tome 1 n'est pas celle du tome 2 (book_id vide : sans tome)
alter table narrative_dates add column book_id uuid;
drop index narrative_dates_uq;
create unique index narrative_dates_uq on narrative_dates (workspace_id, coalesce(book_id, '00000000-0000-0000-0000-000000000000'::uuid), year, coalesce(label, ''));
create index on narrative_dates (workspace_id, book_id);

-- Noms de moments : propres à chaque tome (sans tome : bibliothèque globale existante)
alter table moments add column book_id uuid;
drop index moments_label_uq;
create unique index moments_label_uq on moments (workspace_id, coalesce(book_id, '00000000-0000-0000-0000-000000000000'::uuid), lower(label));
