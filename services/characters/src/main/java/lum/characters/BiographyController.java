package lum.characters;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lum.characters.ChildCrud.Field;
import lum.characters.ChildCrud.Spec;
import lum.common.ApiException;
import lum.common.WorkspaceContext;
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

/** Abécédaire biographique : 20 rubriques dans un ordre fixe, assemblées à partir de données structurées et datées. */
@RestController
@RequestMapping("/api/characters/{id}")
public class BiographyController {

    public static final List<String> TRAIT_CATEGORIES = List.of("PERSONNALITE", "QUALITE", "DEFAUT", "HABITUDE", "INTERET", "PEUR", "MOTIVATION", "OBJECTIF", "FAIBLESSE");

    static final Map<String, Spec> SPECS = Map.of(
            "traits", new Spec("Trait", "character_traits", List.of(
                    Field.choice("category", "category", true, Set.copyOf(TRAIT_CATEGORIES)), Field.required("label", "label"), Field.text("description", "description"),
                    Field.integer("intensity", "intensity", 0, 100), Field.date("from", "from_date_id"), Field.date("to", "to_date_id"),
                    Field.text("trigger", "trigger_event"), Field.status()), "from"),
            "physical", new Spec("Apparence", "character_physical", List.of(
                    Field.date("from", "from_date_id"), Field.integer("heightCm", "height_cm", 0, 1000), Field.integer("weightKg", "weight_kg", 0, 2000),
                    Field.text("eyeColor", "eye_color"), Field.text("hairColor", "hair_color"), Field.text("build", "build"),
                    Field.text("distinguishingMarks", "distinguishing_marks"), Field.text("scars", "scars"), Field.text("clothingStyle", "clothing_style"),
                    Field.text("accessories", "accessories"), Field.text("notes", "notes"), Field.status()), "from"),
            "development", new Spec("Évolution", "character_development", List.of(
                    Field.choice("kind", "kind", false, Set.of("EVOLUTION", "EVENEMENT_DETERMINANT")), Field.date("date", "date_id"), Field.required("description", "description"),
                    Field.text("trigger", "trigger_event"), Field.text("consequences", "consequences"), Field.text("emotionalState", "emotional_state"),
                    Field.text("goals", "current_goals"), Field.text("motivationChanges", "motivation_changes"), Field.status()), "date"),
            "quotations", new Spec("Citation", "quotations", List.of(
                    Field.required("text", "text"), Field.date("date", "date_id"), Field.text("context", "context"), Field.status()), "date"),
            "secrets", new Spec("Secret", "character_secrets", List.of(
                    Field.required("title", "title"), Field.text("description", "description"), Field.text("knownBy", "known_by"),
                    Field.date("revealed", "revealed_date_id"), Field.status()), "revealed"),
            "places", new Spec("Lieu", "character_places", List.of(
                    Field.ref("placeId", "place_id", "places", true),
                    Field.choice("relation", "relation", false, Set.of("NAISSANCE", "RESIDENCE", "SEJOUR", "VISITE", "DECES", "AUTRE")),
                    Field.date("from", "from_date_id"), Field.date("to", "to_date_id"), Field.status()), "from"));

    /** Rubriques dans l'ordre normalisé (cahier des charges §8.1). */
    public static final List<String[]> SECTIONS = List.of(
            new String[]{"identity", "Identité"}, new String[]{"origins", "Origines et famille"}, new String[]{"physical", "Apparence physique"},
            new String[]{"personality", "Personnalité"}, new String[]{"qualities", "Qualités"}, new String[]{"flaws", "Défauts"},
            new String[]{"habits", "Habitudes"}, new String[]{"interests", "Centres d'intérêt"}, new String[]{"fears", "Peurs"},
            new String[]{"motivations", "Motivations"}, new String[]{"goals", "Objectifs"}, new String[]{"weaknesses", "Faiblesses psychologiques"},
            new String[]{"relations", "Relations principales"}, new String[]{"evolution", "Évolution personnelle"}, new String[]{"turningPoints", "Événements déterminants"},
            new String[]{"secrets", "Secrets"}, new String[]{"appearances", "Apparitions dans les chapitres"}, new String[]{"quotations", "Citations"},
            new String[]{"plotlines", "Intrigues personnelles"}, new String[]{"finalSituation", "Situation finale"});

    private static final Map<String, String> TRAIT_SECTION = Map.of("PERSONNALITE", "personality", "QUALITE", "qualities", "DEFAUT", "flaws", "HABITUDE", "habits",
            "INTERET", "interests", "PEUR", "fears", "MOTIVATION", "motivations", "OBJECTIF", "goals", "FAIBLESSE", "weaknesses");

    private final JdbcClient jdbc;
    private final CharacterService characters;
    private final ChildCrud crud;

    private final RelationshipController relationships;

    public BiographyController(JdbcClient jdbc, CharacterService characters, ChildCrud crud, RelationshipController relationships) {
        this.relationships = relationships;
        this.jdbc = jdbc;
        this.characters = characters;
        this.crud = crud;
    }

