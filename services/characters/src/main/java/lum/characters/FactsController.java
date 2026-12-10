package lum.characters;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lum.characters.Facts.CommandIn;
import lum.characters.Facts.D;
import lum.characters.Facts.EventIn;
import lum.characters.Facts.ItemIn;
import lum.characters.Facts.MembershipIn;
import lum.characters.Facts.RankIn;
import lum.characters.Facts.RescueIn;
import lum.characters.Facts.SnapshotIn;
import lum.common.ApiException;
import lum.common.WorkspaceContext;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Saisie des faits d'un personnage et configuration des échelles (rangs, indicateurs). */
@RestController
@RequestMapping("/api/characters")
public class FactsController {

    record RankView(UUID id, String code, BigDecimal position, String description) {}
    record RankBody(String code, BigDecimal position, String description, String afterCode) {}
    record StatSystemView(UUID id, String name, BigDecimal minValue, BigDecimal maxValue, List<Map<String, Object>> indicators) {}
    record LimitsBody(BigDecimal minValue, BigDecimal maxValue) {}
    record RankEntry(String code, D date, String status, String comment) {}

    private final JdbcClient jdbc;
    private final Defaults defaults;
    private final FactsService facts;
    private final CharacterService characters;

    public FactsController(JdbcClient jdbc, Defaults defaults, FactsService facts, CharacterService characters) {
        this.jdbc = jdbc;
        this.defaults = defaults;
        this.facts = facts;
        this.characters = characters;
    }

    // ---- Échelle de rangs : modifiable par l'utilisateur
    @GetMapping("/ranking/ranks")
    @Transactional
    public List<RankView> ranks() {
        UUID sys = defaults.rankingSystem(WorkspaceContext.require().workspaceId());
        return jdbc.sql("select id, code, position, description from ranks where ranking_system_id = :s order by position")
                .param("s", sys).query(RankView.class).list();
    }

