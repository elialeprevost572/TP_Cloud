package lum.characters;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import lum.common.ApiException;
import lum.common.WorkspaceContext;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Lecture du Bingo Book.
 * view_mode=author : tout. view_mode=chronological : faits datés jusqu'à as_of (année) et as_of_ordinal (ordre dans l'année).
 */
@RestController
@RequestMapping("/api/characters")
public class BingoBookController {

    private final BingoBookService service;
    private final JdbcClient jdbc;

    private final ScopeService scopes;
    private final BiographyController biographies;
    public BingoBookController(BingoBookService service, JdbcClient jdbc, ScopeService scopes, BiographyController biographies) {
        this.scopes = scopes;
        this.biographies = biographies;
        this.service = service;
        this.jdbc = jdbc;
    }

    /** Fin d'une période : une date sans moment (« 2008 ») veut dire quelque part dans l'année, donc jusqu'à la fin de cette année. */
    static Integer upperKey(Integer keyTo) {
        return keyTo == null ? null : (keyTo % 10000 == 0 ? keyTo + 9999 : keyTo);
    }

    /** Date de consultation et/ou période étudiée (un tome, une partie, un chapitre) : key_from et key_to sont des clés année × 10 000 + moment. */
    static BingoBookService.AsOf asOf(String viewMode, Integer year, Integer ordinal, Integer keyFrom, Integer keyTo) {
        var base = asOf(viewMode, year, ordinal);
        if (keyFrom == null && keyTo == null) return base;
        Integer upper = base == null ? null : base.key();
        Integer to = upperKey(keyTo);
        if (to != null && (upper == null || to < upper)) upper = to;
        return new BingoBookService.AsOf(upper == null ? null : upper / 10000, upper == null ? null : upper % 10000, base != null && base.reader(), keyFrom);
    }

    static BingoBookService.AsOf asOf(String viewMode, Integer year, Integer ordinal) {
        String mode = viewMode == null ? (year == null ? "author" : "chronological") : viewMode;
        return switch (mode) {
            case "author" -> null;
            case "chronological" -> {
                if (year == null) throw ApiException.badRequest("as_of (année) requis en mode chronologique");
                yield new BingoBookService.AsOf(year, ordinal);
            }
            case "reader" -> {
                if (year == null) throw ApiException.badRequest("as_of (année) requis en mode lecteur");
                yield new BingoBookService.AsOf(year, ordinal, true);
            }
            default -> throw ApiException.badRequest("view_mode invalide : " + mode);
        };
    }

    @GetMapping("/{id}/bingo-book")
    @Transactional
    public Map<String, Object> bingoBook(@PathVariable UUID id,
                                         @RequestParam(name = "view_mode", required = false) String viewMode,
                                         @RequestParam(name = "as_of", required = false) Integer year,
                                         @RequestParam(name = "as_of_ordinal", required = false) Integer ordinal,
                                         @RequestParam(name = "key_from", required = false) Integer keyFrom,
                                         @RequestParam(name = "key_to", required = false) Integer keyTo) {
        UUID w = WorkspaceContext.require().workspaceId();
        return service.sheet(w, id, asOf(viewMode, year, ordinal, keyFrom, keyTo), false);
    }

    @GetMapping("/{id}/statistics")
    @Transactional
    public Map<String, Object> statistics(@PathVariable UUID id,
                                          @RequestParam(name = "view_mode", required = false) String viewMode,
                                          @RequestParam(name = "as_of", required = false) Integer year,
                                          @RequestParam(name = "as_of_ordinal", required = false) Integer ordinal,
                                          @RequestParam(name = "key_from", required = false) Integer keyFrom,
                                          @RequestParam(name = "key_to", required = false) Integer keyTo) {
        UUID w = WorkspaceContext.require().workspaceId();
        if (jdbc.sql("select count(*) from characters where id = :i and workspace_id = :w and deleted_at is null")
                .param("i", id).param("w", w).query(Long.class).single() == 0) throw ApiException.notFound("Personnage");
        var a = asOf(viewMode, year, ordinal, keyFrom, keyTo);
        return service.statistics(w, id, a == null ? null : a.key(), false, a != null && a.reader(), a == null ? null : a.fromKey());
    }

