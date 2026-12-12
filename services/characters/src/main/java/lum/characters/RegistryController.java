package lum.characters;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lum.common.ApiException;
import lum.common.Patches;
import lum.common.Patches.Col;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Registres indépendants : armes, pouvoirs, techniques, spécialités. Un élément existe une seule fois et se rattache à
 * plusieurs personnages (voir HoldingsController). Les techniques exigent éventuellement des armes et des pouvoirs.
 */
@RestController
@RequestMapping("/api/characters/registry")
public class RegistryController {

    public static final List<String> TECHNIQUE_CATEGORIES = List.of(
            "MARTIALE", "ELEMENTAIRE", "DEFENSIVE", "OFFENSIVE", "DEPLACEMENT", "SOUTIEN", "INTERDITE", "ULTIME", "COMBINEE");

    /** table du registre, table de liaison et sa colonne vers l'élément, champs modifiables (clé JSON → colonne). */
    record Kind(String table, String linkTable, String linkItem, Map<String, Col> cols) {}

    static final Map<String, Kind> KINDS = Map.of(
            "weapons", new Kind("weapons", "weapon_ownership", "weapon_id", cols(
                    "name", Col.requiredText("name"), "description", Col.text("description"), "weaponType", Col.text("weapon_type"),
                    "material", Col.text("material"), "appearance", Col.text("appearance"), "properties", Col.text("properties"),
                    "specialAbilities", Col.text("special_abilities"), "limitations", Col.text("limitations"), "origin", Col.text("origin"),
                    "creator", Col.text("creator"))),
            "powers", new Kind("powers", "character_powers", "power_id", cols(
                    "name", Col.requiredText("name"), "description", Col.text("description"), "domain", Col.text("domain"),
                    "origin", Col.text("origin"), "conditions", Col.text("conditions"), "limitations", Col.text("limitations"),
                    "effects", Col.text("effects"), "nature", Col.text("nature"))),
            "techniques", new Kind("techniques", "technique_users", "technique_id", cols(
                    "name", Col.requiredText("name"), "description", Col.text("description"), "category", Col.text("category"),
                    "effects", Col.text("effects"), "conditions", Col.text("conditions"), "limitations", Col.text("limitations"),
                    "drawbacks", Col.text("drawbacks"), "dangerLevel", Col.integer("danger_level"), "isUltimate", Col.requiredBool("is_ultimate"))),
            "specialties", new Kind("specialties", "character_specialties", "specialty_id", cols(
                    "name", Col.requiredText("name"), "description", Col.text("description"))));