    /** Ajoute un rang. Avec afterCode, il est inséré juste après ce rang, sans renuméroter les autres. */
    @PostMapping("/ranking/ranks")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public List<RankView> addRank(@RequestBody RankBody b) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        UUID sys = defaults.rankingSystem(w);
        if (b.code() == null || b.code().isBlank()) throw ApiException.badRequest("code requis");
        BigDecimal pos = b.position();
        if (pos == null && b.afterCode() != null) {
            BigDecimal cur = jdbc.sql("select position from ranks where ranking_system_id = :s and code = :c")
                    .param("s", sys).param("c", b.afterCode()).query(BigDecimal.class).optional()
                    .orElseThrow(() -> ApiException.badRequest("Rang de référence inconnu"));
            BigDecimal next = jdbc.sql("select min(position) from ranks where ranking_system_id = :s and position > :p")
                    .param("s", sys).param("p", cur).query(BigDecimal.class).single();
            pos = next != null ? cur.add(next).divide(BigDecimal.valueOf(2), 6, RoundingMode.HALF_UP) : cur.add(BigDecimal.TEN);
        }
        if (pos == null) {
            pos = jdbc.sql("select coalesce(max(position),0)+10 from ranks where ranking_system_id = :s")
                    .param("s", sys).query(BigDecimal.class).single();
        }
        try {
            jdbc.sql("insert into ranks(id, ranking_system_id, code, position, description) values (:i,:s,:c,:p,:d)")
                    .param("i", UUID.randomUUID()).param("s", sys).param("c", b.code().strip()).param("p", pos)
                    .param("d", b.description()).update();
        } catch (DuplicateKeyException e) {
            throw new ApiException(HttpStatus.CONFLICT, "Ce rang ou cette position existe déjà");
        }
        return ranks();
    }

    @PutMapping("/ranking/ranks/{id}")
    @Transactional
    public List<RankView> updateRank(@PathVariable UUID id, @RequestBody RankBody b) {
        UUID sys = defaults.rankingSystem(WorkspaceContext.requireWrite().workspaceId());
        try {
            int n = jdbc.sql("update ranks set code = coalesce(:c, code), position = coalesce(:p, position), description = coalesce(:d, description) where id = :i and ranking_system_id = :s")
                    .param("c", b.code()).param("p", b.position()).param("d", b.description()).param("i", id).param("s", sys).update();
            if (n == 0) throw ApiException.notFound("Rang");
        } catch (DuplicateKeyException e) {
            throw new ApiException(HttpStatus.CONFLICT, "Ce rang ou cette position existe déjà");
        }
        return ranks();
    }

    @DeleteMapping("/ranking/ranks/{id}")
    @Transactional
    public List<RankView> deleteRank(@PathVariable UUID id) {
        UUID sys = defaults.rankingSystem(WorkspaceContext.requireWrite().workspaceId());
        long used = jdbc.sql("select (select count(*) from character_rank_history where rank_id = :i) + (select count(*) from stat_snapshots where observed_rank_id = :i)")
                .param("i", id).query(Long.class).single();
        if (used > 0) throw new ApiException(HttpStatus.CONFLICT, "Rang utilisé dans l'historique : suppression refusée");
        jdbc.sql("delete from ranks where id = :i and ranking_system_id = :s").param("i", id).param("s", sys).update();
        return ranks();
    }

    // ---- Système de statistiques : limites configurables, aucun plafond par défaut
    @GetMapping("/stats/system")
    @Transactional
    public StatSystemView statSystem() {
        UUID sys = defaults.statSystem(WorkspaceContext.require().workspaceId());
        var s = jdbc.sql("select name, min_value, max_value from stat_systems where id = :s").param("s", sys).query().singleRow();
        return new StatSystemView(sys, (String) s.get("name"), (BigDecimal) s.get("min_value"), (BigDecimal) s.get("max_value"),
                jdbc.sql("select code, label, position from stat_indicators where stat_system_id = :s order by position")
                        .param("s", sys).query().listOfRows());
    }

    /** maxValue absent ou null = pas de plafond. */
    @PutMapping("/stats/system/limits")
    @Transactional
    public StatSystemView setLimits(@RequestBody LimitsBody b) {
        UUID sys = defaults.statSystem(WorkspaceContext.requireWrite().workspaceId());
        jdbc.sql("update stat_systems set min_value = coalesce(:mn, min_value), max_value = :mx where id = :s")
                .param("mn", b.minValue()).param("mx", b.maxValue()).param("s", sys).update();
        return statSystem();
    }

    // ---- Faits d'un personnage
    @PostMapping("/{id}/ranks")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> addCharacterRank(@PathVariable UUID id, @RequestBody RankEntry r) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        characters.requireExists(w, id);
        return Map.of("id", facts.addRank(w, id, new RankIn(r.code(), r.date(), r.status(), r.comment())));
    }

    @PostMapping("/{id}/snapshots")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> addSnapshot(@PathVariable UUID id, @RequestBody SnapshotIn s) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        characters.requireExists(w, id);
        return Map.of("id", facts.addSnapshot(w, id, s));
    }

    @DeleteMapping("/snapshots/{snapshotId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void deleteSnapshot(@PathVariable UUID snapshotId) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        if (jdbc.sql("delete from stat_snapshots where id = :i and workspace_id = :w").param("i", snapshotId).param("w", w).update() == 0)
            throw ApiException.notFound("Relevé");
    }

    @PostMapping("/{id}/memberships")
    @ResponseStatus(HttpStatus.CREATED)
    public void addMembership(@PathVariable UUID id, @RequestBody MembershipIn m) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        characters.requireExists(w, id);
        facts.addMembership(w, id, m);
    }

    @PostMapping("/{id}/commands")
    @ResponseStatus(HttpStatus.CREATED)
    public void addCommand(@PathVariable UUID id, @RequestBody CommandIn c) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        characters.requireExists(w, id);
        facts.addCommand(w, id, c);
    }

    /** type : weapon, power, technique ou specialty. */
    @PostMapping("/{id}/items/{type}")
    @ResponseStatus(HttpStatus.CREATED)
    public void addItem(@PathVariable UUID id, @PathVariable String type, @RequestBody ItemIn it) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        characters.requireExists(w, id);
        facts.addItem(w, id, type, it);
    }

    @PostMapping("/{id}/events")
    @ResponseStatus(HttpStatus.CREATED)
    public void addEvent(@PathVariable UUID id, @RequestBody EventIn e) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        characters.requireExists(w, id);
        String name = jdbc.sql("select display_name from characters where id = :i").param("i", id).query(String.class).single();
        facts.addCharacterEvent(w, id, e, name);
    }

    @PostMapping("/{id}/rescues")
    @ResponseStatus(HttpStatus.CREATED)
    public void addRescue(@PathVariable UUID id, @RequestBody RescueIn r) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        characters.requireExists(w, id);
        characters.requireExists(w, r.rescuerId());
        facts.addRescue(w, id, r);
    }
}
