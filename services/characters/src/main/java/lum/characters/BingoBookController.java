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

    public BingoBookController(BingoBookService service, JdbcClient jdbc) {
        this.service = service;
        this.jdbc = jdbc;
    }

    static BingoBookService.AsOf asOf(String viewMode, Integer year, Integer ordinal) {
        String mode = viewMode == null ? (year == null ? "author" : "chronological") : viewMode;
        return switch (mode) {
            case "author" -> null;
            case "chronological" -> {
                if (year == null) throw ApiException.badRequest("as_of (année) requis en mode chronologique");
                yield new BingoBookService.AsOf(year, ordinal);
            }
            case "reader" -> throw ApiException.badRequest("Le mode lecteur n'est pas encore disponible");
            default -> throw ApiException.badRequest("view_mode invalide : " + mode);
        };
    }

    @GetMapping("/{id}/bingo-book")
    @Transactional
    public Map<String, Object> bingoBook(@PathVariable UUID id,
                                         @RequestParam(name = "view_mode", required = false) String viewMode,
                                         @RequestParam(name = "as_of", required = false) Integer year,
                                         @RequestParam(name = "as_of_ordinal", required = false) Integer ordinal) {
        UUID w = WorkspaceContext.require().workspaceId();
        return service.sheet(w, id, asOf(viewMode, year, ordinal), false);
    }

    @GetMapping("/{id}/statistics")
    @Transactional
    public Map<String, Object> statistics(@PathVariable UUID id,
                                          @RequestParam(name = "view_mode", required = false) String viewMode,
                                          @RequestParam(name = "as_of", required = false) Integer year,
                                          @RequestParam(name = "as_of_ordinal", required = false) Integer ordinal) {
        UUID w = WorkspaceContext.require().workspaceId();
        if (jdbc.sql("select count(*) from characters where id = :i and workspace_id = :w and deleted_at is null")
                .param("i", id).param("w", w).query(Long.class).single() == 0) throw ApiException.notFound("Personnage");
        var a = asOf(viewMode, year, ordinal);
        return service.statistics(w, id, a == null ? null : a.key(), false);
    }

    /** Chronologie d'un personnage : rangs, relevés, événements et sauvetages, triés par date narrative. */
    @GetMapping("/{id}/timeline")
    public List<Map<String, Object>> timeline(@PathVariable UUID id) {
        UUID w = WorkspaceContext.require().workspaceId();
        if (jdbc.sql("select count(*) from characters where id = :i and workspace_id = :w").param("i", id).param("w", w).query(Long.class).single() == 0)
            throw ApiException.notFound("Personnage");
        return jdbc.sql("""
                select * from (
                  select 'RANG' as kind, r.code as title, d.year, d.label, d.sort_key from character_rank_history h
                    join ranks r on r.id = h.rank_id join narrative_dates d on d.id = h.date_id where h.character_id = :c
                  union all
                  select 'RELEVE', coalesce(e.name, d.label, 'Relevé'), d.year, d.label, d.sort_key from stat_snapshots s
                    join narrative_dates d on d.id = s.date_id left join events e on e.id = s.event_id where s.character_id = :c
                  union all
                  select e.category, e.name, d.year, d.label, d.sort_key from event_participants p
                    join events e on e.id = p.event_id left join narrative_dates d on d.id = e.date_id where p.character_id = :c
                  union all
                  select 'SAUVETAGE', case when r.rescued_id = :c then 'Sauvé par ' || o.display_name else 'A sauvé ' || o.display_name end,
                         d.year, d.label, d.sort_key from rescues r
                    join characters o on o.id = case when r.rescued_id = :c then r.rescuer_id else r.rescued_id end
                    left join narrative_dates d on d.id = r.date_id where r.rescued_id = :c or r.rescuer_id = :c
                ) t order by sort_key nulls last, kind
                """).param("c", id).query().listOfRows();
    }

    @GetMapping("/events")
    public List<Map<String, Object>> events() {
        UUID w = WorkspaceContext.require().workspaceId();
        return jdbc.sql("""
                select e.id, e.name, e.category, e.validation_status, d.year, d.label, d.sort_key,
                       (select count(*) from event_participants p where p.event_id = e.id)
                     + (select count(distinct s.character_id) from stat_snapshots s where s.event_id = e.id) as participant_count
                from events e left join narrative_dates d on d.id = e.date_id
                where e.workspace_id = :w order by d.sort_key nulls last, e.name
                """).param("w", w).query().listOfRows();
    }

    /** Export Markdown du Bingo Book, trié par prénom (comme le Bingo Book existant). */
    @GetMapping(value = "/bingo-book/export", produces = "text/markdown;charset=UTF-8")
    @Transactional
    public ResponseEntity<String> export(@RequestParam(required = false) UUID seriesId,
                                         @RequestParam(required = false) UUID bookId,
                                         @RequestParam(defaultValue = "Bingo Book") String title) {
        UUID w = WorkspaceContext.require().workspaceId();
        List<UUID> ids = jdbc.sql("""
                select c.id from characters c
                where c.workspace_id = :w and c.deleted_at is null
                  and (cast(:s as uuid) is null or exists (select 1 from character_books b where b.character_id = c.id and b.series_id = :s))
                  and (cast(:b as uuid) is null or exists (select 1 from character_books b where b.character_id = c.id and b.book_id = :b))
                order by coalesce((select value from character_names n where n.character_id = c.id and n.kind = 'PRENOM' order by position limit 1), c.display_name),
                         c.display_name
                """).param("w", w).param("s", seriesId).param("b", bookId).query(UUID.class).list();
        StringBuilder md = new StringBuilder("# ").append(title).append("\n\n");
        String letter = null;
        for (UUID id : ids) {
            var sheet = service.sheet(w, id, null, true);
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

    @GetMapping(value = "/{id}/bingo-book/export", produces = "text/markdown;charset=UTF-8")
    @Transactional
    public String exportOne(@PathVariable UUID id) {
        UUID w = WorkspaceContext.require().workspaceId();
        return MarkdownSheet.render(service.sheet(w, id, null, true));
    }
}
