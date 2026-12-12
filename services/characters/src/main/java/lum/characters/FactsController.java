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
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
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

    // ---- Échelles : globales, propres à une série ou à un tome

    /** Système lu : celui qui s'applique au tome (ou à la série), à défaut l'échelle globale. */
    private UUID viewing(String kind, UUID seriesId, UUID bookId) {
        return defaults.effective(kind, WorkspaceContext.require().workspaceId(), seriesId, bookId);
    }

    /** Système modifié : celui du périmètre exact. Un tome ou une série doit d'abord être personnalisé(e). */
    private UUID editing(String kind, UUID seriesId, UUID bookId) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        return defaults.own(kind, w, seriesId, bookId).orElseThrow(() -> new ApiException(HttpStatus.CONFLICT,
                "Ce " + (bookId != null ? "tome" : "cette série") + " utilise encore l'échelle héritée : personnalisez-la d'abord pour la modifier."));
    }

    record ScopeInfo(String source, boolean own) {}

    /** D'où vient l'échelle (rangs ou stats) qui s'applique, et si ce périmètre l'a personnalisée. */
    @GetMapping("/scales/{kind}/scope")
    @Transactional
    public ScopeInfo scope(@PathVariable String kind, @RequestParam(required = false) UUID seriesId, @RequestParam(required = false) UUID bookId) {
        String k = kindOf(kind);
        UUID w = WorkspaceContext.require().workspaceId();
        return new ScopeInfo(defaults.source(k, w, seriesId, bookId), defaults.own(k, w, bookId == null ? seriesId : null, bookId).isPresent());
    }

    private static String kindOf(String kind) {
        if (!kind.equals(Defaults.RANKING) && !kind.equals(Defaults.STATS_KIND)) throw ApiException.notFound("Échelle");
        return kind;
    }

    /** Personnalise : le tome (ou la série) reçoit sa propre copie de l'échelle dont il hérite. */
    @PostMapping("/scales/{kind}/override")
    @Transactional
    public ScopeInfo customize(@PathVariable String kind, @RequestParam(required = false) UUID seriesId, @RequestParam(required = false) UUID bookId) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        if (seriesId == null && bookId == null) throw ApiException.badRequest("Choisissez une série ou un tome");
        defaults.customize(kindOf(kind), w, bookId == null ? seriesId : null, bookId);
        return scope(kind, seriesId, bookId);
    }

    /** Retour à l'échelle héritée. */
    @DeleteMapping("/scales/{kind}/override")
    @Transactional
    public ScopeInfo restore(@PathVariable String kind, @RequestParam(required = false) UUID seriesId, @RequestParam(required = false) UUID bookId) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        defaults.removeOverride(kindOf(kind), w, bookId == null ? seriesId : null, bookId);
        return scope(kind, seriesId, bookId);
    }

    // ---- Échelle de rangs : modifiable par l'utilisateur

    @GetMapping("/ranking/ranks")
    @Transactional
    public List<RankView> ranks(@RequestParam(required = false) UUID seriesId, @RequestParam(required = false) UUID bookId) {
        UUID sys = viewing(Defaults.RANKING, seriesId, bookId);
        return jdbc.sql("select id, code, position, description from ranks where ranking_system_id = :s order by position")
                .param("s", sys).query(RankView.class).list();
    }

    /** Ajoute un rang. Avec afterCode, il est inséré juste après ce rang, sans renuméroter les autres. */
    @PostMapping("/ranking/ranks")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public List<RankView> addRank(@RequestBody RankBody b, @RequestParam(required = false) UUID seriesId, @RequestParam(required = false) UUID bookId) {
        UUID sys = editing(Defaults.RANKING, seriesId, bookId);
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
        return ranks(seriesId, bookId);
    }

    @PutMapping("/ranking/ranks/{id}")
    @Transactional
    public List<RankView> updateRank(@PathVariable UUID id, @RequestBody RankBody b, @RequestParam(required = false) UUID seriesId, @RequestParam(required = false) UUID bookId) {
        UUID sys = editing(Defaults.RANKING, seriesId, bookId);
        try {
            int n = jdbc.sql("update ranks set code = coalesce(:c, code), position = coalesce(:p, position), description = coalesce(:d, description) where id = :i and ranking_system_id = :s")
                    .param("c", b.code()).param("p", b.position()).param("d", b.description()).param("i", id).param("s", sys).update();
            if (n == 0) throw ApiException.notFound("Rang");
        } catch (DuplicateKeyException e) {
            throw new ApiException(HttpStatus.CONFLICT, "Ce rang ou cette position existe déjà");
        }
        return ranks(seriesId, bookId);
    }

    @DeleteMapping("/ranking/ranks/{id}")
    @Transactional
    public List<RankView> deleteRank(@PathVariable UUID id, @RequestParam(required = false) UUID seriesId, @RequestParam(required = false) UUID bookId) {
        UUID sys = editing(Defaults.RANKING, seriesId, bookId);
        long used = jdbc.sql("select (select count(*) from character_rank_history where rank_id = :i) + (select count(*) from stat_snapshots where observed_rank_id = :i)")
                .param("i", id).query(Long.class).single();
        if (used > 0) throw new ApiException(HttpStatus.CONFLICT, "Rang utilisé dans l'historique : suppression refusée");
        jdbc.sql("delete from ranks where id = :i and ranking_system_id = :s").param("i", id).param("s", sys).update();
        return ranks(seriesId, bookId);
    }

    // ---- Système de statistiques : indicateurs et limites configurables, aucun plafond par défaut

    private StatSystemView statView(UUID sys) {
        var s = jdbc.sql("select name, min_value, max_value from stat_systems where id = :s").param("s", sys).query().singleRow();
        return new StatSystemView(sys, (String) s.get("name"), (BigDecimal) s.get("min_value"), (BigDecimal) s.get("max_value"),
                jdbc.sql("select code, label, position from stat_indicators where stat_system_id = :s order by position")
                        .param("s", sys).query().listOfRows());
    }

    @GetMapping("/stats/system")
    @Transactional
    public StatSystemView statSystem(@RequestParam(required = false) UUID seriesId, @RequestParam(required = false) UUID bookId) {
        return statView(viewing(Defaults.STATS_KIND, seriesId, bookId));
    }

    /** maxValue absent ou null = pas de plafond. */
    @PutMapping("/stats/system/limits")
    @Transactional
    public StatSystemView setLimits(@RequestBody LimitsBody b, @RequestParam(required = false) UUID seriesId, @RequestParam(required = false) UUID bookId) {
        UUID sys = editing(Defaults.STATS_KIND, seriesId, bookId);
        jdbc.sql("update stat_systems set min_value = coalesce(:mn, min_value), max_value = :mx where id = :s")
                .param("mn", b.minValue()).param("mx", b.maxValue()).param("s", sys).update();
        return statView(sys);
    }

    /** Renomme un indicateur (code court et/ou libellé). Les relevés sont rattachés à l'indicateur lui-même : aucune valeur n'est touchée. */
    @PatchMapping("/stats/system/indicators/{code}")
    @Transactional
    public StatSystemView renameIndicator(@PathVariable String code, @RequestBody Map<String, String> body,
                                          @RequestParam(required = false) UUID seriesId, @RequestParam(required = false) UUID bookId) {
        UUID sys = editing(Defaults.STATS_KIND, seriesId, bookId);
        var current = jdbc.sql("select id from stat_indicators where stat_system_id = :s and code = :c").param("s", sys).param("c", code).query(UUID.class).optional()
                .orElseThrow(() -> ApiException.notFound("Indicateur"));
        for (var e : body.entrySet()) {
            String v = e.getValue() == null ? "" : e.getValue().strip();
            switch (e.getKey()) {
                case "code" -> {
                    v = v.toUpperCase();
                    if (!v.matches("[A-Z0-9]{2,8}")) throw ApiException.badRequest("Le code est de 2 à 8 lettres ou chiffres");
                    if (!v.equals(code) && jdbc.sql("select count(*) from stat_indicators where stat_system_id = :s and code = :c").param("s", sys).param("c", v).query(Long.class).single() > 0)
                        throw new ApiException(HttpStatus.CONFLICT, "Le code « " + v + " » est déjà pris");
                    jdbc.sql("update stat_indicators set code = :c where id = :i").param("c", v).param("i", current).update();
                }
                case "label" -> {
                    if (v.isEmpty()) throw ApiException.badRequest("Le nom ne peut pas être vide");
                    jdbc.sql("update stat_indicators set label = :l where id = :i").param("l", v).param("i", current).update();
                }
                default -> throw ApiException.badRequest("Champ modifiable : code ou label");
            }
        }
        return statView(sys);
    }

    /** Ajoute un indicateur au système du tome ou de la série (ou au système global). La moyenne porte alors sur tous les indicateurs. */
    @PostMapping("/stats/system/indicators")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public StatSystemView addIndicator(@RequestBody Map<String, String> body, @RequestParam(required = false) UUID seriesId, @RequestParam(required = false) UUID bookId) {
        UUID sys = editing(Defaults.STATS_KIND, seriesId, bookId);
        String code = body.get("code") == null ? "" : body.get("code").strip().toUpperCase();
        String label = body.get("label") == null ? "" : body.get("label").strip();
        if (!code.matches("[A-Z0-9]{2,8}")) throw ApiException.badRequest("Le code est de 2 à 8 lettres ou chiffres");
        if (label.isEmpty()) throw ApiException.badRequest("Le nom est obligatoire");
        try {
            jdbc.sql("insert into stat_indicators(id, stat_system_id, code, label, position) values (:i,:s,:c,:l,(select coalesce(max(position),0)+1 from stat_indicators where stat_system_id = :s))")
                    .param("i", UUID.randomUUID()).param("s", sys).param("c", code).param("l", label).update();
        } catch (DuplicateKeyException e) {
            throw new ApiException(HttpStatus.CONFLICT, "Le code « " + code + " » est déjà pris");
        }
        return statView(sys);
    }

    /** Retire un indicateur, seulement si aucun relevé n'a de valeur pour lui. */
    @DeleteMapping("/stats/system/indicators/{code}")
    @Transactional
    public StatSystemView deleteIndicator(@PathVariable String code, @RequestParam(required = false) UUID seriesId, @RequestParam(required = false) UUID bookId) {
        UUID sys = editing(Defaults.STATS_KIND, seriesId, bookId);
        UUID ind = jdbc.sql("select id from stat_indicators where stat_system_id = :s and code = :c").param("s", sys).param("c", code).query(UUID.class).optional()
                .orElseThrow(() -> ApiException.notFound("Indicateur"));
        if (jdbc.sql("select count(*) from stat_values where indicator_id = :i").param("i", ind).query(Long.class).single() > 0)
            throw new ApiException(HttpStatus.CONFLICT, "Des relevés ont une valeur pour « " + code + " » : supprimez-les d'abord.");
        if (jdbc.sql("select count(*) from stat_indicators where stat_system_id = :s").param("s", sys).query(Long.class).single() <= 1)
            throw ApiException.badRequest("Il faut garder au moins un indicateur");
        jdbc.sql("delete from stat_indicators where id = :i").param("i", ind).update();
        return statView(sys);
    }

    // ---- Faits d'un personnage
    @PostMapping("/{id}/ranks")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> addCharacterRank(@PathVariable UUID id, @RequestBody RankEntry r) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        characters.requireExists(w, id);
        return Map.of("id", facts.addRank(w, id, new RankIn(r.code(), r.date(), r.status(), r.comment())));
    }

    @GetMapping("/{id}/ranks")
    public List<Map<String, Object>> characterRanks(@PathVariable UUID id) {
        UUID w = WorkspaceContext.require().workspaceId();
        characters.requireExists(w, id);
        return facts.rankEntries(w, id);
    }

    @PatchMapping("/{id}/ranks/{entryId}")
    public List<Map<String, Object>> updateCharacterRank(@PathVariable UUID id, @PathVariable UUID entryId, @RequestBody Map<String, Object> body) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        characters.requireExists(w, id);
        facts.updateRank(w, id, entryId, body);
        return facts.rankEntries(w, id);
    }

    @DeleteMapping("/{id}/ranks/{entryId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void deleteCharacterRank(@PathVariable UUID id, @PathVariable UUID entryId) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        characters.requireExists(w, id);
        if (jdbc.sql("delete from character_rank_history where id = :i and character_id = :c and workspace_id = :w")
                .param("i", entryId).param("c", id).param("w", w).update() == 0) throw ApiException.notFound("Rang du personnage");
    }

    @PatchMapping("/snapshots/{snapshotId}")
    public void updateSnapshot(@PathVariable UUID snapshotId, @RequestBody Map<String, Object> body) {
        facts.updateSnapshot(WorkspaceContext.requireWrite().workspaceId(), snapshotId, body);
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

    @PatchMapping("/{id}/memberships/{membershipId}")
    public void updateMembership(@PathVariable UUID id, @PathVariable UUID membershipId, @RequestBody Map<String, Object> body) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        characters.requireExists(w, id);
        facts.updateMembership(w, id, membershipId, body);
    }

    @GetMapping("/{id}/commands")
    public List<Map<String, Object>> commands(@PathVariable UUID id) {
        UUID w = WorkspaceContext.require().workspaceId();
        characters.requireExists(w, id);
        return facts.commands(w, id);
    }

    @PatchMapping("/{id}/commands/{commandId}")
    public void updateCommand(@PathVariable UUID id, @PathVariable UUID commandId, @RequestBody Map<String, Object> body) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        characters.requireExists(w, id);
        facts.updateCommand(w, id, commandId, body);
    }

    @DeleteMapping("/{id}/commands/{commandId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void deleteCommand(@PathVariable UUID id, @PathVariable UUID commandId) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        characters.requireExists(w, id);
        if (jdbc.sql("delete from command_positions where id = :i and character_id = :c and workspace_id = :w")
                .param("i", commandId).param("c", id).param("w", w).update() == 0) throw ApiException.notFound("Commandement");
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

    private static Map<String, Object> dateOf(Map<String, Object> row, String prefix) {
        if (row.get(prefix + "year") == null) return null;
        Map<String, Object> d = new java.util.LinkedHashMap<>();
        d.put("year", row.get(prefix + "year"));
        d.put("label", row.get(prefix + "label"));
        return d;
    }

    /** Appartenances et filiations d'un personnage (kind = AFFILIATION ou PARENT ; sans filtre : toutes). */
    @GetMapping("/{id}/memberships")
    public List<Map<String, Object>> memberships(@PathVariable UUID id, @RequestParam(required = false) String kind) {
        UUID w = WorkspaceContext.require().workspaceId();
        characters.requireExists(w, id);
        List<Map<String, Object>> out = new java.util.ArrayList<>();
        for (var r : jdbc.sql("""
                select m.id, m.relation_kind, m.role, m.validation_status, m.comment, o.id as org_id, o.name as organization, o.org_type,
                       f.year as f_year, f.label as f_label, t.year as t_year, t.label as t_label
                from organization_memberships m join organizations o on o.id = m.organization_id
                left join narrative_dates f on f.id = m.from_date_id left join narrative_dates t on t.id = m.to_date_id
                where m.character_id = :c and m.workspace_id = :w and (cast(:k as text) is null or m.relation_kind = :k)
                order by f.sort_key nulls first, o.name
                """).param("c", id).param("w", w).param("k", kind).query().listOfRows()) {
            Map<String, Object> v = new java.util.LinkedHashMap<>();
            v.put("id", r.get("id"));
            v.put("relationKind", r.get("relation_kind"));
            v.put("organizationId", r.get("org_id"));
            v.put("organization", r.get("organization"));
            v.put("orgType", r.get("org_type"));
            v.put("role", r.get("role"));
            v.put("from", dateOf(r, "f_"));
            v.put("to", dateOf(r, "t_"));
            v.put("validationStatus", r.get("validation_status"));
            v.put("comment", r.get("comment"));
            out.add(v);
        }
        return out;
    }

    @DeleteMapping("/{id}/memberships/{membershipId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void deleteMembership(@PathVariable UUID id, @PathVariable UUID membershipId) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        characters.requireExists(w, id);
        if (jdbc.sql("delete from organization_memberships where id = :m and character_id = :c and workspace_id = :w")
                .param("m", membershipId).param("c", id).param("w", w).update() == 0) throw ApiException.notFound("Appartenance");
    }

    /** Changements de statut narratif (décès, défection, disparition…), dans l'ordre du récit. */
    @GetMapping("/{id}/life-events")
    public List<Map<String, Object>> lifeEvents(@PathVariable UUID id) {
        UUID w = WorkspaceContext.require().workspaceId();
        characters.requireExists(w, id);
        List<Map<String, Object>> out = new java.util.ArrayList<>();
        for (var r : jdbc.sql("""
                select e.id, e.name, case when e.category in (@LIFE@) then e.category else p.role end as category, e.description, e.validation_status, d.year as d_year, d.label as d_label
                from event_participants p join events e on e.id = p.event_id left join narrative_dates d on d.id = e.date_id
                where p.character_id = :c and e.workspace_id = :w and (e.category in (@LIFE@) or p.role in (@LIFE@))
                order by d.sort_key nulls first, e.name
                """.replace("@LIFE@", FactsService.LIFE_SQL)).param("c", id).param("w", w).query().listOfRows()) {
            Map<String, Object> v = new java.util.LinkedHashMap<>();
            v.put("id", r.get("id"));
            v.put("category", r.get("category"));
            v.put("name", r.get("name"));
            v.put("comment", r.get("description"));
            v.put("date", dateOf(r, "d_"));
            v.put("validationStatus", r.get("validation_status"));
            out.add(v);
        }
        return out;
    }

    /** Retire le personnage d'un changement de statut ; l'événement disparaît s'il n'a plus aucun lien. */
    @DeleteMapping("/{id}/life-events/{eventId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void deleteLifeEvent(@PathVariable UUID id, @PathVariable UUID eventId) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        characters.requireExists(w, id);
        int n = jdbc.sql(("""
                delete from event_participants p using events e
                where p.event_id = e.id and p.event_id = :e and p.character_id = :c and e.workspace_id = :w
                  and (e.category in (@LIFE@) or p.role in (@LIFE@))
                """).replace("@LIFE@", FactsService.LIFE_SQL)).param("e", eventId).param("c", id).param("w", w).update();
        if (n == 0) throw ApiException.notFound("Changement de statut");
        jdbc.sql("""
                delete from events e where e.id = :e
                  and not exists (select 1 from event_participants p where p.event_id = e.id)
                  and not exists (select 1 from stat_snapshots s where s.event_id = e.id)
                  and not exists (select 1 from rescues r where r.event_id = e.id)
                  and not exists (select 1 from character_rank_history h where h.event_id = e.id)
                """).param("e", eventId).update();
    }
}
