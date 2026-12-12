package lum.characters;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Organisations : bungalows, factions, armées, équipes, alliances, familles, institutions, unités, divinités. */
@RestController
@RequestMapping("/api/characters/organizations")
public class OrganizationController {

    static final List<String> ORG_TYPES = List.of("BUNGALOW", "FACTION", "ARMEE", "EQUIPE", "ALLIANCE", "FAMILLE", "INSTITUTION", "UNITE_MILITAIRE", "DIVINITE",
            "GUILDE", "ORDRE", "CLAN", "TRIBU", "ROYAUME", "GOUVERNEMENT", "ECOLE", "ENTREPRISE", "CULTE", "GROUPE", "CONSEIL");
    private static final Map<String, Col> COLS = Map.of(
            "name", Col.requiredText("name"), "description", Col.text("description"), "symbol", Col.text("symbol"), "orgType", Col.requiredText("org_type"));

    private static final String SELECT = """
            select o.id, o.name, o.org_type, o.description, o.symbol, o.parent_org_id, p.name as parent_name,
                   f.year as f_year, f.label as f_label, f.sort_key as f_sort_key, f.book_id as f_book_id,
                   x.year as x_year, x.label as x_label, x.sort_key as x_sort_key, x.book_id as x_book_id,
                   (select count(*) from organization_memberships m join characters c on c.id = m.character_id and c.deleted_at is null
                      where m.organization_id = o.id and m.relation_kind = 'AFFILIATION') as member_count
            from organizations o left join organizations p on p.id = o.parent_org_id
            left join narrative_dates f on f.id = o.founded_date_id left join narrative_dates x on x.id = o.dissolved_date_id
            """;

    private final JdbcClient jdbc;
    private final Dates dates;

    private final ScopeService scopes;
    private final UniverseService universes;

    public OrganizationController(JdbcClient jdbc, Dates dates, ScopeService scopes, UniverseService universes) {
        this.scopes = scopes;
        this.universes = universes;
        this.jdbc = jdbc;
        this.dates = dates;
    }

    private static Map<String, Object> view(Map<String, Object> r) {
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("id", r.get("id"));
        v.put("name", r.get("name"));
        v.put("orgType", r.get("org_type"));
        v.put("description", r.get("description"));
        v.put("symbol", r.get("symbol"));
        v.put("parentId", r.get("parent_org_id"));
        v.put("parentName", r.get("parent_name"));
        v.put("founded", DateJson.of(r, "f_"));
        v.put("dissolved", DateJson.of(r, "x_"));
        v.put("memberCount", r.get("member_count"));
        return v;
    }

    @GetMapping("/types")
    public List<String> types() {
        UUID w = WorkspaceContext.require().workspaceId();
        // Types proposés d'office, puis ceux que l'utilisateur a ajoutés
        List<String> all = new java.util.ArrayList<>(ORG_TYPES);
        for (String t : jdbc.sql("select distinct org_type from organizations where workspace_id = :w order by org_type").param("w", w).query(String.class).list())
            if (!all.contains(t)) all.add(t);
        return all;
    }

    @GetMapping
    public List<Map<String, Object>> list(@RequestParam(required = false) UUID seriesId, @RequestParam(required = false) UUID bookId,
                                          @RequestParam(required = false) List<UUID> chapterIds, @RequestParam(required = false) UUID universeId) {
        UUID w = WorkspaceContext.require().workspaceId();
        var in = scopes.characterIds(w, new ScopeService.Scope(seriesId, bookId, chapterIds, null, null));
        var rows = jdbc.sql(SELECT + " where o.workspace_id = :w order by o.name").param("w", w).query().listOfRows();
        if (in != null) {
            // Organisations ayant au moins un membre dans le périmètre
            Set<Object> orgs = new java.util.HashSet<>(in.isEmpty() ? List.of() : jdbc.sql("select distinct organization_id from organization_memberships where workspace_id = :w and character_id in (:ids)")
                    .param("w", w).param("ids", in).query(UUID.class).list());
            rows = rows.stream().filter(r -> orgs.contains(r.get("id"))).toList();
        }
        if (universeId != null) {
            Set<UUID> inUniverse = universes.inUniverse(w, "ORGANIZATION", universeId);
            rows = rows.stream().filter(r -> inUniverse.contains(r.get("id"))).toList();
        }
        return rows.stream().map(OrganizationController::view).toList();
    }

    private Map<String, Object> row(UUID w, UUID id) {
        var rows = jdbc.sql(SELECT + " where o.id = :i and o.workspace_id = :w").param("i", id).param("w", w).query().listOfRows();
        if (rows.isEmpty()) throw ApiException.notFound("Organisation");
        return rows.get(0);
    }

