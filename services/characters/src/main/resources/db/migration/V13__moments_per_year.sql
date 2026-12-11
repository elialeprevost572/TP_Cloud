-- Les moments deviennent une simple bibliothèque de NOMS ; leur place chronologique se règle année par année
-- (« Arrivée au camp » peut venir au début de 2006 et en fin d'année 2007). L'ordre vit dans narrative_dates.ordinal.
alter table moments alter column ordinal drop not null;
-- Une date « épinglée » est utilisée hors de ce service (date narrative d'un chapitre du catalog) : elle ne doit pas être nettoyée.
alter table narrative_dates add column pinned boolean not null default false;

-- Nettoyage des événements et dates qui ne servent plus à rien (relevés, rangs, etc. supprimés à la main : leurs dates restaient marquées)
do $$
declare r record; cond text := '';
begin
  for r in select cl.relname as tbl, a.attname as col from pg_constraint c
             join pg_class cl on cl.oid = c.conrelid join pg_attribute a on a.attrelid = c.conrelid and a.attnum = any (c.conkey)
           where c.contype = 'f' and c.confrelid = (current_schema() || '.events')::regclass loop
    cond := cond || format(' and not exists (select 1 from %I x where x.%I = e.id)', r.tbl, r.col);
  end loop;
  execute 'delete from events e where true' || cond;

  cond := '';
  for r in select cl.relname as tbl, a.attname as col from pg_constraint c
             join pg_class cl on cl.oid = c.conrelid join pg_attribute a on a.attrelid = c.conrelid and a.attnum = any (c.conkey)
           where c.contype = 'f' and c.confrelid = (current_schema() || '.narrative_dates')::regclass loop
    cond := cond || format(' and not exists (select 1 from %I x where x.%I = d.id)', r.tbl, r.col);
  end loop;
  execute 'delete from narrative_dates d where not d.pinned' || cond;
end $$;
