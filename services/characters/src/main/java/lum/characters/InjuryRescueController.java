package lum.characters;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lum.characters.Facts.D;
import lum.common.ApiException;
import lum.common.Patches;
import lum.common.Patches.Col;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Blessures (registre propre) et sauvetages (visibles dans la fiche des deux personnages concernés). */
@RestController
@RequestMapping("/api/characters/{id}")
public class InjuryRescueController {

    static final List<String> SEVERITIES = List.of("LEGERE", "MODEREE", "GRAVE", "CRITIQUE");
    private static final Map<String, Col> INJURY_COLS = Map.of(
            "injuryType", Col.requiredText("injury_type"), "location", Col.text("location"), "severity", Col.text("severity"),
            "consequences", Col.text("consequences"), "treatment", Col.text("treatment"), "permanentEffects", Col.text("permanent_effects"),
            "comment", Col.text("comment"));
    private static final List<String> INJURY_OTHER = List.of("date", "healedDate", "healerId", "status");
    private static final List<String> RESCUE_KEYS = List.of("rescuerId", "rescuedId", "date", "danger", "consequences", "status", "participantIds");

    private final JdbcClient jdbc;
    private final CharacterService characters;
    private final FactsService facts;
    private final Dates dates;

    public InjuryRescueController(JdbcClient jdbc, CharacterService characters, FactsService facts, Dates dates) {
        this.jdbc = jdbc;
        this.characters = characters;
        this.facts = facts;
        this.dates = dates;
    }

    private UUID dateId(UUID w, Object raw) {
        D d = DateJson.parse(raw);
        return d == null ? null : dates.findOrCreate(w, d);
    }

    private static String text(Object o) { return o == null || o.toString().isBlank() ? null : o.toString().strip(); }

    private UUID characterId(UUID w, Object raw, String field) {
        if (raw == null || raw.toString().isBlank()) return null;
        UUID c;
        try { c = UUID.fromString(raw.toString()); } catch (IllegalArgumentException e) { throw ApiException.badRequest("« " + field + " » invalide"); }
        characters.requireExists(w, c);
        return c;
    }

    // ---- Blessures

