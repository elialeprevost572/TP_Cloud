-- Un livre ou une série peut appartenir à plusieurs univers (ou à aucun). Les liens remplacent la colonne universe_id.
create table series_universes (
  series_id uuid not null references series on delete cascade,
  universe_id uuid not null references universes,
  primary key (series_id, universe_id)
);
create table book_universes (
  book_id uuid not null references books on delete cascade,
  universe_id uuid not null references universes,
  primary key (book_id, universe_id)
);
create index on series_universes (universe_id);
create index on book_universes (universe_id);

-- AUTO : sans univers choisi, l'appartenance se déduit (un livre reprend les univers de sa série ; une série ceux de ses livres).
-- NONE : « n'appartient à aucun univers », même si la déduction en trouverait un.
alter table series add column universe_mode text not null default 'AUTO' check (universe_mode in ('AUTO', 'NONE'));
alter table books add column universe_mode text not null default 'AUTO' check (universe_mode in ('AUTO', 'NONE'));

insert into series_universes (series_id, universe_id) select id, universe_id from series where universe_id is not null;
insert into book_universes (book_id, universe_id) select id, universe_id from books where universe_id is not null;

alter table series drop column universe_id;
alter table books drop column universe_id;
