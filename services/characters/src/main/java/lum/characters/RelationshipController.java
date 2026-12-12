package lum.characters;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lum.characters.Facts.D;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Relations entre personnages (cahier des charges §9) : une relation commune par couple et par type, des relevés
 * dirigés (A → B, B → A) datés, des événements relationnels et le graphe.
 */
@RestController
@RequestMapping("/api/characters/relationships")
public class RelationshipController {

    static final List<String> DEFAULT_KINDS = List.of("PARENTE", "FRATERNITE", "AMITIE", "AMITIE_PROCHE", "MEILLEUR_AMI", "AMOUR", "ATTIRANCE",
            "RELATION_AMOUREUSE", "AME_SOEUR", "RIVALITE", "HOSTILITE", "HAINE", "MENTORAT", "ALLIANCE", "HIERARCHIE", "PARTENARIAT_MILITAIRE",
            "PROTECTION", "DETTE", "TRAHISON", "DEPENDANCE", "PROFESSIONNELLE");
    static final List<String> EVENT_KINDS = List.of("PREMIERE_RENCONTRE", "RAPPROCHEMENT", "DECLARATION", "MISE_EN_COUPLE", "DISPUTE", "RECONCILIATION",
            "RUPTURE", "TRAHISON", "SAUVETAGE", "DECES", "SEPARATION", "REVELATION", "RUPTURE_SURNATURELLE");
    static final Set<String> VISIBILITIES = Set.of("PUBLIQUE", "SECRETE");
    static final Set<String> STATES = Set.of("ACTIVE", "ROMPUE", "CONFLICTUELLE", "TERMINEE");
    static final List<String> INDICATORS = List.of("att", "con", "res", "loy", "ten", "amo", "dep", "com");

    record RelationIn(UUID characterAId, UUID characterBId, String kind, String visibility, String state, Boolean reciprocal,
                      Object from, Object to, String description, String status) {}
    record SnapshotIn(UUID sourceId, Object date, UUID eventId, Integer att, Integer con, Integer res, Integer loy, Integer ten,
                      Integer amo, Integer dep, Integer com, String description, UUID chapterId, String status) {}
    record EventIn(String kind, Object date, String description, UUID chapterId, String status, List<UUID> characterIds, List<UUID> relationshipIds) {}

    private final JdbcClient jdbc;
    private final Dates dates;
    private final CharacterService characters;
    private final ScopeService scopes;

    public RelationshipController(JdbcClient jdbc, Dates dates, CharacterService characters, ScopeService scopes) {
        this.scopes = scopes;
        this.jdbc = jdbc;
        this.dates = dates;
        this.characters = characters;
    }

    // ---- Utilitaires

    private static Integer key(String viewMode, Integer year, Integer ordinal) {
        if ("reader".equals(viewMode)) {
            if (year == null) throw ApiException.badRequest("as_of (année) requis en mode lecteur");
            return year * 10000 + (ordinal == null ? 9999 : ordinal);
        }
        if (viewMode == null || "author".equals(viewMode)) return year == null ? null : year * 10000 + (ordinal == null ? 9999 : ordinal);
        if ("chronological".equals(viewMode)) {
            if (year == null) throw ApiException.badRequest("as_of (année) requis en mode chronologique");
            return year * 10000 + (ordinal == null ? 9999 : ordinal);
        }
        throw ApiException.badRequest("view_mode invalide : " + viewMode);
    }

    private UUID date(UUID w, Object raw) {
        D d = DateJson.parse(raw);
        return d == null ? null : dates.findOrCreate(w, d);
    }

    private static void check(String name, String v, Set<String> allowed) {
        if (v != null && !allowed.contains(v)) throw ApiException.badRequest("Valeur invalide pour « " + name + " » : " + v);
    }

