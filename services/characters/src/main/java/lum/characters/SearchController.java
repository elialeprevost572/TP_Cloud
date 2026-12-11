package lum.characters;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import lum.common.ApiException;
import lum.common.Text;
import lum.common.WorkspaceContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Recherche globale (sans accents ni casse) dans les personnages et leurs alias, organisations, lieux, intrigues, armes, pouvoirs et techniques. */
@RestController
@RequestMapping("/api/characters")
public class SearchController {

    private final JdbcClient jdbc;

    public SearchController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/search")
    public List<Map<String, Object>> search(@RequestParam String q) {
        UUID w = WorkspaceContext.require().workspaceId();
        String n = Text.normalize(q == null ? "" : q);
        if (n.length() < 2) throw ApiException.badRequest("Saisissez au moins 2 caractères");
        return jdbc.sql("""
                select * from (
                  select 'CHARACTER' as type, c.id, c.display_name as label,
                         (select string_agg(a.value, ', ') from character_aliases a where a.character_id = c.id and a.normalized_value like '%' || :n || '%') as detail
                  from characters c
                  where c.workspace_id = :w and c.deleted_at is null
                    and (exists (select 1 from character_aliases a where a.character_id = c.id and a.is_active and a.normalized_value like '%' || :n || '%')
                         or lower(c.display_name) like '%' || lower(:q) || '%')
                  union all
                  select 'ORGANIZATION', id, name, org_type from organizations where workspace_id = :w and normalized_name like '%' || :n || '%'
                  union all
                  select 'PLACE', id, name, place_type from places where workspace_id = :w and normalized_name like '%' || :n || '%'
                  union all
                  select 'PLOTLINE', id, title, plot_type from plotlines where workspace_id = :w and deleted_at is null and lower(title) like '%' || lower(:q) || '%'
                  union all
                  select 'WEAPON', id, name, weapon_type from weapons where workspace_id = :w and normalized_name like '%' || :n || '%'
                  union all
                  select 'POWER', id, name, null from powers where workspace_id = :w and normalized_name like '%' || :n || '%'
                  union all
                  select 'TECHNIQUE', id, name, category from techniques where workspace_id = :w and normalized_name like '%' || :n || '%'
                ) t order by type, label limit 100
                """).param("w", w).param("n", n).param("q", q.strip()).query().listOfRows();
    }
}