    private static Spec spec(String kind) {
        Spec s = SPECS.get(kind);
        if (s == null) throw ApiException.notFound("Rubrique");
        return s;
    }

    // ---- Saisie : traits, apparence, évolution, citations

    @GetMapping("/bio/{kind}")
    public List<Map<String, Object>> list(@PathVariable UUID id, @PathVariable String kind) {
        UUID w = WorkspaceContext.require().workspaceId();
        characters.requireExists(w, id);
        return crud.list(spec(kind), w, id);
    }

    @PostMapping("/bio/{kind}")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String, Object> create(@PathVariable UUID id, @PathVariable String kind, @RequestBody Map<String, Object> body) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        characters.requireExists(w, id);
        return Map.of("id", crud.create(spec(kind), w, id, body));
    }

    @PatchMapping("/bio/{kind}/{rowId}")
    @Transactional
    public void patch(@PathVariable UUID id, @PathVariable String kind, @PathVariable UUID rowId, @RequestBody Map<String, Object> body) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        characters.requireExists(w, id);
        crud.patch(spec(kind), w, id, rowId, body);
    }

    @DeleteMapping("/bio/{kind}/{rowId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void delete(@PathVariable UUID id, @PathVariable String kind, @PathVariable UUID rowId) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        characters.requireExists(w, id);
        crud.delete(spec(kind), w, id, rowId);
    }

    // ---- Lecture : la fiche biographique

    @GetMapping("/biography")
    public Map<String, Object> biography(@PathVariable UUID id,
                                         @RequestParam(name = "view_mode", required = false) String viewMode,
                                         @RequestParam(name = "as_of", required = false) Integer year,
                                         @RequestParam(name = "as_of_ordinal", required = false) Integer ordinal) {
        UUID w = WorkspaceContext.require().workspaceId();
        characters.requireExists(w, id);
        Integer k = null;
        boolean reader = false;
        String mode = viewMode == null ? "author" : viewMode;
        switch (mode) {
            case "author" -> { }
            case "chronological" -> {
                if (year == null) throw ApiException.badRequest("as_of (année) requis en mode chronologique");
                k = year * 10000 + (ordinal == null ? 9999 : ordinal);
            }
            case "reader" -> {
                if (year == null) throw ApiException.badRequest("as_of (année) requis en mode lecteur");
                k = year * 10000 + (ordinal == null ? 9999 : ordinal);
                reader = true;
            }
            default -> throw ApiException.badRequest("view_mode invalide : " + mode);
        }
        return sheet(w, id, k, reader);
    }

    private static boolean visible(Object date, Integer k) {
        if (k == null || date == null) return true;
        return ((Number) ((Map<?, ?>) date).get("sortKey")).intValue() <= k;
    }

    /** Lignes visibles à la date k ; une fin postérieure à k n'est pas encore connue. */
    private List<Map<String, Object>> visibleRows(String kind, UUID w, UUID id, String dateKey, Integer k, boolean reader) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (var r : crud.list(spec(kind), w, id)) {
            if (!visible(r.get(dateKey), k)) continue;
            if (reader && !"CONFIRME".equals(r.get("validationStatus"))) continue;
            Map<String, Object> v = new LinkedHashMap<>(r);
            if (v.containsKey("to") && !visible(v.get("to"), k)) v.put("to", null);
            out.add(v);
        }
        return out;
    }

    Map<String, Object> sheet(UUID w, UUID id, Integer k, boolean reader) {
        var c = jdbc.sql("select display_name, gender, species, birth_year, importance, description, origin, family_note, final_situation from characters where id = :i and workspace_id = :w")
                .param("i", id).param("w", w).query().singleRow();
        Map<String, Object> sections = new LinkedHashMap<>();

        Map<String, Object> identity = new LinkedHashMap<>();
        identity.put("displayName", c.get("display_name"));
        identity.put("names", jdbc.sql("select kind, value from character_names where character_id = :c order by kind, position").param("c", id).query().listOfRows());
        identity.put("aliases", jdbc.sql("select value, category from character_aliases where character_id = :c and source = 'MANUAL' and is_active order by value").param("c", id).query().listOfRows());
        identity.put("gender", c.get("gender"));
        identity.put("species", c.get("species"));
        identity.put("birthYear", c.get("birth_year"));
        identity.put("importance", c.get("importance"));
        identity.put("description", c.get("description"));
        sections.put("identity", identity);

        Map<String, Object> origins = new LinkedHashMap<>();
        origins.put("origin", c.get("origin"));
        origins.put("familyNote", c.get("family_note"));
        List<Map<String, Object>> parents = new ArrayList<>();
        for (var r : jdbc.sql("""
                select o.name as organization, m.validation_status, f.year as f_year, f.label as f_label, f.sort_key as f_sort_key, f.book_id as f_book_id
                from organization_memberships m join organizations o on o.id = m.organization_id left join narrative_dates f on f.id = m.from_date_id
                where m.character_id = :c and m.relation_kind = 'PARENT' order by f.sort_key nulls first, o.name
                """).param("c", id).query().listOfRows()) {
            var from = DateJson.of(r, "f_");
            if (!visible(from, k)) continue;
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("organization", r.get("organization"));
            v.put("from", from);
            v.put("validationStatus", r.get("validation_status"));
            parents.add(v);
        }
        origins.put("parents", parents);
        sections.put("origins", origins);

        // Apparence : l'ensemble des relevés connus, le plus récent à la date consultée en dernier
        sections.put("physical", visibleRows("physical", w, id, "from", k, reader));

        for (String[] s : SECTIONS) if (TRAIT_SECTION.containsValue(s[0])) sections.put(s[0], new ArrayList<Map<String, Object>>());
        for (var t : visibleRows("traits", w, id, "from", k, reader)) {
            @SuppressWarnings("unchecked")
            var list = (List<Map<String, Object>>) sections.get(TRAIT_SECTION.get((String) t.get("category")));
            list.add(t);
        }
        sections.put("relations", relationships.relations(w, id, null, null, k, null, reader, null));
        var evolutions = new ArrayList<Map<String, Object>>();
        var turning = new ArrayList<Map<String, Object>>();
        for (var d : visibleRows("development", w, id, "date", k, reader)) ("EVENEMENT_DETERMINANT".equals(d.get("kind")) ? turning : evolutions).add(d);
        sections.put("evolution", evolutions);
        sections.put("turningPoints", turning);
        // Secrets : en mode chronologique, seuls ceux déjà révélés à la date consultée sont visibles
        var secrets = new ArrayList<Map<String, Object>>();
        for (var sec : crud.list(spec("secrets"), w, id)) {
            if (k != null && (sec.get("revealed") == null || !visible(sec.get("revealed"), k))) continue;
            if (reader && !"CONFIRME".equals(sec.get("validationStatus"))) continue;
            secrets.add(sec);
        }
        sections.put("secrets", secrets);
        origins.put("places", jdbc.sql("""
                select p.id as place_id, p.name, cp.relation, f.year as f_year, f.label as f_label, f.sort_key as f_sort_key, f.book_id as f_book_id
                from character_places cp join places p on p.id = cp.place_id left join narrative_dates f on f.id = cp.from_date_id
                where cp.character_id = :c and (cast(:k as int) is null or f.sort_key is null or f.sort_key <= :k)
                order by f.sort_key nulls first, p.name
                """).param("c", id).param("k", k).query().listOfRows().stream().map(r -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("placeId", r.get("place_id")); m.put("name", r.get("name")); m.put("relation", r.get("relation")); m.put("from", DateJson.of(r, "f_"));
                    return m;
                }).toList());
        List<Map<String, Object>> appearances = new ArrayList<>();
        for (var a : jdbc.sql("select chapter_id, book_id, importance, mention_count from character_appearances where character_id = :c order by book_id, chapter_id").param("c", id).query().listOfRows()) {
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("chapterId", a.get("chapter_id"));
            v.put("bookId", a.get("book_id"));
            v.put("importance", a.get("importance"));
            v.put("mentionCount", a.get("mention_count"));
            appearances.add(v);
        }
        sections.put("appearances", appearances);
        sections.put("quotations", visibleRows("quotations", w, id, "date", k, reader));
        sections.put("plotlines", jdbc.sql("""
                select p.id, p.title, p.plot_type, p.status, p.description, pc.role, s.year as s_year, s.label as s_label, s.sort_key as s_sort_key, s.book_id as s_book_id,
                       e.year as e_year, e.label as e_label, e.sort_key as e_sort_key, e.book_id as e_book_id
                from plotline_characters pc join plotlines p on p.id = pc.plotline_id and p.deleted_at is null
                  left join narrative_dates s on s.id = p.start_date_id left join narrative_dates e on e.id = p.end_date_id
                where pc.character_id = :c and (cast(:k as int) is null or s.sort_key is null or s.sort_key <= :k)
                order by s.sort_key nulls first, p.title
                """).param("c", id).param("k", k).query().listOfRows().stream().map(r -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", r.get("id")); m.put("title", r.get("title")); m.put("type", r.get("plot_type")); m.put("description", r.get("description"));
                    m.put("role", r.get("role")); m.put("from", DateJson.of(r, "s_"));
                    // une intrigue résolue après la date consultée est encore en cours à cette date
                    boolean ended = k == null ? "RESOLUE".equals(r.get("status")) || "ABANDONNEE".equals(r.get("status")) : r.get("e_sort_key") != null && ((Number) r.get("e_sort_key")).intValue() <= k;
                    m.put("status", k != null && !ended ? "EN_COURS" : r.get("status"));
                    m.put("to", k == null || ended ? DateJson.of(r, "e_") : null);
                    return m;
                }).toList());
        sections.put("finalSituation", c.get("final_situation"));

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        out.put("displayName", c.get("display_name"));
        out.put("asOf", k == null ? null : Map.of("year", k / 10000, "ordinal", k % 10000));
        out.put("sectionOrder", SECTIONS.stream().map(s -> Map.of("key", s[0], "title", s[1])).toList());
        out.put("sections", sections);
        return out;
    }
}