    private List<Map<String, Object>> injuries(UUID w, UUID id) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (var r : jdbc.sql("""
                select i.id, i.injury_type, i.location, i.severity, i.consequences, i.treatment, i.permanent_effects, i.validation_status, i.comment,
                       h.id as healer_id, h.display_name as healer,
                       d.year as d_year, d.label as d_label, d.sort_key as d_sort_key, d.book_id as d_book_id, x.year as x_year, x.label as x_label, x.sort_key as x_sort_key, x.book_id as x_book_id
                from injuries i left join narrative_dates d on d.id = i.date_id left join narrative_dates x on x.id = i.healed_date_id
                left join characters h on h.id = i.healer_id
                where i.character_id = :c and i.workspace_id = :w order by d.sort_key nulls first, i.created_at
                """).param("c", id).param("w", w).query().listOfRows()) {
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("id", r.get("id"));
            v.put("injuryType", r.get("injury_type"));
            v.put("location", r.get("location"));
            v.put("severity", r.get("severity"));
            v.put("date", DateJson.of(r, "d_"));
            v.put("healedDate", DateJson.of(r, "x_"));
            v.put("healerId", r.get("healer_id"));
            v.put("healer", r.get("healer"));
            v.put("consequences", r.get("consequences"));
            v.put("treatment", r.get("treatment"));
            v.put("permanentEffects", r.get("permanent_effects"));
            v.put("validationStatus", r.get("validation_status"));
            v.put("comment", r.get("comment"));
            out.add(v);
        }
        return out;
    }

    @GetMapping("/injuries")
    public List<Map<String, Object>> listInjuries(@PathVariable UUID id) {
        UUID w = WorkspaceContext.require().workspaceId();
        characters.requireExists(w, id);
        return injuries(w, id);
    }

    /** Valide et sépare les champs texte (Patches) des champs particuliers (dates, soigneur, statut). */
    private Map<String, Object> injuryExtras(UUID w, Map<String, Object> body, Map<String, Object> textValues) {
        Map<String, Object> text = new LinkedHashMap<>();
        for (var e : body.entrySet()) {
            if (INJURY_COLS.containsKey(e.getKey())) text.put(e.getKey(), e.getValue());
            else if (!INJURY_OTHER.contains(e.getKey())) throw ApiException.badRequest("Champ inconnu : " + e.getKey());
        }
        textValues.putAll(Patches.parse(text, INJURY_COLS));
        Object sev = textValues.get("severity");
        if (sev != null && !SEVERITIES.contains(sev)) throw ApiException.badRequest("Gravité inconnue : " + sev + " (attendu : " + String.join(", ", SEVERITIES) + ")");
        Map<String, Object> extra = new LinkedHashMap<>();
        if (body.containsKey("date")) extra.put("date_id", dateId(w, body.get("date")));
        if (body.containsKey("healedDate")) extra.put("healed_date_id", dateId(w, body.get("healedDate")));
        if (body.containsKey("healerId")) extra.put("healer_id", characterId(w, body.get("healerId"), "healerId"));
        if (body.containsKey("status")) extra.put("validation_status", FactsService.status(text(body.get("status"))));
        return extra;
    }

    @PostMapping("/injuries")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String, Object> addInjury(@PathVariable UUID id, @RequestBody Map<String, Object> body) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        characters.requireExists(w, id);
        Map<String, Object> values = new LinkedHashMap<>();
        Map<String, Object> extra = injuryExtras(w, body, values);
        if (values.get("injuryType") == null) throw ApiException.badRequest("Le type de blessure est obligatoire");
        UUID injury = UUID.randomUUID();
        jdbc.sql("insert into injuries(id, workspace_id, character_id, injury_type) values (:i,:w,:c,:t)")
                .param("i", injury).param("w", w).param("c", id).param("t", values.get("injuryType")).update();
        Patches.applyPlain(jdbc, "injuries", injury, w, values, INJURY_COLS, extra);
        return Map.of("id", injury);
    }

    @PatchMapping("/injuries/{injuryId}")
    @Transactional
    public List<Map<String, Object>> patchInjury(@PathVariable UUID id, @PathVariable UUID injuryId, @RequestBody Map<String, Object> body) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        characters.requireExists(w, id);
        if (jdbc.sql("select count(*) from injuries where id = :i and character_id = :c and workspace_id = :w").param("i", injuryId).param("c", id).param("w", w).query(Long.class).single() == 0)
            throw ApiException.notFound("Blessure");
        Map<String, Object> values = new LinkedHashMap<>();
        Map<String, Object> extra = injuryExtras(w, body, values);
        Patches.applyPlain(jdbc, "injuries", injuryId, w, values, INJURY_COLS, extra);
        return injuries(w, id);
    }

    @DeleteMapping("/injuries/{injuryId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void deleteInjury(@PathVariable UUID id, @PathVariable UUID injuryId) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        characters.requireExists(w, id);
        if (jdbc.sql("delete from injuries where id = :i and character_id = :c and workspace_id = :w").param("i", injuryId).param("c", id).param("w", w).update() == 0)
            throw ApiException.notFound("Blessure");
    }

    // ---- Sauvetages (dans les deux sens)

    private List<Map<String, Object>> rescues(UUID w, UUID id) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (var r : jdbc.sql("""
                select r.id, r.rescued_id, r.rescuer_id, r.danger, r.consequences, r.validation_status,
                       a.display_name as rescued_name, b.display_name as rescuer_name,
                       d.year as d_year, d.label as d_label, d.sort_key as d_sort_key, d.book_id as d_book_id
                from rescues r join characters a on a.id = r.rescued_id join characters b on b.id = r.rescuer_id
                left join narrative_dates d on d.id = r.date_id
                where (r.rescued_id = :c or r.rescuer_id = :c) and r.workspace_id = :w order by d.sort_key nulls first, r.id
                """).param("c", id).param("w", w).query().listOfRows()) {
            boolean rescuedIsMe = id.equals(r.get("rescued_id"));
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("id", r.get("id"));
            v.put("direction", rescuedIsMe ? "SAUVE_PAR" : "A_SAUVE");
            v.put("rescuedId", r.get("rescued_id"));
            v.put("rescuedName", r.get("rescued_name"));
            v.put("rescuerId", r.get("rescuer_id"));
            v.put("rescuerName", r.get("rescuer_name"));
            v.put("otherId", rescuedIsMe ? r.get("rescuer_id") : r.get("rescued_id"));
            v.put("otherName", rescuedIsMe ? r.get("rescuer_name") : r.get("rescued_name"));
            v.put("date", DateJson.of(r, "d_"));
            v.put("danger", r.get("danger"));
            v.put("consequences", r.get("consequences"));
            v.put("validationStatus", r.get("validation_status"));
            v.put("participants", jdbc.sql("select c.id, c.display_name as name from rescue_participants p join characters c on c.id = p.character_id where p.rescue_id = :r order by c.display_name")
                    .param("r", r.get("id")).query().listOfRows());
            out.add(v);
        }
        return out;
    }

    @GetMapping("/rescues")
    public List<Map<String, Object>> listRescues(@PathVariable UUID id) {
        UUID w = WorkspaceContext.require().workspaceId();
        characters.requireExists(w, id);
        return rescues(w, id);
    }

    @PatchMapping("/rescues/{rescueId}")
    @Transactional
    public List<Map<String, Object>> patchRescue(@PathVariable UUID id, @PathVariable UUID rescueId, @RequestBody Map<String, Object> body) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        characters.requireExists(w, id);
        var row = jdbc.sql("select rescued_id, rescuer_id from rescues where id = :r and workspace_id = :w and (rescued_id = :c or rescuer_id = :c)")
                .param("r", rescueId).param("w", w).param("c", id).query().listOfRows();
        if (row.isEmpty()) throw ApiException.notFound("Sauvetage");
        for (String k : body.keySet()) if (!RESCUE_KEYS.contains(k)) throw ApiException.badRequest("Champ non modifiable : " + k);
        UUID rescued = (UUID) row.get(0).get("rescued_id");
        UUID rescuer = (UUID) row.get(0).get("rescuer_id");
        if (body.containsKey("rescuedId")) rescued = required(characterId(w, body.get("rescuedId"), "rescuedId"), "Le personnage sauvé est obligatoire");
        if (body.containsKey("rescuerId")) rescuer = required(characterId(w, body.get("rescuerId"), "rescuerId"), "Le sauveteur est obligatoire");
        if (rescued.equals(rescuer)) throw ApiException.badRequest("Un personnage ne peut pas se sauver lui-même");
        jdbc.sql("update rescues set rescued_id = :a, rescuer_id = :b where id = :r").param("a", rescued).param("b", rescuer).param("r", rescueId).update();
        if (body.containsKey("date")) jdbc.sql("update rescues set date_id = :d where id = :r").param("d", dateId(w, body.get("date"))).param("r", rescueId).update();
        if (body.containsKey("danger")) jdbc.sql("update rescues set danger = :v where id = :r").param("v", text(body.get("danger"))).param("r", rescueId).update();
        if (body.containsKey("consequences")) jdbc.sql("update rescues set consequences = :v where id = :r").param("v", text(body.get("consequences"))).param("r", rescueId).update();
        if (body.containsKey("status")) jdbc.sql("update rescues set validation_status = :v where id = :r").param("v", FactsService.status(text(body.get("status")))).param("r", rescueId).update();
        if (body.containsKey("participantIds")) {
            if (!(body.get("participantIds") instanceof List<?> raw)) throw ApiException.badRequest("« participantIds » doit être une liste");
            List<UUID> ids = new ArrayList<>();
            for (Object o : raw) {
                try { ids.add(UUID.fromString(String.valueOf(o))); } catch (IllegalArgumentException e) { throw ApiException.badRequest("Identifiant de participant invalide : " + o); }
            }
            facts.setRescueParticipants(w, rescueId, rescued, rescuer, ids);
        }
        return rescues(w, id);
    }

    private static UUID required(UUID v, String message) {
        if (v == null) throw ApiException.badRequest(message);
        return v;
    }

    @DeleteMapping("/rescues/{rescueId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void deleteRescue(@PathVariable UUID id, @PathVariable UUID rescueId) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        characters.requireExists(w, id);
        if (jdbc.sql("delete from rescues where id = :r and workspace_id = :w and (rescued_id = :c or rescuer_id = :c)")
                .param("r", rescueId).param("w", w).param("c", id).update() == 0) throw ApiException.notFound("Sauvetage");
    }
}