    @GetMapping("/{id}")
    public Map<String, Object> get(@PathVariable UUID id) {
        UUID w = WorkspaceContext.require().workspaceId();
        Map<String, Object> out = view(row(w, id));
        List<Map<String, Object>> members = new ArrayList<>();
        for (var r : jdbc.sql("""
                select m.id, m.relation_kind, m.role, m.validation_status, c.id as character_id, c.display_name,
                       f.year as f_year, f.label as f_label, f.sort_key as f_sort_key, f.book_id as f_book_id, t.year as t_year, t.label as t_label, t.sort_key as t_sort_key, t.book_id as t_book_id
                from organization_memberships m join characters c on c.id = m.character_id and c.deleted_at is null
                left join narrative_dates f on f.id = m.from_date_id left join narrative_dates t on t.id = m.to_date_id
                where m.organization_id = :o and m.workspace_id = :w order by f.sort_key nulls first, c.display_name
                """).param("o", id).param("w", w).query().listOfRows()) {
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("id", r.get("id"));
            v.put("characterId", r.get("character_id"));
            v.put("characterName", r.get("display_name"));
            v.put("relationKind", r.get("relation_kind"));
            v.put("role", r.get("role"));
            v.put("from", DateJson.of(r, "f_"));
            v.put("to", DateJson.of(r, "t_"));
            v.put("validationStatus", r.get("validation_status"));
            members.add(v);
        }
        List<Map<String, Object>> commands = new ArrayList<>();
        for (var r : jdbc.sql("""
                select p.id, p.function, p.validation_status, c.id as character_id, c.display_name,
                       f.year as f_year, f.label as f_label, f.sort_key as f_sort_key, f.book_id as f_book_id, t.year as t_year, t.label as t_label, t.sort_key as t_sort_key, t.book_id as t_book_id
                from command_positions p join characters c on c.id = p.character_id and c.deleted_at is null
                left join narrative_dates f on f.id = p.from_date_id left join narrative_dates t on t.id = p.to_date_id
                where p.organization_id = :o and p.workspace_id = :w order by f.sort_key nulls first, c.display_name
                """).param("o", id).param("w", w).query().listOfRows()) {
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("id", r.get("id"));
            v.put("characterId", r.get("character_id"));
            v.put("characterName", r.get("display_name"));
            v.put("function", r.get("function"));
            v.put("from", DateJson.of(r, "f_"));
            v.put("to", DateJson.of(r, "t_"));
            v.put("validationStatus", r.get("validation_status"));
            commands.add(v);
        }
        out.put("members", members);
        out.put("commands", commands);
        out.put("children", jdbc.sql("select id, name from organizations where parent_org_id = :o and workspace_id = :w order by name")
                .param("o", id).param("w", w).query().listOfRows());
        return out;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String, Object> create(@RequestBody Map<String, Object> body) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        Map<String, Object> fields = new LinkedHashMap<>(body);
        Object parent = fields.remove("parentOrgId");
        Object founded = fields.remove("founded");
        Object dissolved = fields.remove("dissolved");
        if (!fields.containsKey("orgType")) fields.put("orgType", "BUNGALOW");
        var values = Patches.parse(fields, COLS);
        if (values.get("name") == null) throw ApiException.badRequest("Le nom est obligatoire");
        String type = checkType((String) values.get("orgType"));
        UUID id = UUID.randomUUID();
        try {
            jdbc.sql("insert into organizations(id, workspace_id, name, normalized_name, org_type, description, symbol) values (:i,:w,:n,:nn,:t,:d,:s)")
                    .param("i", id).param("w", w).param("n", values.get("name")).param("nn", Text.normalize((String) values.get("name")))
                    .param("t", type).param("d", values.get("description")).param("s", values.get("symbol")).update();
        } catch (DuplicateKeyException e) {
            throw new ApiException(HttpStatus.CONFLICT, "Une organisation de ce type porte déjà ce nom");
        }
        applyRelations(w, id, parent, founded, dissolved, parent != null, founded != null, dissolved != null);
        return view(row(w, id));
    }

