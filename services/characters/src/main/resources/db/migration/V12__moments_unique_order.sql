-- Les moments repris par V11 pouvaient partager le même ordinal (moments saisis sans ordre). On les renumérote avec des écarts réguliers
-- en conservant l'ordre existant (à égalité, l'ordre alphabétique) ; l'utilisateur les réordonne ensuite avec ↑ ↓.
with ranked as (
  select id, workspace_id,
         row_number() over (partition by workspace_id order by ordinal, lower(label)) as rn,
         count(*) over (partition by workspace_id) as n
  from moments
)
update moments m set ordinal = least(8999, r.rn * greatest(1, least(100, 8900 / (r.n + 1))))
from ranked r where r.id = m.id;

update narrative_dates d set ordinal = m.ordinal, sort_key = d.year * 10000 + m.ordinal
from moments m where m.workspace_id = d.workspace_id and lower(m.label) = lower(d.label) and d.ordinal <> m.ordinal;
