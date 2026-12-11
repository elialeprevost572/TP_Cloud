-- Réparation : des requêtes simultanées sur un espace neuf pouvaient créer plusieurs échelles de rangs / systèmes de
-- statistiques « par défaut », ce qui faisait échouer toutes les fiches de l'espace (« expected 1, actual 2 »).
-- On garde le système le plus utilisé (à égalité, le plus petit identifiant), on rattache à celui-ci tout ce qui
-- référençait les autres (rangs, relevés, valeurs), puis on supprime les doublons et on empêche leur retour.
do $$
declare
  w record; dup record; r record; i record; keeper uuid; target uuid;
begin
  for w in select workspace_id from ranking_systems where is_default group by workspace_id having count(*) > 1 loop
    select s.id into keeper from ranking_systems s where s.workspace_id = w.workspace_id and s.is_default
      order by (select count(*) from character_rank_history h join ranks x on x.id = h.rank_id where x.ranking_system_id = s.id)
             + (select count(*) from stat_snapshots n join ranks x on x.id = n.observed_rank_id where x.ranking_system_id = s.id) desc, s.id
      limit 1;
    for dup in select id from ranking_systems where workspace_id = w.workspace_id and is_default and id <> keeper loop
      for r in select id, code, description from ranks where ranking_system_id = dup.id loop
        select id into target from ranks where ranking_system_id = keeper and code = r.code;
        if target is null then
          target := gen_random_uuid();
          insert into ranks(id, ranking_system_id, code, position, description)
            values (target, keeper, r.code, (select coalesce(max(position), 0) + 10 from ranks where ranking_system_id = keeper), r.description);
        end if;
        update character_rank_history set rank_id = target where rank_id = r.id;
        update stat_snapshots set observed_rank_id = target where observed_rank_id = r.id;
      end loop;
      delete from ranks where ranking_system_id = dup.id;
      delete from ranking_systems where id = dup.id;
    end loop;
  end loop;

  for w in select workspace_id from stat_systems where is_default group by workspace_id having count(*) > 1 loop
    select s.id into keeper from stat_systems s where s.workspace_id = w.workspace_id and s.is_default
      order by (select count(*) from stat_snapshots n where n.stat_system_id = s.id) desc, s.id
      limit 1;
    for dup in select id from stat_systems where workspace_id = w.workspace_id and is_default and id <> keeper loop
      for i in select id, code, label from stat_indicators where stat_system_id = dup.id loop
        select id into target from stat_indicators where stat_system_id = keeper and code = i.code;
        if target is null then
          target := gen_random_uuid();
          insert into stat_indicators(id, stat_system_id, code, label, position)
            values (target, keeper, i.code, i.label, (select coalesce(max(position), 0) + 1 from stat_indicators where stat_system_id = keeper));
        end if;
        update stat_values set indicator_id = target where indicator_id = i.id;
      end loop;
      update stat_snapshots set stat_system_id = keeper where stat_system_id = dup.id;
      delete from stat_indicators where stat_system_id = dup.id;
      delete from stat_systems where id = dup.id;
    end loop;
  end loop;
end $$;

create unique index ranking_systems_one_default on ranking_systems (workspace_id) where is_default;
create unique index stat_systems_one_default on stat_systems (workspace_id) where is_default;
