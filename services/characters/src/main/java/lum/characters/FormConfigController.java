package lum.characters;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lum.characters.FormContext.Ctx;
import lum.common.ApiException;
import lum.common.WorkspaceContext;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Personnalisation des formulaires : pour chaque champ existant, on peut le masquer, le renommer ou lui donner une liste de propositions fixes ;
 * ces réglages valent pour tout (global), un univers, une série ou un tome. Le plus précis l'emporte (tome > série > univers > global).
 * Les champs supplémentaires créés par l'utilisateur suivent les mêmes périmètres (voir CustomFieldController).
 */
@RestController
@RequestMapping("/api/characters/forms")
public class FormConfigController {

    static final List<String> KINDS = List.of("GLOBAL", "UNIVERSE", "SERIES", "BOOK");
    private static final UUID NONE = new UUID(0, 0);

    record OverrideIn(String scopeKind, UUID scopeId, Boolean hidden, String label, List<String> options) {}
    record OptionIn(String fieldKey, String value, UUID universeId, UUID seriesId, UUID bookId, UUID entityId) {}

    private final JdbcClient jdbc;
    private final FormContext contexts;
    private final CustomFieldController custom;

    public FormConfigController(JdbcClient jdbc, FormContext contexts, CustomFieldController custom) {
        this.jdbc = jdbc;
        this.contexts = contexts;
        this.custom = custom;
    }

    private static String entity(String e) {
        if (e == null || !e.matches("[A-Z][A-Z_]{1,30}")) throw ApiException.badRequest("Formulaire inconnu : " + e);
        return e;
    }

    private static String key(String k) {
        if (k == null || !k.matches("[A-Za-z][A-Za-z0-9_]{0,60}")) throw ApiException.badRequest("Champ invalide : " + k);
        return k;
    }

    private static void scope(String kind, UUID id) {
        if (!KINDS.contains(kind)) throw ApiException.badRequest("Périmètre invalide : " + kind + " (GLOBAL, UNIVERSE, SERIES ou BOOK)");
        if (kind.equals("GLOBAL") != (id == null)) throw ApiException.badRequest("Un périmètre autre que global demande un identifiant, et le global n'en a pas");
    }

    private static List<UUID> ids(Set<UUID> s) { return s.isEmpty() ? List.of(NONE) : List.copyOf(s); }

    private Map<String, Map<String, Object>> overridesOf(UUID w, String entity, List<Map<String, Object>> rows) {
        Map<String, Map<String, Object>> out = new LinkedHashMap<>();
        for (var r : rows) {
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("id", r.get("id"));
            v.put("hidden", r.get("hidden"));
            v.put("label", r.get("label"));
            v.put("scopeKind", r.get("scope_kind"));
            v.put("scopeId", r.get("scope_id"));
            v.put("options", jdbc.sql("select value from field_override_options where override_id = :o order by position, value").param("o", r.get("id")).query(String.class).list());
            out.put((String) r.get("field_key"), v);
        }
        return out;
    }

    /** Réglages qui s'appliquent dans ce contexte : global, puis univers, série, tome (le plus précis l'emporte ; plusieurs univers : unies). */
    Map<String, Map<String, Object>> resolve(UUID w, String entity, Ctx c) {
        var rows = jdbc.sql("""
                select * from field_overrides where workspace_id = :w and entity = :e and (scope_kind = 'GLOBAL'
                   or (scope_kind = 'UNIVERSE' and scope_id in (:u)) or (scope_kind = 'SERIES' and scope_id in (:s)) or (scope_kind = 'BOOK' and scope_id in (:b)))
                """).param("w", w).param("e", entity).param("u", ids(c.universes())).param("s", ids(c.series())).param("b", ids(c.books())).query().listOfRows();
        Map<String, Map<String, Object>> out = new LinkedHashMap<>();
        for (String level : KINDS) {
            Map<String, List<Map<String, Object>>> byField = new LinkedHashMap<>();
            for (var r : rows) if (level.equals(r.get("scope_kind"))) byField.computeIfAbsent((String) r.get("field_key"), k -> new ArrayList<>()).add(r);
            for (var e : byField.entrySet()) {
                Map<String, Object> cur = out.computeIfAbsent(e.getKey(), k -> new LinkedHashMap<>(Map.of("hidden", false, "label", "", "options", List.<String>of())));
                boolean allHidden = true;
                String label = null;
                Set<String> options = new LinkedHashSet<>();
                for (var r : e.getValue()) {
                    allHidden &= Boolean.TRUE.equals(r.get("hidden"));
                    if (label == null && r.get("label") != null) label = (String) r.get("label");
                    options.addAll(jdbc.sql("select value from field_override_options where override_id = :o order by position, value").param("o", r.get("id")).query(String.class).list());
                }
                cur.put("hidden", allHidden);
                if (label != null) cur.put("label", label);
                if (!options.isEmpty()) cur.put("options", List.copyOf(options));
            }
        }
        return out;
    }

