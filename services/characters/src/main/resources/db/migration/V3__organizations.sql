-- Organisations (cahier des charges §7.2) : symbole et dates de création / dissolution.
alter table organizations add column symbol text;
alter table organizations add column founded_date_id uuid references narrative_dates;
alter table organizations add column dissolved_date_id uuid references narrative_dates;
