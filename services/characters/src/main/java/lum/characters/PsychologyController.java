package lum.characters;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lum.characters.Facts.D;
import lum.common.ApiException;
import lum.common.WorkspaceContext;
import org.springframework.dao.DataIntegrityViolationException;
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
 * Indicateurs psychologiques narratifs (cahier des charges §8.4) : facultatifs, de 0 à 100, indépendants des statistiques
 * militaires. Ce sont des repères d'écriture, pas des évaluations médicales. Une valeur absente est « inconnue », jamais 0.
 */
@RestController
@RequestMapping("/api/characters")
public class PsychologyController {

    static final List<String[]> DEFAULTS = List.of(
            new String[]{"MAT", "Maturité"}, new String[]{"STA", "Stabilité émotionnelle"}, new String[]{"LEA", "Leadership"},
            new String[]{"INS", "Insouciance"}, new String[]{"CFS", "Confiance en soi"}, new String[]{"TRA", "Charge traumatique"});

    record SnapshotIn(Object date, String event, String comment, Map<String, Number> values, String status) {}

    private final JdbcClient jdbc;
    private final Dates dates;
    private final CharacterService characters;

    public PsychologyController(JdbcClient jdbc, Dates dates, CharacterService characters) {
        this.jdbc = jdbc;
        this.dates = dates;
        this.characters = characters;
    }

    /** Crée les six indicateurs initiaux la première fois (la table peut ensuite être personnalisée). */
    private void seed(UUID w) {
        if (jdbc.sql("select count(*) from psych_indicators where workspace_id = :w").param("w", w).query(Long.class).single() > 0) return;
        int pos = 1;
        for (String[] d : DEFAULTS) {
            jdbc.sql("insert into psych_indicators(id, workspace_id, code, label, position) values (:i,:w,:c,:l,:p) on conflict do nothing")
                    .param("i", UUID.randomUUID()).param("w", w).param("c", d[0]).param("l", d[1]).param("p", pos++).update();
        }
    }

    @GetMapping("/psych/indicators")
    @Transactional
    public List<Map<String, Object>> indicators() {
        UUID w = WorkspaceContext.require().workspaceId();
        seed(w);
        return jdbc.sql("select id, code, label, position from psych_indicators where workspace_id = :w order by position").param("w", w).query().listOfRows();
    }

