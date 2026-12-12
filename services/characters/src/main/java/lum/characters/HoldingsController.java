package lum.characters;

import java.util.ArrayList;
import java.util.LinkedHashMap;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Ce qu'un personnage possède ou maîtrise : armes (possession historisée), pouvoirs, techniques, spécialités.
 * L'élément vient du registre (RegistryController), le lien porte les dates et les détails propres au personnage.
 * Acquérir une arme ou un pouvoir ne modifie jamais les statistiques du personnage.
 */
@RestController
@RequestMapping("/api/characters/{id}/holdings")
public class HoldingsController {

    enum Kind { DATE, TEXT }

    /** key = clé JSON ; column = colonne de la table de liaison. */
    record F(String key, String column, Kind kind) {}

    /** Table de liaison, colonne de l'élément, présence d'un workspace_id et d'un statut de validation, champs propres. */
    record Spec(String table, String itemTable, String itemColumn, boolean workspaceColumn, boolean status, List<F> fields) {}

    static final Map<String, Spec> SPECS = Map.of(
            "weapons", new Spec("weapon_ownership", "weapons", "weapon_id", true, true, List.of(
                    new F("from", "from_date_id", Kind.DATE), new F("to", "to_date_id", Kind.DATE),
                    new F("acquisitionMode", "acquisition_mode", Kind.TEXT), new F("masteryLevel", "mastery_level", Kind.TEXT), new F("comment", "comment", Kind.TEXT))),
            "powers", new Spec("character_powers", "powers", "power_id", true, true, List.of(
                    new F("from", "from_date_id", Kind.DATE), new F("awakened", "awakened_date_id", Kind.DATE), new F("to", "lost_date_id", Kind.DATE),
                    new F("masteryLevel", "mastery_level", Kind.TEXT), new F("restrictions", "restrictions", Kind.TEXT), new F("comment", "comment", Kind.TEXT))),
            "techniques", new Spec("technique_users", "techniques", "technique_id", false, true, List.of(
                    new F("from", "first_mastery_date_id", Kind.DATE), new F("firstUse", "first_use_date_id", Kind.DATE), new F("comment", "comment", Kind.TEXT))),
            "specialties", new Spec("character_specialties", "specialties", "specialty_id", false, false, List.of()));

    private final JdbcClient jdbc;
    private final CharacterService characters;
    private final RegistryController registry;
    private final Dates dates;

    public HoldingsController(JdbcClient jdbc, CharacterService characters, RegistryController registry, Dates dates) {
        this.jdbc = jdbc;
        this.characters = characters;
        this.registry = registry;
        this.dates = dates;
    }

    private static Spec spec(String type) {
        Spec s = SPECS.get(type);
        if (s == null) throw ApiException.notFound("Type de rattachement");
        return s;
    }

    @GetMapping("/{type}")
    public List<Map<String, Object>> list(@PathVariable UUID id, @PathVariable String type) {
        UUID w = WorkspaceContext.require().workspaceId();
        characters.requireExists(w, id);
        Spec s = spec(type);
        StringBuilder sql = new StringBuilder("select l.id, i.id as item_id, i.name");
        StringBuilder joins = new StringBuilder();
        for (F f : s.fields()) {
            if (f.kind() == Kind.TEXT) sql.append(", l.").append(f.column()).append(" as \"").append(f.key()).append('"');
            else {
                String a = "d_" + f.key().toLowerCase(); // PostgreSQL met les identifiants non guillemetés en minuscules
                sql.append(", ").append(a).append(".year as ").append(a).append("_year, ").append(a).append(".label as ").append(a).append("_label, ")
                        .append(a).append(".sort_key as ").append(a).append("_sort_key, ").append(a).append(".book_id as ").append(a).append("_book_id");
                joins.append(" left join narrative_dates ").append(a).append(" on ").append(a).append(".id = l.").append(f.column());
            }
        }
        if (s.status()) sql.append(", l.validation_status");
        sql.append(" from ").append(s.table()).append(" l join ").append(s.itemTable()).append(" i on i.id = l.").append(s.itemColumn()).append(joins)
                .append(" where l.character_id = :c order by ");
        sql.append(s.fields().stream().anyMatch(f -> f.key().equals("from")) ? "d_from.sort_key nulls first, " : "").append("i.name");
        List<Map<String, Object>> out = new ArrayList<>();
        for (var r : jdbc.sql(sql.toString()).param("c", id).query().listOfRows()) {
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("id", r.get("id"));
            v.put("itemId", r.get("item_id"));
            v.put("name", r.get("name"));
            for (F f : s.fields()) v.put(f.key(), f.kind() == Kind.TEXT ? r.get(f.key()) : DateJson.of(r, "d_" + f.key().toLowerCase() + "_"));
            if (s.status()) v.put("validationStatus", r.get("validation_status"));
            out.add(v);
        }
        return out;
    }