    private static Map<String, Col> cols(Object... kv) {
        Map<String, Col> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], (Col) kv[i + 1]);
        return m;
    }

    private static final Map<String, String> ENTITY = Map.of("weapons", "WEAPON", "powers", "POWER", "techniques", "TECHNIQUE", "specialties", "SPECIALTY");

    private final JdbcClient jdbc;
    private final UniverseService universes;

    public RegistryController(JdbcClient jdbc, UniverseService universes) { this.jdbc = jdbc; this.universes = universes; }

    static Kind kind(String type) {
        Kind k = KINDS.get(type);
        if (k == null) throw ApiException.notFound("Registre");
        return k;
    }

    private static String select(Kind k) {
        StringBuilder sb = new StringBuilder("select t.id");
        for (var e : k.cols().entrySet()) sb.append(", t.").append(e.getValue().column()).append(" as \"").append(e.getKey()).append('"');
        sb.append(", (select count(*) from ").append(k.linkTable()).append(" l where l.").append(k.linkItem()).append(" = t.id) as \"usage\"");
        return sb.append(" from ").append(k.table()).append(" t").toString();
    }

    private static void validate(String type, Map<String, Object> values) {
        Object cat = values.get("category");
        if (type.equals("techniques") && cat != null && !TECHNIQUE_CATEGORIES.contains(cat))
            throw ApiException.badRequest("Catégorie de technique inconnue : " + cat + " (attendu : " + String.join(", ", TECHNIQUE_CATEGORIES) + ")");
        Object nature = values.get("nature");
        if (type.equals("powers") && nature != null && !List.of("PASSIF", "ACTIF").contains(nature))
            throw ApiException.badRequest("La nature d'un pouvoir est PASSIF ou ACTIF");
        Object danger = values.get("dangerLevel");
        if (danger != null && ((Integer) danger < 0 || (Integer) danger > 5)) throw ApiException.badRequest("La dangerosité va de 0 à 5");
    }

    @GetMapping("/{type}")
    public List<Map<String, Object>> list(@PathVariable String type, @org.springframework.web.bind.annotation.RequestParam(required = false) UUID universeId) {
        UUID w = WorkspaceContext.require().workspaceId();
        var rows = jdbc.sql(select(kind(type)) + " where t.workspace_id = :w order by t.name").param("w", w).query().listOfRows();
        if (universeId == null) return rows;
        var in = universes.inUniverse(w, ENTITY.get(type), universeId);
        return rows.stream().filter(r -> in.contains(r.get("id"))).toList();
    }

    private Map<String, Object> row(Kind k, UUID w, UUID id) {
        var rows = jdbc.sql(select(k) + " where t.id = :i and t.workspace_id = :w").param("i", id).param("w", w).query().listOfRows();
        if (rows.isEmpty()) throw ApiException.notFound("Élément du registre");
        return new LinkedHashMap<>(rows.get(0));
    }

    @GetMapping("/{type}/{id}")
    public Map<String, Object> get(@PathVariable String type, @PathVariable UUID id) {
        UUID w = WorkspaceContext.require().workspaceId();
        Kind k = kind(type);
        Map<String, Object> out = row(k, w, id);
        // Personnages concernés
        out.put("holders", jdbc.sql("select l.id as \"linkId\", c.id as \"characterId\", c.display_name as \"characterName\" from " + k.linkTable()
                + " l join characters c on c.id = l.character_id and c.deleted_at is null where l." + k.linkItem()
                + " = :i and c.workspace_id = :w order by c.display_name").param("i", id).param("w", w).query().listOfRows());
        if (type.equals("techniques")) {
            out.put("requiredWeapons", jdbc.sql("select x.id, x.name from technique_weapons tw join weapons x on x.id = tw.weapon_id where tw.technique_id = :i order by x.name")
                    .param("i", id).query().listOfRows());
            out.put("requiredPowers", jdbc.sql("select x.id, x.name from technique_powers tp join powers x on x.id = tp.power_id where tp.technique_id = :i order by x.name")
                    .param("i", id).query().listOfRows());
        }
        return out;
    }

    @PostMapping("/{type}")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String, Object> create(@PathVariable String type, @RequestBody Map<String, Object> body) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        Kind k = kind(type);
        var values = Patches.parse(body, k.cols());
        if (values.get("name") == null) throw ApiException.badRequest("Le nom est obligatoire");
        validate(type, values);
        UUID id = insert(w, k, type, values);
        return get(type, id);
    }

    /** Insère un élément ; utilisé aussi par HoldingsController pour créer un élément au vol à partir de son nom. */
    UUID insert(UUID w, Kind k, String type, Map<String, Object> values) {
        UUID id = UUID.randomUUID();
        List<String> columns = new ArrayList<>(List.of("id", "workspace_id", "normalized_name"));
        List<Object> params = new ArrayList<>(List.of(id, w, Text.normalize((String) values.get("name"))));
        for (var e : values.entrySet()) { columns.add(k.cols().get(e.getKey()).column()); params.add(e.getValue()); }
        StringBuilder holders = new StringBuilder();
        for (int i = 0; i < columns.size(); i++) holders.append(i == 0 ? "" : ",").append(":p").append(i);
        try {
            var spec = jdbc.sql("insert into " + k.table() + "(" + String.join(",", columns) + ") values (" + holders + ")");
            for (int i = 0; i < params.size(); i++) spec.param("p" + i, params.get(i));
            spec.update();
        } catch (DuplicateKeyException e) {
            throw new ApiException(HttpStatus.CONFLICT, "« " + values.get("name") + " » existe déjà dans ce registre");
        }
        return id;
    }

    /** Identifiant de l'élément portant ce nom (sans tenir compte de la casse ni des accents), créé s'il n'existe pas. */
    UUID findOrCreate(UUID w, String type, String name, Map<String, Object> extra) {
        Kind k = kind(type);
        if (name == null || name.isBlank()) throw ApiException.badRequest("Un nom ou un identifiant d'élément est requis");
        return jdbc.sql("select id from " + k.table() + " where workspace_id = :w and normalized_name = :n").param("w", w).param("n", Text.normalize(name))
                .query(UUID.class).optional().orElseGet(() -> {
                    Map<String, Object> fields = new LinkedHashMap<>();
                    if (extra != null) for (var e : extra.entrySet()) if (k.cols().containsKey(e.getKey()) && e.getValue() != null) fields.put(e.getKey(), e.getValue());
                    fields.put("name", name.strip());
                    var values = Patches.parse(fields, k.cols());
                    validate(type, values);
                    return insert(w, k, type, values);
                });
    }

    @PatchMapping("/{type}/{id}")
    @Transactional
    public Map<String, Object> patch(@PathVariable String type, @PathVariable UUID id, @RequestBody Map<String, Object> body) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        Kind k = kind(type);
        row(k, w, id);
        var values = Patches.parse(body, k.cols());
        validate(type, values);
        Map<String, Object> extra = new LinkedHashMap<>();
        if (values.containsKey("name")) extra.put("normalized_name", Text.normalize((String) values.get("name")));
        try {
            Patches.applyPlain(jdbc, k.table(), id, w, values, k.cols(), extra);
        } catch (DuplicateKeyException e) {
            throw new ApiException(HttpStatus.CONFLICT, "Un élément porte déjà ce nom dans ce registre");
        }
        return get(type, id);
    }

    @DeleteMapping("/{type}/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void delete(@PathVariable String type, @PathVariable UUID id) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        Kind k = kind(type);
        // Les liens de personnages supprimés sont invisibles : ils ne doivent pas bloquer la suppression
        jdbc.sql("delete from " + k.linkTable() + " where " + k.linkItem() + " = :i and character_id in (select id from characters where deleted_at is not null)").param("i", id).update();
        Map<String, Object> r = row(k, w, id);
        long used = ((Number) r.get("usage")).longValue();
        if (type.equals("weapons")) used += jdbc.sql("select count(*) from technique_weapons where weapon_id = :i").param("i", id).query(Long.class).single();
        if (type.equals("powers")) used += jdbc.sql("select count(*) from technique_powers where power_id = :i").param("i", id).query(Long.class).single();
        if (used > 0) throw new ApiException(HttpStatus.CONFLICT, "« " + r.get("name") + " » est utilisé (" + used + " rattachement(s)) : retirez-le d'abord.");
        jdbc.sql("delete from " + k.table() + " where id = :i and workspace_id = :w").param("i", id).param("w", w).update();
    }

    /** Remplace les armes et pouvoirs exigés par une technique. Les listes absentes ne sont pas modifiées. */
    @PutMapping("/techniques/{id}/requirements")
    @Transactional
    public Map<String, Object> requirements(@PathVariable UUID id, @RequestBody Map<String, Object> body) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        row(kind("techniques"), w, id);
        for (String key : body.keySet()) if (!List.of("weaponIds", "powerIds").contains(key)) throw ApiException.badRequest("Champ inconnu : " + key);
        replace(w, id, body.get("weaponIds"), "weapons", "technique_weapons", "weapon_id");
        replace(w, id, body.get("powerIds"), "powers", "technique_powers", "power_id");
        return get("techniques", id);
    }

    private void replace(UUID w, UUID technique, Object raw, String table, String link, String col) {
        if (raw == null) return;
        if (!(raw instanceof List<?> list)) throw ApiException.badRequest("Une liste d'identifiants est attendue");
        List<UUID> ids = new ArrayList<>();
        for (Object o : list) {
            UUID x;
            try { x = UUID.fromString(String.valueOf(o)); } catch (IllegalArgumentException e) { throw ApiException.badRequest("Identifiant invalide : " + o); }
            if (jdbc.sql("select count(*) from " + table + " where id = :i and workspace_id = :w").param("i", x).param("w", w).query(Long.class).single() == 0)
                throw ApiException.notFound("Élément du registre");
            if (!ids.contains(x)) ids.add(x);
        }
        jdbc.sql("delete from " + link + " where technique_id = :t").param("t", technique).update();
        for (UUID x : ids) jdbc.sql("insert into " + link + "(technique_id, " + col + ") values (:t,:x)").param("t", technique).param("x", x).update();
    }
}
