-- Univers d'un personnage, d'une organisation, d'une arme, d'un pouvoir, d'une technique, d'une spécialité, d'un lieu ou d'une intrigue.
-- Un élément peut appartenir à plusieurs univers (références logiques vers le service catalog).
-- Sans choix de l'utilisateur (mode AUTO), l'appartenance est déduite des livres où l'élément apparaît ; NONE = « n'appartient à aucun univers ».
create table universe_links (
  workspace_id uuid not null,
  entity text not null check (entity in ('CHARACTER','WEAPON','POWER','TECHNIQUE','SPECIALTY','ORGANIZATION','PLACE','PLOTLINE')),
  entity_id uuid not null,
  universe_id uuid not null,
  primary key (entity, entity_id, universe_id)
);
create index on universe_links (workspace_id, entity);

create table universe_modes (
  workspace_id uuid not null,
  entity text not null check (entity in ('CHARACTER','WEAPON','POWER','TECHNIQUE','SPECIALTY','ORGANIZATION','PLACE','PLOTLINE')),
  entity_id uuid not null,
  mode text not null check (mode in ('AUTO','NONE')),
  primary key (entity, entity_id)
);

-- L'univers d'origine d'un personnage devient un univers choisi
insert into universe_links (workspace_id, entity, entity_id, universe_id)
select workspace_id, 'CHARACTER', id, origin_universe_id from characters where origin_universe_id is not null;
