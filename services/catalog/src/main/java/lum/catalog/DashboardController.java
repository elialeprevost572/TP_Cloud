package lum.catalog;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import lum.common.WorkspaceContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Tableau de bord : volumes, chapitres récemment modifiés, lectures en cours, analyses à traiter. */
@RestController
@RequestMapping("/api/catalog")
public class DashboardController {

    private final JdbcClient jdbc;

    public DashboardController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    private long count(String sql, UUID w) {
        return jdbc.sql(sql).param("w", w).query(Long.class).single();
    }

    @GetMapping("/dashboard")
    public Map<String, Object> dashboard() {
        var ctx = WorkspaceContext.require();
        UUID w = ctx.workspaceId();
        Map<String, Object> out = new LinkedHashMap<>();
        Map<String, Object> totals = new LinkedHashMap<>();
        totals.put("universes", count("select count(*) from universes where workspace_id = :w and deleted_at is null", w));
        totals.put("series", count("select count(*) from series where workspace_id = :w and deleted_at is null", w));
        totals.put("books", count("select count(*) from books where workspace_id = :w and deleted_at is null", w));
        totals.put("independentBooks", count("select count(*) from books where workspace_id = :w and deleted_at is null and series_id is null", w));
        totals.put("chapters", count("select count(*) from chapters where workspace_id = :w and deleted_at is null", w));
        totals.put("words", count("""
                select coalesce(sum(v.word_count),0) from chapters c join chapter_versions v on v.id = c.current_version_id
                where c.workspace_id = :w and c.deleted_at is null
                """, w));
        out.put("totals", totals);
        // Narrative inconsistencies are not tracked; the notifications that exist are analysis ones.
        out.put("pendingAnalysis", count("select count(*) from chapters where workspace_id = :w and deleted_at is null and analysis_status = 'ANALYSE_EN_ATTENTE'", w));
        out.put("ambiguousMentions", count("select coalesce(sum(ambiguous_count),0) from chapters where workspace_id = :w and deleted_at is null", w));
        out.put("recentChapters", jdbc.sql("""
                select c.id, c.book_id as "bookId", c.title, c.display_number as "displayNumber", b.title as "bookTitle", c.updated_at as "updatedAt"
                from chapters c join books b on b.id = c.book_id
                where c.workspace_id = :w and c.deleted_at is null order by c.updated_at desc limit 5
                """).param("w", w).query().listOfRows());
        out.put("continueReading", jdbc.sql("""
                select p.book_id as "bookId", b.title as "bookTitle", p.chapter_id as "chapterId", c.title as "chapterTitle", c.display_number as "displayNumber", p.updated_at as "updatedAt"
                from reading_progress p join chapters c on c.id = p.chapter_id and c.deleted_at is null join books b on b.id = p.book_id and b.deleted_at is null
                where p.user_id = :u and p.workspace_id = :w order by p.updated_at desc limit 5
                """).param("u", ctx.userId()).param("w", w).query().listOfRows());
        return out;
    }
}