    @PatchMapping("/{id}")
    @Transactional
    public Map<String, Object> patch(@PathVariable UUID id, @RequestBody Map<String, Object> body) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        row(w, id);
        Map<String, Object> fields = new LinkedHashMap<>(body);
        boolean hasParent = fields.containsKey("parentOrgId"), hasFounded = fields.containsKey("founded"), hasDissolved = fields.containsKey("dissolved");
        Object parent = fields.remove("parentOrgId"), founded = fields.remove("founded"), dissolved = fields.remove("dissolved");
        var values = Patches.parse(fields, COLS);
        if (values.containsKey("orgType")) checkType((String) values.get("orgType"));
        updateColumns(w, id, values);
        applyRelations(w, id, parent, founded, dissolved, hasParent, hasFounded, hasDissolved);
        return view(row(w, id));
    }

    private void updateColumns(UUID w, UUID id, Map<String, Object> values) {
        if (values.isEmpty()) return;
        try {
            // Les organisations n'ont pas de colonne deleted_at (Patches.apply ne s'applique pas) : mise à jour explicite, colonnes de COLS uniquement
            List<String> sets = new ArrayList<>();
            Map<String, Object> params = new LinkedHashMap<>();
            int i = 0;
            for (var e : values.entrySet()) {
                String p = "p" + i++;
                sets.add(COLS.get(e.getKey()).column() + " = :" + p);
                params.put(p, e.getValue());
                if (e.getKey().equals("name")) {
                    String pn = "p" + i++;
                    sets.add("normalized_name = :" + pn);
                    params.put(pn, Text.normalize((String) e.getValue()));
                }
            }
            var spec = jdbc.sql("update organizations set " + String.join(", ", sets) + " where id = :id and workspace_id = :w");
            params.forEach(spec::param);
            spec.param("id", id).param("w", w).update();
        } catch (DuplicateKeyException e) {
            throw new ApiException(HttpStatus.CONFLICT, "Une organisation de ce type porte déjà ce nom");
        }
    }

    private void applyRelations(UUID w, UUID id, Object parent, Object founded, Object dissolved, boolean hasParent, boolean hasFounded, boolean hasDissolved) {
        if (hasParent) {
            UUID p = null;
            if (parent != null && !parent.toString().isBlank()) {
                try { p = UUID.fromString(parent.toString()); } catch (IllegalArgumentException e) { throw ApiException.badRequest("« parentOrgId » invalide"); }
                row(w, p); // doit exister dans l'espace
                for (UUID cur = p; cur != null; ) { // pas de cycle : une organisation ne peut pas devenir son propre ancêtre
                    if (cur.equals(id)) throw ApiException.badRequest("Une organisation ne peut pas dépendre d'une de ses sous-organisations");
                    cur = jdbc.sql("select parent_org_id from organizations where id = :i").param("i", cur).query(UUID.class).optional().orElse(null);
                }
            }
            jdbc.sql("update organizations set parent_org_id = :p where id = :i").param("p", p).param("i", id).update();
        }
        if (hasFounded) jdbc.sql("update organizations set founded_date_id = :d where id = :i").param("d", dateId(w, founded)).param("i", id).update();
        if (hasDissolved) jdbc.sql("update organizations set dissolved_date_id = :d where id = :i").param("d", dateId(w, dissolved)).param("i", id).update();
    }

    private UUID dateId(UUID w, Object raw) {
        var d = DateJson.parse(raw);
        return d == null ? null : dates.findOrCreate(w, d);
    }

    /** Les types proposés d'office ne sont qu'une base : tout autre type (« Guilde », « Secte »…) est accepté. */
    private static String checkType(String t) {
        if (t == null || t.isBlank()) throw ApiException.badRequest("Le type d'organisation est obligatoire");
        String v = t.strip();
        if (v.length() > 60) throw ApiException.badRequest("Type d'organisation trop long (60 caractères maximum)");
        return v;
    }

    /** Une organisation utilisée (membres, commandements, sous-organisations) ne peut pas être supprimée. */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void delete(@PathVariable UUID id) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        row(w, id);
        // Les personnages supprimés laissent des liens invisibles dans l'interface : ils ne doivent pas bloquer la suppression.
        jdbc.sql("delete from organization_memberships where organization_id = :o and character_id in (select id from characters where deleted_at is not null)").param("o", id).update();
        jdbc.sql("delete from command_positions where organization_id = :o and character_id in (select id from characters where deleted_at is not null)").param("o", id).update();
        long members = jdbc.sql("select count(*) from organization_memberships where organization_id = :o").param("o", id).query(Long.class).single();
        long commands = jdbc.sql("select count(*) from command_positions where organization_id = :o").param("o", id).query(Long.class).single();
        long children = jdbc.sql("select count(*) from organizations where parent_org_id = :o").param("o", id).query(Long.class).single();
        if (members + commands + children > 0)
            throw new ApiException(HttpStatus.CONFLICT, "Cette organisation est utilisée (" + members + " appartenance(s), " + commands + " commandement(s), "
                    + children + " sous-organisation(s)) : retirez-les d'abord.");
        jdbc.sql("delete from organizations where id = :i and workspace_id = :w").param("i", id).param("w", w).update();
    }
}
