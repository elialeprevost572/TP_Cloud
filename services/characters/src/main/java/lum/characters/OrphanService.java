package lum.characters;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Événements et dates que plus rien n'utilise. Quand on supprime les relevés, rangs ou événements d'un personnage, l'événement nommé et
 * sa date restent en base ; ils faisaient croire qu'un moment était encore « utilisé ». Les tables qui y renvoient sont découvertes
 * dans le schéma (clés étrangères) : ajouter une table liée plus tard ne demande aucune modification ici.
 */
@Component
public class OrphanService {

    private final JdbcClient jdbc;
    private volatile String eventsUsed;
    private volatile String datesUsed;

    public OrphanService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    private String references(String target, String alias) {
        List<String> parts = new ArrayList<>();
        for (var r : jdbc.sql("""
                select cl.relname as tbl, a.attname as col from pg_constraint c
                  join pg_class cl on cl.oid = c.conrelid join pg_attribute a on a.attrelid = c.conrelid and a.attnum = any (c.conkey)
                where c.contype = 'f' and c.confrelid = (current_schema() || '.' || :t)::regclass
                """).param("t", target).query().listOfRows())
            parts.add("exists (select 1 from \"" + r.get("tbl") + "\" x where x.\"" + r.get("col") + "\" = " + alias + ".id)");
        return parts.isEmpty() ? "false" : String.join(" or ", parts);
    }

    private String eventsUsed() {
        if (eventsUsed == null) eventsUsed = references("events", "e");
        return eventsUsed;
    }

    /** Condition SQL « cette date est utilisée » : référencée par un fait, ou épinglée (date narrative d'un chapitre). */
    public String dateUsed(String alias) {
        if (datesUsed == null) datesUsed = references("narrative_dates", "§");
        return "(" + alias + ".pinned or " + datesUsed.replace("§", alias) + ")";
    }

    /** Supprime les événements puis les dates devenus inutiles de l'espace de travail. */
    public void purge(UUID w) {
        jdbc.sql("delete from events e where e.workspace_id = :w and not (" + eventsUsed() + ")").param("w", w).update();
        jdbc.sql("delete from narrative_dates d where d.workspace_id = :w and not " + dateUsed("d")).param("w", w).update();
    }
}
