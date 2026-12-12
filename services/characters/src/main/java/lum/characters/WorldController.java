package lum.characters;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lum.characters.Facts.D;
import lum.common.ApiException;
import lum.common.Text;
import lum.common.WorkspaceContext;
import org.springframework.dao.DataIntegrityViolationException;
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

/** Lieux (registre hiérarchique) et intrigues (principales, secondaires, personnelles). */
@RestController
@RequestMapping("/api/characters")
public class WorldController {

    static final Set<String> PLOT_TYPES = Set.of("PRINCIPALE", "SECONDAIRE", "PERSONNELLE");
    static final Set<String> PLOT_STATUS = Set.of("EN_COURS", "RESOLUE", "ABANDONNEE", "SUSPENDUE");

    record PlaceIn(String name, String type, String description, UUID parentId, String status) {}
    record PlotIn(String title, String type, String status, String description, Object start, Object end, List<PlotMember> members, String validation) {}
    record PlotMember(UUID characterId, String role) {}

    private final JdbcClient jdbc;
    private final Dates dates;
    private final CharacterService characters;
    private final UniverseService universes;

    public WorldController(JdbcClient jdbc, Dates dates, CharacterService characters, UniverseService universes) {
        this.universes = universes;
        this.jdbc = jdbc;
        this.dates = dates;
        this.characters = characters;
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.strip(); }

    private UUID date(UUID w, Object raw) {
        D d = DateJson.parse(raw);
        return d == null ? null : dates.findOrCreate(w, d);
    }

    // ---- Lieux

    @GetMapping("/places")
    public List<Map<String, Object>> places(@RequestParam(required = false) String q, @RequestParam(required = false) UUID universeId) {
        UUID w = WorkspaceContext.require().workspaceId();
        var rows = jdbc.sql("""
                select p.id, p.name, p.place_type as type, p.description, p.parent_id as "parentId", pp.name as "parentName", p.validation_status as "validationStatus",
                       (select count(*) from character_places c where c.place_id = p.id) as "characterCount"
                from places p left join places pp on pp.id = p.parent_id
                where p.workspace_id = :w and (cast(:q as text) is null or p.normalized_name like '%' || :q || '%')
                order by p.name
                """).param("w", w).param("q", q == null || q.isBlank() ? null : Text.normalize(q)).query().listOfRows();
        if (universeId == null) return rows;
        var in = universes.inUniverse(w, "PLACE", universeId);
        return rows.stream().filter(r -> in.contains(r.get("id"))).toList();
    }