    /** Chronologie d'un personnage : rangs, relevés, événements et sauvetages, triés par date narrative. */
    @GetMapping("/{id}/timeline")
    public List<Map<String, Object>> timeline(@PathVariable UUID id,
                                              @RequestParam(name = "key_from", required = false) Integer keyFrom,
                                              @RequestParam(name = "key_to", required = false) Integer keyTo) {
        UUID w = WorkspaceContext.require().workspaceId();
        if (jdbc.sql("select count(*) from characters where id = :i and workspace_id = :w").param("i", id).param("w", w).query(Long.class).single() == 0)
            throw ApiException.notFound("Personnage");
        return jdbc.sql("""
                select * from (
                  select 'RANG' as kind, r.code as title, d.year, d.label, d.sort_key, cast(null as text) as detail, cast(null as text) as event from character_rank_history h
                    join ranks r on r.id = h.rank_id join narrative_dates d on d.id = h.date_id where h.character_id = :c
                  union all
                  select 'RELEVE', 'Relevé statistique', d.year, d.label, d.sort_key,
                         (select string_agg(i.code || ' ' || trim(trailing '.' from trim(trailing '0' from v.value::text)), ' · ' order by i.position)
                            from stat_values v join stat_indicators i on i.id = v.indicator_id where v.snapshot_id = s.id),
                         e.name from stat_snapshots s
                    join narrative_dates d on d.id = s.date_id left join events e on e.id = s.event_id where s.character_id = :c
                  union all
                  select e.category, e.name, d.year, d.label, d.sort_key, p.role, cast(null as text) from event_participants p
                    join events e on e.id = p.event_id left join narrative_dates d on d.id = e.date_id where p.character_id = :c
                  union all
                  select 'SAUVETAGE', case when r.rescued_id = :c then 'Sauvé par ' || o.display_name else 'A sauvé ' || o.display_name end,
                         d.year, d.label, d.sort_key, r.danger, cast(null as text) from rescues r
                    join characters o on o.id = case when r.rescued_id = :c then r.rescuer_id else r.rescued_id end
                    left join narrative_dates d on d.id = r.date_id where r.rescued_id = :c or r.rescuer_id = :c
                ) t where (cast(:kf as int) is null or sort_key >= :kf) and (cast(:kt as int) is null or sort_key <= :kt)
                order by sort_key nulls last, kind
                """).param("c", id).param("kf", keyFrom).param("kt", upperKey(keyTo)).query().listOfRows();
    }

    @GetMapping("/events")
    public List<Map<String, Object>> events(@RequestParam(name = "key_from", required = false) Integer keyFrom,
                                            @RequestParam(name = "key_to", required = false) Integer keyTo) {
        UUID w = WorkspaceContext.require().workspaceId();
        return jdbc.sql("""
                select e.id, e.name, e.category, e.validation_status, d.year, d.label, d.sort_key,
                       (select count(*) from event_participants p where p.event_id = e.id)
                     + (select count(distinct s.character_id) from stat_snapshots s where s.event_id = e.id) as participant_count
                from events e left join narrative_dates d on d.id = e.date_id
                where e.workspace_id = :w
                  and (cast(:kf as int) is null or d.sort_key >= :kf) and (cast(:kt as int) is null or d.sort_key <= :kt)
                order by d.sort_key nulls last, e.name
                """).param("w", w).param("kf", keyFrom).param("kt", upperKey(keyTo)).query().listOfRows();
    }

    /** Export Markdown du Bingo Book, trié par prénom (comme le Bingo Book existant). */
    @GetMapping(value = "/bingo-book/export", produces = "text/markdown;charset=UTF-8")
    @Transactional
    public ResponseEntity<String> export(@RequestParam(required = false) UUID seriesId,
                                         @RequestParam(required = false) UUID bookId,
                                         @RequestParam(required = false) List<UUID> chapterIds,
                                         @RequestParam(required = false) UUID organizationId,
                                         @RequestParam(required = false) Integer minImportance, @RequestParam(required = false) Integer maxImportance,
                                         @RequestParam(required = false) UUID universeId,
                                         @RequestParam(name = "view_mode", required = false) String viewMode,
                                         @RequestParam(name = "as_of", required = false) Integer year,
                                         @RequestParam(name = "as_of_ordinal", required = false) Integer ordinal,
                                         @RequestParam(name = "key_from", required = false) Integer keyFrom,
                                         @RequestParam(name = "key_to", required = false) Integer keyTo,
                                         @RequestParam(defaultValue = "Bingo Book") String title) {
        UUID w = WorkspaceContext.require().workspaceId();
        var asOf = asOf(viewMode, year, ordinal, keyFrom, keyTo);
        StringBuilder md = new StringBuilder("# ").append(title).append("\n\n");
        String letter = null;
        for (UUID id : orderedIds(w, new ScopeService.Scope(seriesId, bookId, chapterIds, organizationId, asOf == null ? null : asOf.key(), minImportance, maxImportance, universeId))) {
            var sheet = service.sheet(w, id, asOf, true);
            String name = (String) sheet.get("displayName");
            String l = name.isEmpty() ? "#" : name.substring(0, 1).toUpperCase();
            if (!l.equals(letter)) {
                md.append("## ").append(l).append(" — Personnages\n\n");
                letter = l;
            }
            md.append(MarkdownSheet.render(sheet)).append("\n");
        }
        return ResponseEntity.ok().contentType(new MediaType("text", "markdown", java.nio.charset.StandardCharsets.UTF_8))
                .header("Content-Disposition", "attachment; filename=\"bingo-book.md\"").body(md.toString());
    }

