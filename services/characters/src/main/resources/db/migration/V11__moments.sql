-- Moments de l'année (« Début d'été », « Après la bataille »…) : bibliothèque libre et ordonnée de l'utilisateur.
-- L'ordre chronologique d'une date à l'intérieur de son année vient de l'ordinal du moment.
create table moments (
  id uuid primary key,
  workspace_id uuid not null,
  label text not null,
  ordinal int not null check (ordinal between 1 and 8999),
  created_at timestamptz not null default now()
);
create unique index moments_label_uq on moments (workspace_id, lower(label));
create index on moments (workspace_id, ordinal);

-- Reprise des moments déjà utilisés par des dates (ordinal le plus fréquent de chaque libellé), en évitant les ordinaux identiques
insert into moments (id, workspace_id, label, ordinal)
select gen_random_uuid(), workspace_id, label, greatest(1, least(8999, ordinal)) from (
  select distinct on (workspace_id, lower(label)) workspace_id, label, ordinal from (
    select workspace_id, label, ordinal, count(*) as n from narrative_dates where label is not null group by workspace_id, label, ordinal
  ) c order by workspace_id, lower(label), n desc, ordinal
) x;

-- Les dates déjà saisies suivent l'ordinal retenu pour leur moment
update narrative_dates d set ordinal = m.ordinal, sort_key = d.year * 10000 + m.ordinal
from moments m where m.workspace_id = d.workspace_id and lower(m.label) = lower(d.label) and d.ordinal <> m.ordinal;