    @PostMapping("/places")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String, Object> createPlace(@RequestBody PlaceIn b) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        if (b.name() == null || b.name().isBlank()) throw ApiException.badRequest("Le nom du lieu est obligatoire");
        requireParent(w, b.parentId(), null);
        UUID id = UUID.randomUUID();
        try {
            jdbc.sql("insert into places(id, workspace_id, name, normalized_name, place_type, description, parent_id, validation_status) values (:i,:w,:n,:nn,:t,:d,:p,:s)")
                    .param("i", id).param("w", w).param("n", b.name().strip()).param("nn", Text.normalize(b.name())).param("t", blank(b.type()))
                    .param("d", blank(b.description())).param("p", b.parentId()).param("s", FactsService.status(b.status())).update();
        } catch (DuplicateKeyException e) {
            throw new ApiException(HttpStatus.CONFLICT, "Un lieu porte déjà ce nom");
        }
        return Map.of("id", id);
    }

    /** Le lieu parent doit exister et ne pas former de boucle. */
    private void requireParent(UUID w, UUID parentId, UUID self) {
        if (parentId == null) return;
        if (jdbc.sql("select count(*) from places where id = :i and workspace_id = :w").param("i", parentId).param("w", w).query(Long.class).single() == 0)
            throw ApiException.badRequest("Lieu parent introuvable");
        UUID cur = parentId;
        for (int i = 0; i < 50 && cur != null; i++) {
            if (cur.equals(self)) throw ApiException.badRequest("Un lieu ne peut pas être son propre ancêtre");
            cur = jdbc.sql("select parent_id from places where id = :i").param("i", cur).query(UUID.class).optional().orElse(null);
        }
    }

    @PatchMapping("/places/{id}")
    @Transactional
    public void patchPlace(@PathVariable UUID id, @RequestBody Map<String, Object> body) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        if (jdbc.sql("select count(*) from places where id = :i and workspace_id = :w").param("i", id).param("w", w).query(Long.class).single() == 0) throw ApiException.notFound("Lieu");
        List<String> sets = new ArrayList<>();
        Map<String, Object> q = new LinkedHashMap<>();
        for (var e : body.entrySet()) {
            Object v = e.getValue();
            switch (e.getKey()) {
                case "name" -> {
                    if (v == null || v.toString().isBlank()) throw ApiException.badRequest("Le nom du lieu est obligatoire");
                    sets.add("name = :name, normalized_name = :nn");
                    q.put("name", v.toString().strip());
                    q.put("nn", Text.normalize(v.toString()));
                }
                case "type" -> { sets.add("place_type = :type"); q.put("type", v == null ? null : blank(v.toString())); }
                case "description" -> { sets.add("description = :description"); q.put("description", v == null ? null : blank(v.toString())); }
                case "status" -> { sets.add("validation_status = :status"); q.put("status", FactsService.status(v == null ? null : v.toString())); }
                case "parentId" -> {
                    UUID p = v == null || v.toString().isBlank() ? null : UUID.fromString(v.toString());
                    requireParent(w, p, id);
                    sets.add("parent_id = :parent");
                    q.put("parent", p);
                }
                default -> throw ApiException.badRequest("Champ inconnu : " + e.getKey());
            }
        }
        if (sets.isEmpty()) return;
        var s = jdbc.sql("update places set " + String.join(", ", sets) + " where id = :id and workspace_id = :w");
        for (var e : q.entrySet()) s.param(e.getKey(), e.getValue());
        try {
            s.param("id", id).param("w", w).update();
        } catch (DuplicateKeyException e) {
            throw new ApiException(HttpStatus.CONFLICT, "Un lieu porte déjà ce nom");
        }
    }

    @DeleteMapping("/places/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void deletePlace(@PathVariable UUID id) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        jdbc.sql("delete from character_places where place_id = :i and character_id in (select id from characters where deleted_at is not null)").param("i", id).update();
        try {
            if (jdbc.sql("delete from places where id = :i and workspace_id = :w").param("i", id).param("w", w).update() == 0) throw ApiException.notFound("Lieu");
        } catch (DataIntegrityViolationException e) {
            throw new ApiException(HttpStatus.CONFLICT, "Ce lieu est utilisé (sous-lieux ou personnages) : retirez d'abord ces liens");
        }
    }

    // ---- Intrigues

    @GetMapping("/plotlines")
    @Transactional(readOnly = true)
    public List<Map<String, Object>> plotlines(@RequestParam(required = false) UUID characterId, @RequestParam(required = false) UUID universeId) {
        UUID w = WorkspaceContext.require().workspaceId();
        var rows = jdbc.sql("""
                select p.id, p.title, p.plot_type, p.status, p.description, p.validation_status,
                       s.year as s_year, s.label as s_label, s.sort_key as s_sort_key, s.book_id as s_book_id, e.year as e_year, e.label as e_label, e.sort_key as e_sort_key, e.book_id as e_book_id
                from plotlines p left join narrative_dates s on s.id = p.start_date_id left join narrative_dates e on e.id = p.end_date_id
                where p.workspace_id = :w and p.deleted_at is null
                  and (cast(:c as uuid) is null or exists (select 1 from plotline_characters x where x.plotline_id = p.id and x.character_id = :c))
                order by case p.plot_type when 'PRINCIPALE' then 0 when 'SECONDAIRE' then 1 else 2 end, s.sort_key nulls last, p.title
                """).param("w", w).param("c", characterId).query().listOfRows();
        Set<UUID> inUniverse = universeId == null ? null : universes.inUniverse(w, "PLOTLINE", universeId);
        List<Map<String, Object>> out = new ArrayList<>();
        for (var r : rows) {
            if (inUniverse != null && !inUniverse.contains(r.get("id"))) continue;
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("id", r.get("id"));
            v.put("title", r.get("title"));
            v.put("type", r.get("plot_type"));
            v.put("status", r.get("status"));
            v.put("description", r.get("description"));
            v.put("validationStatus", r.get("validation_status"));
            v.put("start", DateJson.of(r, "s_"));
            v.put("end", DateJson.of(r, "e_"));
            v.put("members", jdbc.sql("select c.id as \"characterId\", c.display_name as name, x.role from plotline_characters x join characters c on c.id = x.character_id where x.plotline_id = :p order by c.display_name")
                    .param("p", r.get("id")).query().listOfRows());
            out.add(v);
        }
        return out;
    }

    private void setMembers(UUID w, UUID plot, List<PlotMember> members) {
        jdbc.sql("delete from plotline_characters where plotline_id = :p").param("p", plot).update();
        Set<UUID> seen = new java.util.HashSet<>();
        for (PlotMember m : members) {
            if (m.characterId() == null || !seen.add(m.characterId())) continue;
            characters.requireExists(w, m.characterId());
            jdbc.sql("insert into plotline_characters(plotline_id, character_id, role) values (:p,:c,:r)").param("p", plot).param("c", m.characterId()).param("r", blank(m.role())).update();
        }
    }

    @PostMapping("/plotlines")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String, Object> createPlot(@RequestBody PlotIn b) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        if (b.title() == null || b.title().isBlank()) throw ApiException.badRequest("Le titre de l'intrigue est obligatoire");
        String type = b.type() == null ? "SECONDAIRE" : b.type();
        String status = b.status() == null ? "EN_COURS" : b.status();
        if (!PLOT_TYPES.contains(type)) throw ApiException.badRequest("Type d'intrigue invalide : " + type);
        if (!PLOT_STATUS.contains(status)) throw ApiException.badRequest("Statut d'intrigue invalide : " + status);
        UUID id = UUID.randomUUID();
        jdbc.sql("insert into plotlines(id, workspace_id, title, plot_type, status, description, start_date_id, end_date_id, validation_status) values (:i,:w,:t,:ty,:s,:d,:sd,:ed,:v)")
                .param("i", id).param("w", w).param("t", b.title().strip()).param("ty", type).param("s", status).param("d", blank(b.description()))
                .param("sd", date(w, b.start())).param("ed", date(w, b.end())).param("v", FactsService.status(b.validation())).update();
        if (b.members() != null) setMembers(w, id, b.members());
        return Map.of("id", id);
    }

    @PatchMapping("/plotlines/{id}")
    @Transactional
    public void patchPlot(@PathVariable UUID id, @RequestBody Map<String, Object> body) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        if (jdbc.sql("select count(*) from plotlines where id = :i and workspace_id = :w and deleted_at is null").param("i", id).param("w", w).query(Long.class).single() == 0)
            throw ApiException.notFound("Intrigue");
        List<String> sets = new ArrayList<>();
        Map<String, Object> q = new LinkedHashMap<>();
        for (var e : body.entrySet()) {
            Object v = e.getValue();
            switch (e.getKey()) {
                case "title" -> {
                    if (v == null || v.toString().isBlank()) throw ApiException.badRequest("Le titre de l'intrigue est obligatoire");
                    sets.add("title = :title"); q.put("title", v.toString().strip());
                }
                case "type" -> {
                    if (v == null || !PLOT_TYPES.contains(v.toString())) throw ApiException.badRequest("Type d'intrigue invalide");
                    sets.add("plot_type = :type"); q.put("type", v.toString());
                }
                case "status" -> {
                    if (v == null || !PLOT_STATUS.contains(v.toString())) throw ApiException.badRequest("Statut d'intrigue invalide");
                    sets.add("status = :status"); q.put("status", v.toString());
                }
                case "description" -> { sets.add("description = :description"); q.put("description", v == null ? null : blank(v.toString())); }
                case "start" -> { sets.add("start_date_id = :start"); q.put("start", date(w, v)); }
                case "end" -> { sets.add("end_date_id = :end"); q.put("end", date(w, v)); }
                case "validation" -> { sets.add("validation_status = :validation"); q.put("validation", FactsService.status(v == null ? null : v.toString())); }
                case "members" -> { /* traité plus bas */ }
                default -> throw ApiException.badRequest("Champ inconnu : " + e.getKey());
            }
        }
        if (!sets.isEmpty()) {
            var s = jdbc.sql("update plotlines set " + String.join(", ", sets) + " where id = :id and workspace_id = :w");
            for (var e : q.entrySet()) s.param(e.getKey(), e.getValue());
            s.param("id", id).param("w", w).update();
        }
        if (body.containsKey("members")) {
            List<PlotMember> members = new ArrayList<>();
            if (body.get("members") instanceof List<?> l) for (Object o : l) {
                if (!(o instanceof Map<?, ?> m)) throw ApiException.badRequest("members : liste d'objets {characterId, role} attendue");
                try {
                    members.add(new PlotMember(m.get("characterId") == null ? null : UUID.fromString(m.get("characterId").toString()), m.get("role") == null ? null : m.get("role").toString()));
                } catch (IllegalArgumentException ex) { throw ApiException.badRequest("members : identifiant invalide"); }
            }
            setMembers(w, id, members);
        }
    }

    @DeleteMapping("/plotlines/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void deletePlot(@PathVariable UUID id) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        if (jdbc.sql("update plotlines set deleted_at = now() where id = :i and workspace_id = :w and deleted_at is null").param("i", id).param("w", w).update() == 0)
            throw ApiException.notFound("Intrigue");
    }
}
