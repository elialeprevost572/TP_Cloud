package lum.characters;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lum.common.ApiException;
import lum.common.Text;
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

/**
 * Champs personnalisés : l'utilisateur ajoute ses propres champs (texte, nombre, choix, oui/non) aux personnages, armes, pouvoirs,
 * techniques, spécialités, organisations, lieux et intrigues, pour tous les univers ou pour un seul. Les valeurs d'un champ à choix
 * s'enrichissent à la saisie et sont reproposées ensuite ; celles d'un champ texte servent de suggestions.
 */
@RestController
@RequestMapping("/api/characters/custom-fields")
public class CustomFieldController {

    static final Map<String, String> TABLES = Map.of("CHARACTER", "characters", "WEAPON", "weapons", "POWER", "powers", "TECHNIQUE", "techniques",
            "SPECIALTY", "specialties", "ORGANIZATION", "organizations", "PLACE", "places", "PLOTLINE", "plotlines");
    static final Set<String> TYPES = Set.of("TEXT", "LONG_TEXT", "NUMBER", "CHOICE", "BOOLEAN");

    record FieldIn(String entity, UUID universeId, UUID seriesId, UUID bookId, String label, String fieldType, List<String> options) {}
    record OptionIn(String value) {}
    record ValuesIn(String entity, UUID entityId, Map<String, Object> values) {}

    private final JdbcClient jdbc;

    private final FormContext contexts;

    public CustomFieldController(JdbcClient jdbc, FormContext contexts) {
        this.jdbc = jdbc;
        this.contexts = contexts;
    }

    /** Éléments qui portent des valeurs de champs supplémentaires : ceux qui ont leur propre table (le reste ne reçoit que des réglages de champs existants). */
    private static String entity(String e) {
        if (e == null || !TABLES.containsKey(e)) throw ApiException.badRequest("Type d'élément inconnu : " + e + " (" + String.join(", ", new java.util.TreeSet<>(TABLES.keySet())) + ")");
        return e;
    }

    private static final java.util.UUID NONE = new java.util.UUID(0, 0);
    private static List<java.util.UUID> ids(java.util.Set<java.util.UUID> s) { return s.isEmpty() ? List.of(NONE) : List.copyOf(s); }