    @PostMapping("/{type}")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String, Object> add(@PathVariable UUID id, @PathVariable String type, @RequestBody Map<String, Object> body) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        characters.requireExists(w, id);
        Spec s = spec(type);
        RegistryController.Kind kind = RegistryController.kind(type);
        Set<String> own = new java.util.HashSet<>(s.fields().stream().map(F::key).toList());
        for (String k : body.keySet())
            if (!own.contains(k) && !k.equals("itemId") && !k.equals("status") && !kind.cols().containsKey(k))
                throw ApiException.badRequest("Champ inconnu : " + k);

        UUID item;
        if (body.get("itemId") != null) {
            try { item = UUID.fromString(body.get("itemId").toString()); } catch (IllegalArgumentException e) { throw ApiException.badRequest("« itemId » invalide"); }
            if (jdbc.sql("select count(*) from " + s.itemTable() + " where id = :i and workspace_id = :w").param("i", item).param("w", w).query(Long.class).single() == 0)
                throw ApiException.notFound("Élément du registre");
        } else {
            item = registry.findOrCreate(w, type, body.get("name") == null ? null : body.get("name").toString(), body);
        }

        UUID link = UUID.randomUUID();
        List<String> columns = new ArrayList<>(List.of("id", "character_id", s.itemColumn()));
        List<Object> params = new ArrayList<>(List.of(link, id, item));
        if (s.workspaceColumn()) { columns.add("workspace_id"); params.add(w); }
        if (s.status()) { columns.add("validation_status"); params.add(FactsService.status(text(body.get("status")))); }
        for (F f : s.fields()) {
            if (!body.containsKey(f.key())) continue;
            columns.add(f.column());
            params.add(f.kind() == Kind.DATE ? dateId(w, body.get(f.key())) : text(body.get(f.key())));
        }
        StringBuilder holders = new StringBuilder();
        for (int i = 0; i < columns.size(); i++) holders.append(i == 0 ? "" : ",").append(":p").append(i);
        try {
            var q = jdbc.sql("insert into " + s.table() + "(" + String.join(",", columns) + ") values (" + holders + ")");
            for (int i = 0; i < params.size(); i++) q.param("p" + i, params.get(i));
            q.update();
        } catch (DuplicateKeyException e) {
            throw new ApiException(HttpStatus.CONFLICT, "Ce personnage est déjà rattaché à cet élément");
        }
        return Map.of("id", link, "itemId", item);
    }

    @PatchMapping("/{type}/{linkId}")
    @Transactional
    public void patch(@PathVariable UUID id, @PathVariable String type, @PathVariable UUID linkId, @RequestBody Map<String, Object> body) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        characters.requireExists(w, id);
        Spec s = spec(type);
        if (jdbc.sql("select count(*) from " + s.table() + " where id = :l and character_id = :c").param("l", linkId).param("c", id).query(Long.class).single() == 0)
            throw ApiException.notFound("Rattachement");
        Map<String, F> byKey = new LinkedHashMap<>();
        for (F f : s.fields()) byKey.put(f.key(), f);
        List<String> sets = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        for (var e : body.entrySet()) {
            if (e.getKey().equals("status") && s.status()) {
                sets.add("validation_status = :p" + params.size());
                params.add(FactsService.status(text(e.getValue())));
                continue;
            }
            F f = byKey.get(e.getKey());
            if (f == null) throw ApiException.badRequest("Champ non modifiable : " + e.getKey());
            sets.add(f.column() + " = :p" + params.size());
            params.add(f.kind() == Kind.DATE ? dateId(w, e.getValue()) : text(e.getValue()));
        }
        if (sets.isEmpty()) return;
        var q = jdbc.sql("update " + s.table() + " set " + String.join(", ", sets) + " where id = :l and character_id = :c");
        for (int i = 0; i < params.size(); i++) q.param("p" + i, params.get(i));
        q.param("l", linkId).param("c", id).update();
    }

    @DeleteMapping("/{type}/{linkId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void remove(@PathVariable UUID id, @PathVariable String type, @PathVariable UUID linkId) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        characters.requireExists(w, id);
        if (jdbc.sql("delete from " + spec(type).table() + " where id = :l and character_id = :c").param("l", linkId).param("c", id).update() == 0)
            throw ApiException.notFound("Rattachement");
    }

    private static String text(Object o) { return o == null || o.toString().isBlank() ? null : o.toString().strip(); }

    private UUID dateId(UUID w, Object raw) {
        D d = DateJson.parse(raw);
        return d == null ? null : dates.findOrCreate(w, d);
    }
}
