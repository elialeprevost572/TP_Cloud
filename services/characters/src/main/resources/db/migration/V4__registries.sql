-- Registres indépendants (armes, pouvoirs, techniques, spécialités) et leurs liaisons (cahier des charges §7.7 à 7.9).
alter table weapons add column material text;
alter table weapons add column appearance text;
alter table weapons add column properties text;
alter table weapons add column special_abilities text;
alter table weapons add column limitations text;
alter table weapons add column origin text;
alter table weapons add column creator text;

alter table powers add column domain text;
alter table powers add column origin text;
alter table powers add column conditions text;
alter table powers add column limitations text;
alter table powers add column effects text;
alter table powers add column nature text check (nature in ('PASSIF', 'ACTIF'));

alter table techniques add column effects text;
alter table techniques add column conditions text;
alter table techniques add column limitations text;
alter table techniques add column drawbacks text;
alter table techniques add column danger_level int check (danger_level between 0 and 5);

alter table specialties add column description text;

-- Possession d'une arme : plusieurs propriétaires successifs, mode d'acquisition, niveau de maîtrise
alter table weapon_ownership add column acquisition_mode text;
alter table weapon_ownership add column mastery_level text;

-- Pouvoir d'un personnage : acquisition (from_date_id), éveil, perte, maîtrise, restrictions individuelles
alter table character_powers add column awakened_date_id uuid references narrative_dates;
alter table character_powers add column lost_date_id uuid references narrative_dates;
alter table character_powers add column mastery_level text;
alter table character_powers add column restrictions text;

-- Utilisateurs d'une technique : identifiant propre pour pouvoir les corriger, première utilisation
alter table technique_users add column id uuid not null default gen_random_uuid();
alter table technique_users add column first_use_date_id uuid references narrative_dates;
alter table technique_users add column comment text;
create unique index technique_users_id_uq on technique_users (id);

alter table character_specialties add column id uuid not null default gen_random_uuid();
create unique index character_specialties_id_uq on character_specialties (id);

-- Une technique peut exiger des armes et des pouvoirs (tables d'association, jamais de listes dans une colonne)
create table technique_weapons (
  technique_id uuid not null references techniques on delete cascade,
  weapon_id uuid not null references weapons,
  primary key (technique_id, weapon_id)
);
create table technique_powers (
  technique_id uuid not null references techniques on delete cascade,
  power_id uuid not null references powers,
  primary key (technique_id, power_id)
);
