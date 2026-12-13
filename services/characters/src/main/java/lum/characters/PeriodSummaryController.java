package lum.characters;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lum.common.WorkspaceContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Bilan d'une période (un tome, une partie, un chapitre) pour les personnages du périmètre : rang au début et à la fin, changements de rang,
 * nombre de relevés, derniers relevés et événements. Sert à étudier rangs, statistiques et événements tome par tome.
 */
@RestController
@RequestMapping("/api/characters/period-summary")
public class PeriodSummaryController {

    private final JdbcClient jdbc;
    private final ScopeService scopes;
    private final BingoBookService bingo;

    public PeriodSummaryController(JdbcClient jdbc, ScopeService scopes, BingoBookService bingo) {
        this.jdbc = jdbc;
        this.scopes = scopes;
        this.bingo = bingo;
    }

    private String rankAt(UUID c, Integer before, Integer upTo) {
        // Dernier rang daté strictement avant `before`, ou jusqu'à `upTo` inclus ; les égalités se départagent par la position dans l'échelle
        return jdbc.sql("""
                select r.code from character_rank_history h join ranks r on r.id = h.rank_id join narrative_dates d on d.id = h.date_id
                where h.character_id = :c and (cast(:b as int) is null or d.sort_key < :b) and (cast(:u as int) is null or d.sort_key <= :u)
                order by d.sort_key desc, r.position desc limit 1
                """).param("c", c).param("b", before).param("u", upTo).query(String.class).optional().orElse(null);
    }

    /** Rang en vigueur au début de la période : le dernier rang antérieur ; à défaut, le premier rang obtenu dans la période (ou, sans période, le tout premier). */
    private String rankAtStart(UUID c, Integer from, Integer upTo) {
        String before = from == null ? null : rankAt(c, from, null);
        if (before != null) return before;
        return jdbc.sql("""
                select r.code from character_rank_history h join ranks r on r.id = h.rank_id join narrative_dates d on d.id = h.date_id
                where h.character_id = :c and (cast(:f as int) is null or d.sort_key >= :f) and (cast(:u as int) is null or d.sort_key <= :u)
                order by d.sort_key asc, r.position asc limit 1
                """).param("c", c).param("f", from).param("u", upTo).query(String.class).optional().orElse(null);
    }

    /** Événements nommés, avec leur année et leur clé chronologique : alimente le filtre « événement » de l'étude. */
    @GetMapping("/events")
    @Transactional(readOnly = true)
    public List<Map<String, Object>> events() {
        UUID w = WorkspaceContext.require().workspaceId();
        return jdbc.sql("""
                select e.id, e.name, d.year, d.label as "dateLabel", d.sort_key as "sortKey"
                from events e left join narrative_dates d on d.id = e.date_id
                where e.workspace_id = :w order by d.sort_key nulls last, e.name
                """).param("w", w).query().listOfRows();
    }

    @GetMapping
    @Transactional(readOnly = true)
    @SuppressWarnings("unchecked")
    public Map<String, Object> summary(@RequestParam(required = false) UUID seriesId, @RequestParam(required = false) UUID bookId,
                                       @RequestParam(required = false) List<UUID> chapterIds, @RequestParam(required = false) UUID organizationId,
                                       @RequestParam(required = false) Integer minImportance, @RequestParam(required = false) Integer maxImportance,
                                       @RequestParam(required = false) UUID universeId, @RequestParam(required = false) UUID eventId,
                                       @RequestParam(name = "key_from", required = false) Integer keyFrom,
                                       @RequestParam(name = "key_to", required = false) Integer keyTo) {
        UUID w = WorkspaceContext.require().workspaceId();
        Integer upper = BingoBookController.upperKey(keyTo);
        var in = scopes.characterIds(w, new ScopeService.Scope(seriesId, bookId, chapterIds, organizationId, upper, minImportance, maxImportance, universeId));
        // Un événement choisi restreint aux personnages qui y participent ou dont un relevé y est rattaché
        java.util.Set<UUID> inEvent = eventId == null ? null : new java.util.HashSet<>(jdbc.sql("""
                select character_id from event_participants where event_id = :e
                union select character_id from stat_snapshots where event_id = :e
                union select character_id from character_rank_history where event_id = :e
                """).param("e", eventId).query(UUID.class).list());
        var people = jdbc.sql("select id, display_name, importance from characters where workspace_id = :w and deleted_at is null order by display_name").param("w", w).query().listOfRows();
        List<Map<String, Object>> out = new ArrayList<>();
        List<String> indicators = List.of();
        for (var p : people) {
            UUID id = (UUID) p.get("id");
            if (in != null && !in.contains(id)) continue;
            if (inEvent != null && !inEvent.contains(id)) continue;
            var stats = bingo.statistics(w, id, upper, false, false, keyFrom);
            if (indicators.isEmpty() && stats.get("indicators") instanceof List<?> l) indicators = (List<String>) l;
            var snaps = (List<Map<String, Object>>) stats.get("snapshots");
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", id);
            row.put("displayName", p.get("display_name"));
            row.put("importance", p.get("importance"));
            row.put("rankStart", rankAtStart(id, keyFrom, upper));
            row.put("rankEnd", rankAt(id, null, upper));
            row.put("rankChanges", jdbc.sql("""
                    select count(*) from character_rank_history h join narrative_dates d on d.id = h.date_id
                    where h.character_id = :c and (cast(:f as int) is null or d.sort_key >= :f) and (cast(:u as int) is null or d.sort_key <= :u)
                    """).param("c", id).param("f", keyFrom).param("u", upper).query(Long.class).single());
            row.put("snapshotCount", snaps.size());
            row.put("last", snaps.isEmpty() ? null : snaps.get(snaps.size() - 1));
            row.put("eventCount", jdbc.sql("""
                    select count(*) from (
                      select e.id from event_participants p join events e on e.id = p.event_id left join narrative_dates d on d.id = e.date_id
                        where p.character_id = :c and d.sort_key is not null and (cast(:f as int) is null or d.sort_key >= :f) and (cast(:u as int) is null or d.sort_key <= :u)
                      union
                      select s.event_id from stat_snapshots s join narrative_dates d on d.id = s.date_id
                        where s.character_id = :c and s.event_id is not null and (cast(:f as int) is null or d.sort_key >= :f) and (cast(:u as int) is null or d.sort_key <= :u)
                    ) t
                    """).param("c", id).param("f", keyFrom).param("u", upper).query(Long.class).single());
            // Sans aucune donnée sur la période et sans périmètre de personnages, la ligne n'apporte rien
            if (in == null && inEvent == null && keyFrom != null && snaps.isEmpty() && row.get("rankEnd") == null) continue;
            out.add(row);
        }
        return Map.of("indicators", indicators, "characters", out);
    }
}