    private List<Map<String, Object>> withOptions(List<Map<String, Object>> rows) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (var r : rows) {
            Map<String, Object> v = new LinkedHashMap<>(r);
            v.put("options", jdbc.sql("select value from custom_field_options where field_id = :f order by position, value").param("f", r.get("id")).query(String.class).list());
            out.add(v);
        }
        return out;
    }

    private static final String COLUMNS = "id, universe_id as \"universeId\", series_id as \"seriesId\", book_id as \"bookId\", entity, key, label, field_type as \"fieldType\", position";

    /** Champs supplémentaires qui s'appliquent dans ce contexte : communs, ou propres à un de ses univers, séries ou tomes. */
    List<Map<String, Object>> applicable(UUID w, String entity, FormContext.Ctx c) {
        return withOptions(jdbc.sql("select " + COLUMNS + """
                 from custom_fields where workspace_id = :w and entity = :e
                  and (universe_id is null or universe_id in (:u)) and (series_id is null or series_id in (:s)) and (book_id is null or book_id in (:b))
                order by position, label
                """).param("w", w).param("e", entity).param("u", ids(c.universes())).param("s", ids(c.series())).param("b", ids(c.books())).query().listOfRows());
    }

    /** Champs supplémentaires créés exactement à ce périmètre. */
    List<Map<String, Object>> at(UUID w, String entity, String scopeKind, UUID scopeId) {
        String col = switch (scopeKind) { case "UNIVERSE" -> "universe_id"; case "SERIES" -> "series_id"; case "BOOK" -> "book_id"; default -> null; };
        String where = col == null ? "universe_id is null and series_id is null and book_id is null" : col + " = :i";
        var q = jdbc.sql("select " + COLUMNS + " from custom_fields where workspace_id = :w and entity = :e and " + where + " order by position, label").param("w", w).param("e", entity);
        if (col != null) q.param("i", scopeId);
        return withOptions(q.query().listOfRows());
    }

    private static String slug(String label) {
        String s = Text.normalize(label).replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
        if (s.isEmpty()) throw ApiException.badRequest("Le nom du champ doit contenir des lettres ou des chiffres");
        return s.length() > 60 ? s.substring(0, 60) : s;
    }

    /** all=true : tous les champs (écran de gestion) ; sinon ceux qui s'appliquent au contexte donné (élément édité, univers, série ou tome). */
    @GetMapping
    public List<Map<String, Object>> list(@RequestParam(required = false) String entity, @RequestParam(required = false) UUID entityId, @RequestParam(required = false) UUID universeId,
                                          @RequestParam(required = false) UUID seriesId, @RequestParam(required = false) UUID bookId,
                                          @RequestParam(defaultValue = "false") boolean all) {
        UUID w = WorkspaceContext.require().workspaceId();
        if (all) {
            return withOptions(jdbc.sql("select " + COLUMNS + " from custom_fields where workspace_id = :w and (cast(:e as text) is null or entity = :e) order by position, label")
                    .param("w", w).param("e", entity == null ? null : entity(entity)).query().listOfRows());
        }
        String e = entity(entity);
        return applicable(w, e, contexts.of(w, e, entityId, universeId, seriesId, bookId));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String, Object> create(@RequestBody FieldIn b) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        String ent = entity(b.entity());
        if (b.label() == null || b.label().isBlank()) throw ApiException.badRequest("Le nom du champ est obligatoire");
        String type = b.fieldType() == null ? "TEXT" : b.fieldType();
        if (!TYPES.contains(type)) throw ApiException.badRequest("Type de champ invalide : " + type);
        UUID id = UUID.randomUUID();
        try {
            jdbc.sql("""
                    insert into custom_fields(id, workspace_id, universe_id, series_id, book_id, entity, key, label, field_type, position)
                    select :i,:w,:u,:sr,:bk,:e,:k,:l,:t, coalesce(max(position),0)+1 from custom_fields where workspace_id = :w and entity = :e
                    """).param("i", id).param("w", w).param("u", b.universeId()).param("sr", b.seriesId()).param("bk", b.bookId()).param("e", ent).param("k", slug(b.label())).param("l", b.label().strip()).param("t", type).update();
        } catch (DuplicateKeyException e) {
            throw new ApiException(HttpStatus.CONFLICT, "Un champ de ce nom existe déjà pour ces éléments");
        }
        if (b.options() != null) for (String o : b.options()) addOption(id, o);
        return Map.of("id", id);
    }

    private void requireField(UUID w, UUID id) {
        if (jdbc.sql("select count(*) from custom_fields where id = :i and workspace_id = :w").param("i", id).param("w", w).query(Long.class).single() == 0)
            throw ApiException.notFound("Champ personnalisé");
    }

    @PatchMapping("/{id}")
    @Transactional
    public void patch(@PathVariable UUID id, @RequestBody Map<String, Object> body) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        requireField(w, id);
        for (var e : body.entrySet()) {
            switch (e.getKey()) {
                case "label" -> {
                    if (e.getValue() == null || e.getValue().toString().isBlank()) throw ApiException.badRequest("Le nom du champ est obligatoire");
                    // La clé technique reste stable : renommer ne casse rien
                    jdbc.sql("update custom_fields set label = :l where id = :i").param("l", e.getValue().toString().strip()).param("i", id).update();
                }
                case "position" -> jdbc.sql("update custom_fields set position = :p where id = :i").param("p", ((Number) e.getValue()).intValue()).param("i", id).update();
                default -> throw ApiException.badRequest("Champ modifiable : label ou position (le type ne change pas une fois créé)");
            }
        }
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void delete(@PathVariable UUID id) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        if (jdbc.sql("delete from custom_fields where id = :i and workspace_id = :w").param("i", id).param("w", w).update() == 0) throw ApiException.notFound("Champ personnalisé");
    }

    private void addOption(UUID field, String raw) {
        if (raw == null || raw.isBlank()) return;
        jdbc.sql("insert into custom_field_options(field_id, value, position) select :f,:v, coalesce(max(position),0)+1 from custom_field_options where field_id = :f on conflict do nothing")
                .param("f", field).param("v", raw.strip()).update();
    }

    @PostMapping("/{id}/options")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public void addOption(@PathVariable UUID id, @RequestBody OptionIn b) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        requireField(w, id);
        if (!"CHOICE".equals(jdbc.sql("select field_type from custom_fields where id = :i").param("i", id).query(String.class).single()))
            throw ApiException.badRequest("Seul un champ à choix a une liste de valeurs");
        if (b.value() == null || b.value().isBlank()) throw ApiException.badRequest("Valeur vide");
        addOption(id, b.value());
    }

    @DeleteMapping("/{id}/options")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void removeOption(@PathVariable UUID id, @RequestParam String value) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        requireField(w, id);
        jdbc.sql("delete from custom_field_options where field_id = :f and value = :v").param("f", id).param("v", value).update();
    }

    // ---- Valeurs

    @GetMapping("/values")
    public Map<String, Object> values(@RequestParam String entity, @RequestParam UUID entityId) {
        UUID w = WorkspaceContext.require().workspaceId();
        entity(entity);
        Map<String, Object> out = new LinkedHashMap<>();
        for (var r : jdbc.sql("""
                select v.field_id, v.value from custom_field_values v join custom_fields f on f.id = v.field_id
                where v.workspace_id = :w and v.entity_id = :e and f.entity = :t
                """).param("w", w).param("e", entityId).param("t", entity).query().listOfRows()) out.put(r.get("field_id").toString(), r.get("value"));
        return out;
    }

    /** Enregistre les valeurs données ; une valeur vide efface. Une valeur nouvelle d'un champ à choix rejoint la liste des choix. */
    @PutMapping("/values")
    @Transactional
    public void setValues(@RequestBody ValuesIn b) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        String ent = entity(b.entity());
        if (b.entityId() == null) throw ApiException.badRequest("entityId requis");
        if (jdbc.sql("select count(*) from " + TABLES.get(ent) + " where id = :i and workspace_id = :w").param("i", b.entityId()).param("w", w).query(Long.class).single() == 0)
            throw ApiException.notFound("Élément");
        if (b.values() == null) return;
        for (var e : b.values().entrySet()) {
            UUID fieldId;
            try { fieldId = UUID.fromString(e.getKey()); } catch (IllegalArgumentException ex) { throw ApiException.badRequest("Identifiant de champ invalide : " + e.getKey()); }
            var def = jdbc.sql("select field_type, label from custom_fields where id = :i and workspace_id = :w and entity = :t").param("i", fieldId).param("w", w).param("t", ent).query().listOfRows();
            if (def.isEmpty()) throw ApiException.badRequest("Ce champ ne s'applique pas à ce type d'élément");
            String type = (String) def.get(0).get("field_type"), label = (String) def.get(0).get("label");
            String v = e.getValue() == null ? "" : e.getValue().toString().strip();
            if (v.isEmpty()) {
                jdbc.sql("delete from custom_field_values where field_id = :f and entity_id = :e").param("f", fieldId).param("e", b.entityId()).update();
                continue;
            }
            switch (type) {
                case "NUMBER" -> {
                    try { new java.math.BigDecimal(v.replace(',', '.')); } catch (NumberFormatException ex) { throw ApiException.badRequest("« " + label + " » doit être un nombre"); }
                    v = v.replace(',', '.');
                }
                case "BOOLEAN" -> {
                    if (!v.equals("true") && !v.equals("false")) throw ApiException.badRequest("« " + label + " » : oui ou non");
                }
                case "CHOICE" -> addOption(fieldId, v);
                default -> { }
            }
            jdbc.sql("insert into custom_field_values(field_id, entity_id, workspace_id, value) values (:f,:e,:w,:v) on conflict (field_id, entity_id) do update set value = excluded.value")
                    .param("f", fieldId).param("e", b.entityId()).param("w", w).param("v", v).update();
        }
    }
}
