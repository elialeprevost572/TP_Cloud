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
        // Relations, événements de relation et intrigues supprimés restent « masqués » en base : ils retenaient leurs dates et empêchaient de supprimer un moment
        jdbc.sql("delete from relationship_events where workspace_id = :w and deleted_at is not null").param("w", w).update();
        jdbc.sql("delete from relationships where workspace_id = :w and deleted_at is not null").param("w", w).update();
        jdbc.sql("delete from plotlines where workspace_id = :w and deleted_at is not null").param("w", w).update();
        jdbc.sql("delete from events e where e.workspace_id = :w and not (" + eventsUsed() + ")").param("w", w).update();
        jdbc.sql("delete from narrative_dates d where d.workspace_id = :w and not " + dateUsed("d")).param("w", w).update();
    }

    // ---- Éléments qui utilisent encore des dates (pour expliquer un refus de suppression, ou le forcer)

    public record Ref(String table, String column, boolean nullable, long count) {}

    private static final java.util.Map<String, String> LABELS = java.util.Map.ofEntries(
            java.util.Map.entry("stat_snapshots", "relevé(s) statistique(s)"), java.util.Map.entry("character_rank_history", "rang(s)"),
            java.util.Map.entry("events", "événement(s)"), java.util.Map.entry("organization_memberships", "appartenance(s) à une organisation"),
            java.util.Map.entry("command_positions", "commandement(s)"), java.util.Map.entry("weapon_ownership", "possession(s) d'arme"),
            java.util.Map.entry("character_powers", "pouvoir(s)"), java.util.Map.entry("technique_users", "technique(s)"),
            java.util.Map.entry("rescues", "sauvetage(s)"), java.util.Map.entry("injuries", "blessure(s)"),
            java.util.Map.entry("character_traits", "trait(s)"), java.util.Map.entry("character_physical", "apparence(s) physique(s)"),
            java.util.Map.entry("character_development", "évolution(s) ou événement(s) déterminant(s) de la biographie"),
            java.util.Map.entry("quotations", "citation(s)"), java.util.Map.entry("relationships", "relation(s)"),
            java.util.Map.entry("relationship_snapshots", "relevé(s) de relation"), java.util.Map.entry("relationship_events", "événement(s) de relation"),
            java.util.Map.entry("character_places", "lieu(x) d'un personnage"), java.util.Map.entry("plotlines", "intrigue(s)"),
            java.util.Map.entry("character_secrets", "secret(s)"), java.util.Map.entry("psych_snapshots", "relevé(s) psychologique(s)"),
            java.util.Map.entry("organizations", "organisation(s)"));

    /** Tables et colonnes qui référencent encore l'une de ces dates, avec le nombre de lignes concernées. */
    public List<Ref> references(List<UUID> dateIds) {
        List<Ref> out = new ArrayList<>();
        if (dateIds.isEmpty()) return out;
        for (var r : jdbc.sql("""
                select cl.relname as tbl, a.attname as col, not a.attnotnull as nullable from pg_constraint c
                  join pg_class cl on cl.oid = c.conrelid join pg_attribute a on a.attrelid = c.conrelid and a.attnum = any (c.conkey)
                where c.contype = 'f' and c.confrelid = (current_schema() || '.narrative_dates')::regclass
                """).query().listOfRows()) {
            String t = (String) r.get("tbl"), c = (String) r.get("col");
            long n = jdbc.sql("select count(*) from \"" + t + "\" where \"" + c + "\" in (:ids)").param("ids", dateIds).query(Long.class).single();
            if (n > 0) out.add(new Ref(t, c, Boolean.TRUE.equals(r.get("nullable")), n));
        }
        return out;
    }

    /** « 1 relation, 2 relevé(s) statistique(s) » : ce qui utilise encore ces dates. */
    public String describe(List<Ref> refs) {
        java.util.Map<String, Long> byTable = new java.util.LinkedHashMap<>();
        for (Ref r : refs) byTable.merge(r.table(), r.count(), Long::sum);
        return byTable.entrySet().stream().map(e -> e.getValue() + " " + LABELS.getOrDefault(e.getKey(), e.getKey())).collect(java.util.stream.Collectors.joining(", "));
    }

    /**
     * Libère ces dates : une date de début, de fin ou de création est simplement retirée (une relation perd sa date de début) ; un fait situé
     * à ce moment (relevé, rang, événement, évolution, blessure…) est supprimé, avec les événements nommés correspondants.
     */
    public void release(List<UUID> dateIds) {
        if (dateIds.isEmpty()) return;
        for (Ref r : references(dateIds)) {
            boolean placement = r.column().equals("date_id");   // la date qui situe le fait lui-même (relevé, événement, blessure…)
            if (r.nullable() && !placement) {
                // Début, fin, création… : le fait reste, sans cette date
                jdbc.sql("update \"" + r.table() + "\" set \"" + r.column() + "\" = null where \"" + r.column() + "\" in (:ids)").param("ids", dateIds).update();
            } else if (r.table().equals("events")) {
                List<UUID> events = jdbc.sql("select id from events where date_id in (:ids)").param("ids", dateIds).query(UUID.class).list();
                if (events.isEmpty()) continue;
                jdbc.sql("delete from event_participants where event_id in (:e)").param("e", events).update();
                // Les relevés, rangs et autres faits qui y étaient rattachés gardent leur date mais perdent le lien
                for (var f : jdbc.sql("""
                        select cl.relname as tbl, a.attname as col from pg_constraint c
                          join pg_class cl on cl.oid = c.conrelid join pg_attribute a on a.attrelid = c.conrelid and a.attnum = any (c.conkey)
                        where c.contype = 'f' and c.confrelid = (current_schema() || '.events')::regclass and cl.relname <> 'event_participants'
                        """).query().listOfRows())
                    jdbc.sql("update \"" + f.get("tbl") + "\" set \"" + f.get("col") + "\" = null where \"" + f.get("col") + "\" in (:e)").param("e", events).update();
                jdbc.sql("delete from events where id in (:e)").param("e", events).update();
            } else {
                jdbc.sql("delete from \"" + r.table() + "\" where \"" + r.column() + "\" in (:ids)").param("ids", dateIds).update();
            }
        }
    }
}