    private static String kind(String raw) {
        if (raw == null || raw.isBlank()) throw ApiException.badRequest("Le type de relation est obligatoire");
        String k = raw.strip().toUpperCase().replaceAll("[^A-Z0-9]+", "_");
        if (k.length() > 60) throw ApiException.badRequest("Type de relation trop long");
        return k;
    }

    private static boolean visible(Object dateSortKey, Integer k) {
        return k == null || dateSortKey == null || ((Number) dateSortKey).intValue() <= k;
    }

    // ---- Lecture

    @GetMapping("/kinds")
    public Map<String, Object> kinds() {
        UUID w = WorkspaceContext.require().workspaceId();
        Set<String> all = new LinkedHashSet<>(DEFAULT_KINDS);
        all.addAll(jdbc.sql("select distinct kind from relationships where workspace_id = :w and deleted_at is null order by kind").param("w", w).query(String.class).list());
        return Map.of("relationKinds", all, "eventKinds", EVENT_KINDS, "indicators", INDICATORS);
    }

    /** Relations visibles, avec leurs relevés (jusqu'à la date consultée) et le dernier relevé de chaque sens. */
    List<Map<String, Object>> relations(UUID w, UUID characterId, String kind, UUID organizationId, Integer k, UUID relationId, boolean reader, Set<UUID> allowed) {
        var rows = jdbc.sql("""
                select r.id, r.character_a_id, r.character_b_id, ca.display_name as a_name, cb.display_name as b_name,
                       r.kind, r.visibility, r.state, r.reciprocal, r.description, r.validation_status,
                       f.year as f_year, f.label as f_label, f.sort_key as f_sort_key, f.book_id as f_book_id,
                       t.year as t_year, t.label as t_label, t.sort_key as t_sort_key, t.book_id as t_book_id
                from relationships r
                  join characters ca on ca.id = r.character_a_id join characters cb on cb.id = r.character_b_id
                  left join narrative_dates f on f.id = r.from_date_id left join narrative_dates t on t.id = r.to_date_id
                where r.workspace_id = :w and r.deleted_at is null and ca.deleted_at is null and cb.deleted_at is null
                  and (cast(:c as uuid) is null or r.character_a_id = :c or r.character_b_id = :c)
                  and (cast(:r as uuid) is null or r.id = :r)
                  and (cast(:kind as text) is null or r.kind = :kind)
                  and (cast(:o as uuid) is null or (
                        exists (select 1 from organization_memberships m where m.character_id = r.character_a_id and m.organization_id = :o)
                    and exists (select 1 from organization_memberships m where m.character_id = r.character_b_id and m.organization_id = :o)))
                order by ca.display_name, cb.display_name, r.kind
                """).param("w", w).param("c", characterId).param("r", relationId).param("kind", kind).param("o", organizationId).query().listOfRows();
        List<Map<String, Object>> out = new ArrayList<>();
        List<UUID> ids = new ArrayList<>();
        for (var r : rows) {
            // Une relation qui commence après la date consultée n'existe pas encore : pas de spoiler.
            if (!visible(r.get("f_sort_key"), k)) continue;
            // Périmètre (série, tome, chapitres) : les deux personnages doivent en faire partie
            if (allowed != null && !(allowed.contains(r.get("character_a_id")) && allowed.contains(r.get("character_b_id")))) continue;
            // Mode lecteur : ni relations secrètes ni faits non confirmés
            if (reader && ("SECRETE".equals(r.get("visibility")) || !"CONFIRME".equals(r.get("validation_status")))) continue;
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("id", r.get("id"));
            v.put("characterAId", r.get("character_a_id"));
            v.put("characterBId", r.get("character_b_id"));
            v.put("characterAName", r.get("a_name"));
            v.put("characterBName", r.get("b_name"));
            v.put("kind", r.get("kind"));
            v.put("visibility", r.get("visibility"));
            v.put("state", r.get("state"));
            v.put("reciprocal", r.get("reciprocal"));
            v.put("description", r.get("description"));
            v.put("validationStatus", r.get("validation_status"));
            v.put("from", DateJson.of(r, "f_"));
            v.put("to", visible(r.get("t_sort_key"), k) ? DateJson.of(r, "t_") : null);
            v.put("snapshots", new ArrayList<Map<String, Object>>());
            out.add(v);
            ids.add((UUID) r.get("id"));
        }
        if (out.isEmpty()) return out;
        Map<Object, Map<String, Object>> byId = new LinkedHashMap<>();
        for (var v : out) byId.put(v.get("id"), v);
        var snaps = jdbc.sql("""
                select s.id, s.relationship_id, s.source_id, s.target_id, s.event_id, e.name as event_name, s.att, s.con, s.res, s.loy, s.ten, s.amo, s.dep, s.com,
                       s.description, s.chapter_id, s.validation_status, d.year as d_year, d.label as d_label, d.sort_key as d_sort_key, d.book_id as d_book_id
                from relationship_snapshots s left join narrative_dates d on d.id = s.date_id left join events e on e.id = s.event_id
                where s.workspace_id = :w and s.relationship_id in (:ids)
                order by d.sort_key nulls first, s.created_at
                """).param("w", w).param("ids", ids).query().listOfRows();
        for (var s : snaps) {
            if (!visible(s.get("d_sort_key"), k)) continue;
            if (reader && !"CONFIRME".equals(s.get("validation_status"))) continue;
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("id", s.get("id"));
            v.put("sourceId", s.get("source_id"));
            v.put("targetId", s.get("target_id"));
            v.put("date", DateJson.of(s, "d_"));
            v.put("eventId", s.get("event_id"));
            v.put("eventName", s.get("event_name"));
            for (String i : INDICATORS) v.put(i, s.get(i));
            v.put("description", s.get("description"));
            v.put("chapterId", s.get("chapter_id"));
            v.put("validationStatus", s.get("validation_status"));
            @SuppressWarnings("unchecked")
            var list = (List<Map<String, Object>>) byId.get(s.get("relationship_id")).get("snapshots");
            list.add(v);
        }
        for (var v : out) {
            @SuppressWarnings("unchecked")
            var list = (List<Map<String, Object>>) v.get("snapshots");
            Map<String, Object> latest = new LinkedHashMap<>();
            latest.put("aToB", null);
            latest.put("bToA", null);
            for (var s : list) latest.put(s.get("sourceId").equals(v.get("characterAId")) ? "aToB" : "bToA", s);   // trié par date : le dernier gagne
            v.put("latest", latest);
        }
        return out;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public List<Map<String, Object>> list(@RequestParam(required = false) UUID characterId, @RequestParam(required = false) String kind,
                                          @RequestParam(required = false) UUID organizationId,
                                          @RequestParam(required = false) UUID seriesId, @RequestParam(required = false) UUID bookId,
                                          @RequestParam(required = false) List<UUID> chapterIds,
                                          @RequestParam(required = false) Integer minImportance, @RequestParam(required = false) Integer maxImportance,
                                          @RequestParam(required = false) UUID universeId,
                                          @RequestParam(name = "view_mode", required = false) String viewMode,
                                          @RequestParam(name = "as_of", required = false) Integer year,
                                          @RequestParam(name = "as_of_ordinal", required = false) Integer ordinal) {
        UUID w = WorkspaceContext.require().workspaceId();
        Integer k = key(viewMode, year, ordinal);
        return relations(w, characterId, kind, organizationId, k, null, "reader".equals(viewMode),
                scopes.characterIds(w, new ScopeService.Scope(seriesId, bookId, chapterIds, null, k, minImportance, maxImportance, universeId)));
    }

    @GetMapping("/{id}")
    @Transactional(readOnly = true)
    public Map<String, Object> one(@PathVariable UUID id) {
        UUID w = WorkspaceContext.require().workspaceId();
        var l = relations(w, null, null, null, null, id, false, null);
        if (l.isEmpty()) throw ApiException.notFound("Relation");
        return l.get(0);
    }

    /** Graphe : personnages en nœuds, relations en liens, filtrés par date, type, organisation ou personnage central. */
    @GetMapping("/graph")
    @Transactional(readOnly = true)
    public Map<String, Object> graph(@RequestParam(required = false) UUID characterId, @RequestParam(required = false) String kind,
                                     @RequestParam(required = false) UUID organizationId,
                                     @RequestParam(required = false) UUID seriesId, @RequestParam(required = false) UUID bookId,
                                     @RequestParam(required = false) List<UUID> chapterIds,
                                     @RequestParam(required = false) Integer minImportance, @RequestParam(required = false) Integer maxImportance,
                                     @RequestParam(required = false) UUID universeId,
                                     @RequestParam(defaultValue = "1") int depth,
                                     @RequestParam(name = "view_mode", required = false) String viewMode,
                                     @RequestParam(name = "as_of", required = false) Integer year,
                                     @RequestParam(name = "as_of_ordinal", required = false) Integer ordinal) {
        UUID w = WorkspaceContext.require().workspaceId();
        Integer k = key(viewMode, year, ordinal);
        boolean reader = "reader".equals(viewMode);
        Set<UUID> allowed = scopes.characterIds(w, new ScopeService.Scope(seriesId, bookId, chapterIds, null, k, minImportance, maxImportance, universeId));
        List<Map<String, Object>> edges;
        if (characterId == null) {
            edges = relations(w, null, kind, organizationId, k, null, reader, allowed);
        } else {
            // Voisinage du personnage central, sur `depth` niveaux (1 à 3)
            characters.requireExists(w, characterId);
            Set<UUID> frontier = Set.of(characterId);
            Set<UUID> seen = new LinkedHashSet<>(frontier);
            Map<Object, Map<String, Object>> found = new LinkedHashMap<>();
            for (int i = 0; i < Math.max(1, Math.min(depth, 3)); i++) {
                Set<UUID> next = new LinkedHashSet<>();
                for (UUID c : frontier) {
                    for (var e : relations(w, c, kind, organizationId, k, null, reader, allowed)) {
                        found.put(e.get("id"), e);
                        for (String side : List.of("characterAId", "characterBId")) {
                            UUID o = (UUID) e.get(side);
                            if (seen.add(o)) next.add(o);
                        }
                    }
                }
                frontier = next;
            }
            edges = new ArrayList<>(found.values());
        }
        Map<Object, Map<String, Object>> nodes = new LinkedHashMap<>();
        for (var e : edges) {
            nodes.putIfAbsent(e.get("characterAId"), Map.of("id", e.get("characterAId"), "name", e.get("characterAName")));
            nodes.putIfAbsent(e.get("characterBId"), Map.of("id", e.get("characterBId"), "name", e.get("characterBName")));
        }
        if (characterId != null && !nodes.containsKey(characterId)) {
            nodes.put(characterId, Map.of("id", characterId, "name",
                    jdbc.sql("select display_name from characters where id = :i").param("i", characterId).query(String.class).single()));
        }
        return Map.of("nodes", nodes.values(), "edges", edges);
    }

    // ---- Relations

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String, Object> create(@RequestBody RelationIn b) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        if (b.characterAId() == null || b.characterBId() == null) throw ApiException.badRequest("Deux personnages sont obligatoires");
        if (b.characterAId().equals(b.characterBId())) throw ApiException.badRequest("Une relation concerne deux personnages différents");
        characters.requireExists(w, b.characterAId());
        characters.requireExists(w, b.characterBId());
        check("visibility", b.visibility(), VISIBILITIES);
        check("state", b.state(), STATES);
        UUID id = UUID.randomUUID();
        try {
            jdbc.sql("""
                    insert into relationships(id, workspace_id, character_a_id, character_b_id, kind, visibility, state, reciprocal,
                                              from_date_id, to_date_id, description, validation_status)
                    values (:i,:w,:a,:b,:k,:v,:s,:r,:f,:t,:d,:st)
                    """).param("i", id).param("w", w).param("a", b.characterAId()).param("b", b.characterBId()).param("k", kind(b.kind()))
                    .param("v", b.visibility() == null ? "PUBLIQUE" : b.visibility()).param("s", b.state() == null ? "ACTIVE" : b.state())
                    .param("r", b.reciprocal() == null || b.reciprocal()).param("f", date(w, b.from())).param("t", date(w, b.to()))
                    .param("d", blank(b.description())).param("st", FactsService.status(b.status())).update();
        } catch (DuplicateKeyException e) {
            throw new ApiException(HttpStatus.CONFLICT, "Ces deux personnages ont déjà une relation de ce type");
        }
        return Map.of("id", id);
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.strip(); }