    /** Personnages du périmètre, triés par prénom (ordre de l'abécédaire). */
    private List<UUID> orderedIds(UUID w, ScopeService.Scope scope) {
        var in = scopes.characterIds(w, scope);
        List<UUID> all = jdbc.sql("""
                select c.id from characters c
                where c.workspace_id = :w and c.deleted_at is null
                order by coalesce((select value from character_names n where n.character_id = c.id and n.kind = 'PRENOM' order by position limit 1), c.display_name),
                         c.display_name
                """).param("w", w).query(UUID.class).list();
        return in == null ? all : all.stream().filter(in::contains).toList();
    }

    /** Abécédaire biographique en Markdown : les 20 rubriques de chaque personnage du périmètre. */
    @GetMapping(value = "/biography/export", produces = "text/markdown;charset=UTF-8")
    @Transactional
    @SuppressWarnings("unchecked")
    public ResponseEntity<String> exportBiographies(@RequestParam(required = false) UUID seriesId,
                                                    @RequestParam(required = false) UUID bookId,
                                                    @RequestParam(required = false) List<UUID> chapterIds,
                                                    @RequestParam(required = false) UUID organizationId,
                                                    @RequestParam(required = false) Integer minImportance, @RequestParam(required = false) Integer maxImportance,
                                                    @RequestParam(required = false) UUID universeId,
                                                    @RequestParam(name = "view_mode", required = false) String viewMode,
                                                    @RequestParam(name = "as_of", required = false) Integer year,
                                                    @RequestParam(name = "as_of_ordinal", required = false) Integer ordinal,
                                                    @RequestParam(defaultValue = "Abécédaire biographique") String title) {
        UUID w = WorkspaceContext.require().workspaceId();
        var asOf = asOf(viewMode, year, ordinal);
        Integer k = asOf == null ? null : asOf.key();
        StringBuilder md = new StringBuilder("# ").append(title).append("\n\n");
        String letter = null;
        for (UUID id : orderedIds(w, new ScopeService.Scope(seriesId, bookId, chapterIds, organizationId, k, minImportance, maxImportance, universeId))) {
            var sheet = biographies.sheet(w, id, k, asOf != null && asOf.reader());
            String name = (String) sheet.get("displayName");
            String l = name.isEmpty() ? "#" : name.substring(0, 1).toUpperCase();
            if (!l.equals(letter)) {
                md.append("## ").append(l).append(" — Personnages\n\n");
                letter = l;
            }
            md.append("### ").append(name).append("\n\n");
            var order = (List<Map<String, Object>>) sheet.get("sectionOrder");
            var sections = (Map<String, Object>) sheet.get("sections");
            int n = 1;
            for (var sec : order) {
                String body = plain(sections.get(sec.get("key")));
                if (!body.isBlank()) md.append(n).append(". **").append(sec.get("title")).append("**\n").append(body).append("\n");
                n++;
            }
        }
        return ResponseEntity.ok().contentType(new MediaType("text", "markdown", java.nio.charset.StandardCharsets.UTF_8))
                .header("Content-Disposition", "attachment; filename=\"abecedaire-biographique.md\"").body(md.toString());
    }

    private static final java.util.Set<String> SKIP = java.util.Set.of("id", "characterAId", "characterBId", "sourceId", "targetId", "placeId", "bookId", "chapterId", "sortKey", "validationStatus", "snapshots");

    /** Texte lisible d'une rubrique : listes à puces, valeurs séparées par « · » ; les identifiants techniques sont omis. */
    @SuppressWarnings("unchecked")
    private static String plain(Object v) {
        if (v == null) return "";
        if (v instanceof List<?> l) {
            StringBuilder sb = new StringBuilder();
            for (Object o : l) {
                String line = o instanceof Map<?, ?> m ? oneLine((Map<String, Object>) m) : String.valueOf(o);
                if (!line.isBlank()) sb.append("   - ").append(line).append("\n");
            }
            return sb.toString();
        }
        if (v instanceof Map<?, ?> m) {
            String line = oneLine((Map<String, Object>) m);
            return line.isBlank() ? "" : "   " + line + "\n";
        }
        String s = String.valueOf(v);
        return s.isBlank() ? "" : "   " + s.replace("\n", "\n   ") + "\n";
    }

    @SuppressWarnings("unchecked")
    private static String oneLine(Map<String, Object> m) {
        List<String> parts = new java.util.ArrayList<>();
        for (var e : m.entrySet()) {
            if (SKIP.contains(e.getKey()) || e.getValue() == null) continue;
            Object x = e.getValue();
            if (x instanceof Map<?, ?> d && d.containsKey("year")) x = d.get("label") != null ? d.get("year") + " — " + d.get("label") : String.valueOf(d.get("year"));
            else if (x instanceof Map<?, ?> || x instanceof List<?>) continue;
            String t = String.valueOf(x);
            if (!t.isBlank()) parts.add(t);
        }
        return String.join(" · ", parts);
    }

    @GetMapping(value = "/{id}/bingo-book/export", produces = "text/markdown;charset=UTF-8")
    @Transactional
    public String exportOne(@PathVariable UUID id) {
        UUID w = WorkspaceContext.require().workspaceId();
        return MarkdownSheet.render(service.sheet(w, id, null, true));
    }
}
