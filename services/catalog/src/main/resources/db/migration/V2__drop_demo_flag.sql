-- La notion d'espace « démo » est abandonnée : tous les espaces sont des espaces réels.
alter table workspaces drop column if exists is_demo;