    @PatchMapping("/{id}")
    @Transactional
    public void patch(@PathVariable UUID id, @RequestBody Map<String, Object> body) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        requireRelation(w, id);
        List<String> sets = new ArrayList<>();
        var q = new LinkedHashMap<String, Object>();
        for (var e : body.entrySet()) {
            String key = e.getKey();
            Object v = e.getValue();
            switch (key) {
                case "kind" -> { sets.add("kind = :kind"); q.put("kind", kind((String) v)); }
                case "visibility" -> { check(key, (String) v, VISIBILITIES); sets.add("visibility = :visibility"); q.put("visibility", v); }
                case "state" -> { check(key, (String) v, STATES); sets.add("state = :state"); q.put("state", v); }
                case "reciprocal" -> { sets.add("reciprocal = :reciprocal"); q.put("reciprocal", Boolean.TRUE.equals(v)); }
                case "description" -> { sets.add("description = :description"); q.put("description", v == null ? null : blank(v.toString())); }
                case "status" -> { sets.add("validation_status = :status"); q.put("status", FactsService.status((String) v)); }
                case "from" -> { sets.add("from_date_id = :from"); q.put("from", date(w, v)); }
                case "to" -> { sets.add("to_date_id = :to"); q.put("to", date(w, v)); }
                default -> throw ApiException.badRequest("Champ inconnu : " + key);
            }
        }
        if (sets.isEmpty()) return;
        var s = jdbc.sql("update relationships set " + String.join(", ", sets) + " where id = :id and workspace_id = :w");
        for (var e : q.entrySet()) s.param(e.getKey(), e.getValue());
        try {
            s.param("id", id).param("w", w).update();
        } catch (DuplicateKeyException e) {
            throw new ApiException(HttpStatus.CONFLICT, "Ces deux personnages ont déjà une relation de ce type");
        }
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void delete(@PathVariable UUID id) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        if (jdbc.sql("update relationships set deleted_at = now() where id = :i and workspace_id = :w and deleted_at is null")
                .param("i", id).param("w", w).update() == 0) throw ApiException.notFound("Relation");
    }

    private Map<String, Object> requireRelation(UUID w, UUID id) {
        var r = jdbc.sql("select character_a_id, character_b_id from relationships where id = :i and workspace_id = :w and deleted_at is null")
                .param("i", id).param("w", w).query().listOfRows();
        if (r.isEmpty()) throw ApiException.notFound("Relation");
        return r.get(0);
    }

    // ---- Relevés dirigés

    private static void checkIndicators(SnapshotIn b) {
        for (Integer v : new Integer[]{b.att(), b.con(), b.res(), b.loy(), b.ten(), b.amo(), b.dep(), b.com()})
            if (v != null && (v < 0 || v > 100)) throw ApiException.badRequest("Les indicateurs relationnels vont de 0 à 100");
    }

    @PostMapping("/{id}/snapshots")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String, Object> addSnapshot(@PathVariable UUID id, @RequestBody SnapshotIn b) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        var rel = requireRelation(w, id);
        UUID a = (UUID) rel.get("character_a_id"), c = (UUID) rel.get("character_b_id");
        if (b.sourceId() == null || !(b.sourceId().equals(a) || b.sourceId().equals(c)))
            throw ApiException.badRequest("sourceId doit être l'un des deux personnages de la relation");
        UUID target = b.sourceId().equals(a) ? c : a;
        checkIndicators(b);
        UUID sid = UUID.randomUUID();
        jdbc.sql("""
                insert into relationship_snapshots(id, workspace_id, relationship_id, source_id, target_id, date_id, event_id,
                       att, con, res, loy, ten, amo, dep, com, description, chapter_id, validation_status)
                values (:i,:w,:r,:s,:t,:d,:e,:att,:con,:res,:loy,:ten,:amo,:dep,:com,:desc,:ch,:st)
                """).param("i", sid).param("w", w).param("r", id).param("s", b.sourceId()).param("t", target).param("d", date(w, b.date()))
                .param("e", b.eventId()).param("att", b.att()).param("con", b.con()).param("res", b.res()).param("loy", b.loy())
                .param("ten", b.ten()).param("amo", b.amo()).param("dep", b.dep()).param("com", b.com()).param("desc", blank(b.description()))
                .param("ch", b.chapterId()).param("st", FactsService.status(b.status())).update();
        return Map.of("id", sid);
    }

    @PatchMapping("/snapshots/{sid}")
    @Transactional
    public void patchSnapshot(@PathVariable UUID sid, @RequestBody Map<String, Object> body) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        if (jdbc.sql("select count(*) from relationship_snapshots where id = :i and workspace_id = :w").param("i", sid).param("w", w).query(Long.class).single() == 0)
            throw ApiException.notFound("Relevé");
        List<String> sets = new ArrayList<>();
        var q = new LinkedHashMap<String, Object>();
        for (var e : body.entrySet()) {
            String key = e.getKey();
            Object v = e.getValue();
            if (INDICATORS.contains(key)) {
                Integer n = null;
                if (v != null) {
                    if (!(v instanceof Number num) || num.doubleValue() != Math.rint(num.doubleValue()) || num.intValue() < 0 || num.intValue() > 100)
                        throw ApiException.badRequest("« " + key + " » doit être un entier de 0 à 100 (ou vide pour inconnu)");
                    n = num.intValue();
                }
                sets.add(key + " = :" + key);
                q.put(key, n);
            } else switch (key) {
                case "description" -> { sets.add("description = :description"); q.put("description", v == null ? null : blank(v.toString())); }
                case "status" -> { sets.add("validation_status = :status"); q.put("status", FactsService.status((String) v)); }
                case "date" -> { sets.add("date_id = :date"); q.put("date", date(w, v)); }
                case "eventId" -> { sets.add("event_id = :eventId"); q.put("eventId", v == null ? null : UUID.fromString(v.toString())); }
                case "chapterId" -> { sets.add("chapter_id = :chapterId"); q.put("chapterId", v == null ? null : UUID.fromString(v.toString())); }
                default -> throw ApiException.badRequest("Champ inconnu : " + key);
            }
        }
        if (sets.isEmpty()) return;
        var s = jdbc.sql("update relationship_snapshots set " + String.join(", ", sets) + " where id = :id and workspace_id = :w");
        for (var e : q.entrySet()) s.param(e.getKey(), e.getValue());
        s.param("id", sid).param("w", w).update();
    }

    @DeleteMapping("/snapshots/{sid}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void deleteSnapshot(@PathVariable UUID sid) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        if (jdbc.sql("delete from relationship_snapshots where id = :i and workspace_id = :w").param("i", sid).param("w", w).update() == 0)
            throw ApiException.notFound("Relevé");
    }

    // ---- Événements relationnels

    @GetMapping("/events")
    @Transactional(readOnly = true)
    public List<Map<String, Object>> events(@RequestParam(required = false) UUID characterId, @RequestParam(required = false) UUID relationshipId,
                                            @RequestParam(name = "view_mode", required = false) String viewMode,
                                            @RequestParam(name = "as_of", required = false) Integer year,
                                            @RequestParam(name = "as_of_ordinal", required = false) Integer ordinal) {
        UUID w = WorkspaceContext.require().workspaceId();
        Integer k = key(viewMode, year, ordinal);
        var rows = jdbc.sql("""
                select e.id, e.kind, e.description, e.chapter_id, e.validation_status, d.year as d_year, d.label as d_label, d.sort_key as d_sort_key, d.book_id as d_book_id
                from relationship_events e left join narrative_dates d on d.id = e.date_id
                where e.workspace_id = :w and e.deleted_at is null
                  and (cast(:c as uuid) is null or exists (select 1 from relationship_event_characters x where x.event_id = e.id and x.character_id = :c))
                  and (cast(:r as uuid) is null or exists (select 1 from relationship_event_links x where x.event_id = e.id and x.relationship_id = :r))
                order by d.sort_key nulls first, e.created_at
                """).param("w", w).param("c", characterId).param("r", relationshipId).query().listOfRows();
        List<Map<String, Object>> out = new ArrayList<>();
        for (var r : rows) {
            if (!visible(r.get("d_sort_key"), k)) continue;
            if ("reader".equals(viewMode) && !"CONFIRME".equals(r.get("validation_status"))) continue;
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("id", r.get("id"));
            v.put("kind", r.get("kind"));
            v.put("date", DateJson.of(r, "d_"));
            v.put("description", r.get("description"));
            v.put("chapterId", r.get("chapter_id"));
            v.put("validationStatus", r.get("validation_status"));
            v.put("characters", jdbc.sql("select c.id, c.display_name as name from relationship_event_characters x join characters c on c.id = x.character_id where x.event_id = :e order by c.display_name")
                    .param("e", r.get("id")).query().listOfRows());
            v.put("relationshipIds", jdbc.sql("select relationship_id from relationship_event_links where event_id = :e").param("e", r.get("id")).query(UUID.class).list());
            out.add(v);
        }
        return out;
    }

    @PostMapping("/events")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String, Object> addEvent(@RequestBody EventIn b) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        String kind = kind(b.kind());
        UUID id = UUID.randomUUID();
        jdbc.sql("insert into relationship_events(id, workspace_id, kind, date_id, description, chapter_id, validation_status) values (:i,:w,:k,:d,:desc,:c,:s)")
                .param("i", id).param("w", w).param("k", kind).param("d", date(w, b.date())).param("desc", blank(b.description()))
                .param("c", b.chapterId()).param("s", FactsService.status(b.status())).update();
        for (UUID c : new LinkedHashSet<>(b.characterIds() == null ? List.<UUID>of() : b.characterIds())) {
            characters.requireExists(w, c);
            jdbc.sql("insert into relationship_event_characters(event_id, character_id) values (:e,:c)").param("e", id).param("c", c).update();
        }
        for (UUID r : new LinkedHashSet<>(b.relationshipIds() == null ? List.<UUID>of() : b.relationshipIds())) {
            var rel = requireRelation(w, r);
            jdbc.sql("insert into relationship_event_links(event_id, relationship_id) values (:e,:r)").param("e", id).param("r", r).update();
            // Les deux personnages d'une relation liée participent à l'événement
            for (String side : List.of("character_a_id", "character_b_id"))
                jdbc.sql("insert into relationship_event_characters(event_id, character_id) values (:e,:c) on conflict do nothing")
                        .param("e", id).param("c", rel.get(side)).update();
        }
        return Map.of("id", id);
    }

    @DeleteMapping("/events/{eid}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void deleteEvent(@PathVariable UUID eid) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        if (jdbc.sql("update relationship_events set deleted_at = now() where id = :i and workspace_id = :w and deleted_at is null")
                .param("i", eid).param("w", w).update() == 0) throw ApiException.notFound("Événement relationnel");
    }
}