    /** Formulaire tel qu'il s'applique à un élément ou à un contexte : réglages des champs existants et champs supplémentaires. */
    @GetMapping("/{entity}")
    @Transactional(readOnly = true)
    public Map<String, Object> form(@PathVariable String entity, @RequestParam(required = false) UUID entityId, @RequestParam(required = false) UUID universeId,
                                    @RequestParam(required = false) UUID seriesId, @RequestParam(required = false) UUID bookId) {
        UUID w = WorkspaceContext.require().workspaceId();
        String e = entity(entity);
        Ctx c = contexts.of(w, e, entityId, universeId, seriesId, bookId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("fields", resolve(w, e, c));
        out.put("extras", custom.applicable(w, e, c));
        return out;
    }

    /** Ce qui est réglé exactement à ce périmètre (écran de personnalisation) : réglages des champs et champs supplémentaires. */
    @GetMapping("/{entity}/scope")
    @Transactional(readOnly = true)
    public Map<String, Object> scopeConfig(@PathVariable String entity, @RequestParam String scopeKind, @RequestParam(required = false) UUID scopeId) {
        UUID w = WorkspaceContext.require().workspaceId();
        String e = entity(entity);
        scope(scopeKind, scopeId);
        var rows = jdbc.sql("select * from field_overrides where workspace_id = :w and entity = :e and scope_kind = :k and scope_id is not distinct from cast(:i as uuid)")
                .param("w", w).param("e", e).param("k", scopeKind).param("i", scopeId).query().listOfRows();
        Ctx c = contexts.of(w, e, null, scopeKind.equals("UNIVERSE") ? scopeId : null, scopeKind.equals("SERIES") ? scopeId : null, scopeKind.equals("BOOK") ? scopeId : null);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("own", overridesOf(w, e, rows));
        out.put("effective", resolve(w, e, c));
        out.put("extras", custom.at(w, e, scopeKind, scopeId));
        return out;
    }

    /** Règle un champ existant à ce périmètre : masqué, renommé, liste de propositions (options null = inchangées, [] = aucune). */
    @PutMapping("/{entity}/fields/{fieldKey}")
    @Transactional
    public void put(@PathVariable String entity, @PathVariable String fieldKey, @RequestBody OverrideIn b) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        String e = entity(entity), k = key(fieldKey);
        scope(b.scopeKind(), b.scopeId());
        UUID id = jdbc.sql("select id from field_overrides where workspace_id = :w and entity = :e and field_key = :k and scope_kind = :s and scope_id is not distinct from cast(:i as uuid)")
                .param("w", w).param("e", e).param("k", k).param("s", b.scopeKind()).param("i", b.scopeId()).query(UUID.class).optional().orElse(null);
        String label = b.label() == null || b.label().isBlank() ? null : b.label().strip();
        if (id == null) {
            id = UUID.randomUUID();
            jdbc.sql("insert into field_overrides(id, workspace_id, entity, field_key, scope_kind, scope_id, hidden, label) values (:i,:w,:e,:k,:s,:sid,:h,:l)")
                    .param("i", id).param("w", w).param("e", e).param("k", k).param("s", b.scopeKind()).param("sid", b.scopeId()).param("h", Boolean.TRUE.equals(b.hidden())).param("l", label).update();
        } else {
            if (b.hidden() != null) jdbc.sql("update field_overrides set hidden = :h where id = :i").param("h", b.hidden()).param("i", id).update();
            // le nom : absent = inchangé ; chaîne vide = retour au nom d'origine
            if (b.label() != null) jdbc.sql("update field_overrides set label = :l where id = :i").param("l", label).param("i", id).update();
        }
        if (b.options() != null) {
            jdbc.sql("delete from field_override_options where override_id = :o").param("o", id).update();
            int pos = 1;
            for (String o : new LinkedHashSet<>(b.options())) {
                if (o == null || o.isBlank()) continue;
                jdbc.sql("insert into field_override_options(override_id, value, position) values (:o,:v,:p) on conflict do nothing").param("o", id).param("v", o.strip()).param("p", pos++).update();
            }
        }
    }