    @PostMapping("/psych/indicators")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String, Object> addIndicator(@RequestBody Map<String, Object> b) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        seed(w);
        String code = b.get("code") == null ? "" : b.get("code").toString().strip().toUpperCase();
        String label = b.get("label") == null ? "" : b.get("label").toString().strip();
        if (!code.matches("[A-Z0-9]{2,8}")) throw ApiException.badRequest("Le code est de 2 à 8 lettres ou chiffres");
        if (label.isEmpty()) throw ApiException.badRequest("Le libellé est obligatoire");
        if (jdbc.sql("select count(*) from psych_indicators where workspace_id = :w and code = :c").param("w", w).param("c", code).query(Long.class).single() > 0)
            throw new ApiException(HttpStatus.CONFLICT, "Ce code existe déjà");
        UUID id = UUID.randomUUID();
        jdbc.sql("insert into psych_indicators(id, workspace_id, code, label, position) select :i,:w,:c,:l, coalesce(max(position),0)+1 from psych_indicators where workspace_id = :w")
                .param("i", id).param("w", w).param("c", code).param("l", label).update();
        return Map.of("id", id);
    }

    @PatchMapping("/psych/indicators/{id}")
    @Transactional
    public void renameIndicator(@PathVariable UUID id, @RequestBody Map<String, String> body) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        if (jdbc.sql("select count(*) from psych_indicators where id = :i and workspace_id = :w").param("i", id).param("w", w).query(Long.class).single() == 0) throw ApiException.notFound("Indicateur");
        for (var e : body.entrySet()) {
            String v = e.getValue() == null ? "" : e.getValue().strip();
            switch (e.getKey()) {
                case "code" -> {
                    v = v.toUpperCase();
                    if (!v.matches("[A-Z0-9]{2,8}")) throw ApiException.badRequest("Le code est de 2 à 8 lettres ou chiffres");
                    try {
                        jdbc.sql("update psych_indicators set code = :c where id = :i").param("c", v).param("i", id).update();
                    } catch (org.springframework.dao.DuplicateKeyException ex) {
                        throw new ApiException(HttpStatus.CONFLICT, "Le code « " + v + " » est déjà pris");
                    }
                }
                case "label" -> {
                    if (v.isEmpty()) throw ApiException.badRequest("Le nom ne peut pas être vide");
                    jdbc.sql("update psych_indicators set label = :l where id = :i").param("l", v).param("i", id).update();
                }
                default -> throw ApiException.badRequest("Champ modifiable : code ou label");
            }
        }
    }

    @DeleteMapping("/psych/indicators/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void deleteIndicator(@PathVariable UUID id) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        try {
            if (jdbc.sql("delete from psych_indicators where id = :i and workspace_id = :w").param("i", id).param("w", w).update() == 0) throw ApiException.notFound("Indicateur");
        } catch (DataIntegrityViolationException e) {
            throw new ApiException(HttpStatus.CONFLICT, "Cet indicateur a des valeurs enregistrées : supprimez-les d'abord");
        }
    }

    @GetMapping("/{id}/psych")
    @Transactional
    public Map<String, Object> list(@PathVariable UUID id,
                                    @RequestParam(name = "view_mode", required = false) String viewMode,
                                    @RequestParam(name = "as_of", required = false) Integer year,
                                    @RequestParam(name = "as_of_ordinal", required = false) Integer ordinal) {
        UUID w = WorkspaceContext.require().workspaceId();
        characters.requireExists(w, id);
        seed(w);
        Integer k = null;
        boolean reader = "reader".equals(viewMode);
        if ("chronological".equals(viewMode) || reader) {
            if (year == null) throw ApiException.badRequest("as_of (année) requis en mode chronologique");
            k = year * 10000 + (ordinal == null ? 9999 : ordinal);
        } else if (viewMode != null && !"author".equals(viewMode)) throw ApiException.badRequest("view_mode invalide : " + viewMode);
        var indicators = jdbc.sql("select id, code, label from psych_indicators where workspace_id = :w order by position").param("w", w).query().listOfRows();
        var rows = jdbc.sql("""
                select s.id, s.event_text, s.comment, s.validation_status, d.year as d_year, d.label as d_label, d.sort_key as d_sort_key
                from psych_snapshots s left join narrative_dates d on d.id = s.date_id
                where s.character_id = :c and s.workspace_id = :w and (cast(:k as int) is null or d.sort_key is null or d.sort_key <= :k)
                  and (not :reader or s.validation_status = 'CONFIRME')
                order by d.sort_key nulls first, s.created_at
                """).param("c", id).param("w", w).param("k", k).param("reader", reader).query().listOfRows();
        List<Map<String, Object>> snaps = new ArrayList<>();
        for (var r : rows) {
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("id", r.get("id"));
            v.put("date", DateJson.of(r, "d_"));
            v.put("event", r.get("event_text"));
            v.put("comment", r.get("comment"));
            v.put("validationStatus", r.get("validation_status"));
            Map<String, Object> values = new LinkedHashMap<>();
            for (var x : jdbc.sql("select i.code, v.value from psych_values v join psych_indicators i on i.id = v.indicator_id where v.snapshot_id = :s").param("s", r.get("id")).query().listOfRows())
                values.put((String) x.get("code"), x.get("value"));
            v.put("values", values);
            snaps.add(v);
        }
        return Map.of("indicators", indicators, "snapshots", snaps);
    }

    private void saveValues(UUID w, UUID snapshot, Map<String, Number> values) {
        jdbc.sql("delete from psych_values where snapshot_id = :s").param("s", snapshot).update();
        if (values == null) return;
        for (var e : values.entrySet()) {
            if (e.getValue() == null) continue;   // inconnu : pas de ligne
            Number n = e.getValue();
            if (n.doubleValue() != Math.rint(n.doubleValue()) || n.intValue() < 0 || n.intValue() > 100)
                throw ApiException.badRequest("« " + e.getKey() + " » doit être un entier de 0 à 100");
            UUID ind = jdbc.sql("select id from psych_indicators where workspace_id = :w and code = :c").param("w", w).param("c", e.getKey()).query(UUID.class).optional()
                    .orElseThrow(() -> ApiException.badRequest("Indicateur inconnu : " + e.getKey()));
            jdbc.sql("insert into psych_values(snapshot_id, indicator_id, value) values (:s,:i,:v)").param("s", snapshot).param("i", ind).param("v", n.intValue()).update();
        }
    }

    private UUID date(UUID w, Object raw) {
        D d = DateJson.parse(raw);
        return d == null ? null : dates.findOrCreate(w, d.year(), d.label(), d.ordinal());
    }

    @PostMapping("/{id}/psych")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String, Object> add(@PathVariable UUID id, @RequestBody SnapshotIn b) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        characters.requireExists(w, id);
        seed(w);
        UUID sid = UUID.randomUUID();
        jdbc.sql("insert into psych_snapshots(id, workspace_id, character_id, date_id, event_text, comment, validation_status) values (:i,:w,:c,:d,:e,:m,:s)")
                .param("i", sid).param("w", w).param("c", id).param("d", date(w, b.date()))
                .param("e", b.event() == null || b.event().isBlank() ? null : b.event().strip())
                .param("m", b.comment() == null || b.comment().isBlank() ? null : b.comment().strip()).param("s", FactsService.status(b.status())).update();
        saveValues(w, sid, b.values());
        return Map.of("id", sid);
    }

    @PatchMapping("/{id}/psych/{sid}")
    @Transactional
    public void patch(@PathVariable UUID id, @PathVariable UUID sid, @RequestBody SnapshotIn b) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        if (jdbc.sql("select count(*) from psych_snapshots where id = :s and character_id = :c and workspace_id = :w").param("s", sid).param("c", id).param("w", w).query(Long.class).single() == 0)
            throw ApiException.notFound("Relevé psychologique");
        jdbc.sql("update psych_snapshots set date_id = :d, event_text = :e, comment = :m, validation_status = :s where id = :i")
                .param("d", date(w, b.date())).param("e", b.event() == null || b.event().isBlank() ? null : b.event().strip())
                .param("m", b.comment() == null || b.comment().isBlank() ? null : b.comment().strip()).param("s", FactsService.status(b.status())).param("i", sid).update();
        saveValues(w, sid, b.values());
    }

    @DeleteMapping("/{id}/psych/{sid}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void delete(@PathVariable UUID id, @PathVariable UUID sid) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        if (jdbc.sql("delete from psych_snapshots where id = :s and character_id = :c and workspace_id = :w").param("s", sid).param("c", id).param("w", w).update() == 0)
            throw ApiException.notFound("Relevé psychologique");
    }
}