    /** Retire le réglage à ce périmètre : le champ retrouve ce qu'il hérite (nom d'origine, visible, saisie libre). */
    @DeleteMapping("/{entity}/fields/{fieldKey}")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    @Transactional
    public void reset(@PathVariable String entity, @PathVariable String fieldKey, @RequestParam String scopeKind, @RequestParam(required = false) UUID scopeId) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        scope(scopeKind, scopeId);
        jdbc.sql("delete from field_overrides where workspace_id = :w and entity = :e and field_key = :k and scope_kind = :s and scope_id is not distinct from cast(:i as uuid)")
                .param("w", w).param("e", entity(entity)).param("k", key(fieldKey)).param("s", scopeKind).param("i", scopeId).update();
    }

    /**
     * Ajoute une proposition à un champ pendant la saisie (« + Nouvelle valeur… ») : au réglage le plus précis qui a déjà une liste dans ce contexte,
     * à défaut au périmètre le plus précis du contexte (tome, série, univers), à défaut en global.
     */
    @PostMapping("/{entity}/options")
    @Transactional
    public void addOption(@PathVariable String entity, @RequestBody OptionIn b) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        String e = entity(entity), k = key(b.fieldKey());
        if (b.value() == null || b.value().isBlank()) throw ApiException.badRequest("Valeur vide");
        Ctx c = contexts.of(w, e, b.entityId(), b.universeId(), b.seriesId(), b.bookId());
        String kind = "GLOBAL";
        UUID sid = null;
        // Réglage déjà doté d'une liste, du plus précis au moins précis
        outer:
        for (String level : List.of("BOOK", "SERIES", "UNIVERSE", "GLOBAL")) {
            Set<UUID> candidates = level.equals("BOOK") ? c.books() : level.equals("SERIES") ? c.series() : level.equals("UNIVERSE") ? c.universes() : new LinkedHashSet<>(java.util.Arrays.asList((UUID) null));
            for (UUID cand : candidates) {
                boolean has = jdbc.sql("""
                        select count(*) from field_overrides o join field_override_options x on x.override_id = o.id
                        where o.workspace_id = :w and o.entity = :e and o.field_key = :k and o.scope_kind = :s and o.scope_id is not distinct from cast(:i as uuid)
                        """).param("w", w).param("e", e).param("k", k).param("s", level).param("i", cand).query(Long.class).single() > 0;
                if (has) { kind = level; sid = cand; break outer; }
            }
        }
        if (kind.equals("GLOBAL") && sid == null) {
            if (!c.books().isEmpty() && b.bookId() != null) { kind = "BOOK"; sid = b.bookId(); }
            else if (!c.series().isEmpty() && b.seriesId() != null) { kind = "SERIES"; sid = b.seriesId(); }
            else if (!c.universes().isEmpty() && b.universeId() != null) { kind = "UNIVERSE"; sid = b.universeId(); }
        }
        put(entity, k, new OverrideIn(kind, sid, null, null, null));
        UUID id = jdbc.sql("select id from field_overrides where workspace_id = :w and entity = :e and field_key = :k and scope_kind = :s and scope_id is not distinct from cast(:i as uuid)")
                .param("w", w).param("e", e).param("k", k).param("s", kind).param("i", sid).query(UUID.class).single();
        jdbc.sql("insert into field_override_options(override_id, value, position) select :o,:v, coalesce(max(position),0)+1 from field_override_options where override_id = :o on conflict do nothing")
                .param("o", id).param("v", b.value().strip()).update();
    }
}
