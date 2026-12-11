package lum.catalog;

import java.util.Map;
import java.util.UUID;
import lum.common.ApiException;
import lum.common.WorkspaceContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Progression de lecture : un seul chapitre mémorisé par utilisateur et par livre. Accessible aussi aux lecteurs (pas une écriture de contenu). */
@RestController
@RequestMapping("/api/catalog")
public class ReadingController {

    record ProgressIn(UUID chapterId) {}

    private final JdbcClient jdbc;

    public ReadingController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @PutMapping("/books/{bookId}/progress")
    @Transactional
    public void save(@PathVariable UUID bookId, @RequestBody ProgressIn b) {
        var ctx = WorkspaceContext.require();
        if (b.chapterId() == null) throw ApiException.badRequest("chapterId requis");
        if (jdbc.sql("select count(*) from chapters where id = :c and book_id = :b and workspace_id = :w and deleted_at is null")
                .param("c", b.chapterId()).param("b", bookId).param("w", ctx.workspaceId()).query(Long.class).single() == 0) throw ApiException.notFound("Chapitre");
        jdbc.sql("""
                insert into reading_progress(user_id, book_id, workspace_id, chapter_id) values (:u,:b,:w,:c)
                on conflict (user_id, book_id) do update set chapter_id = excluded.chapter_id, updated_at = now()
                """).param("u", ctx.userId()).param("b", bookId).param("w", ctx.workspaceId()).param("c", b.chapterId()).update();
    }

    @GetMapping("/books/{bookId}/progress")
    public Map<String, Object> get(@PathVariable UUID bookId) {
        var ctx = WorkspaceContext.require();
        var rows = jdbc.sql("""
                select p.chapter_id as "chapterId", c.title, c.display_number as "displayNumber", p.updated_at as "updatedAt"
                from reading_progress p join chapters c on c.id = p.chapter_id and c.deleted_at is null
                where p.user_id = :u and p.book_id = :b and p.workspace_id = :w
                """).param("u", ctx.userId()).param("b", bookId).param("w", ctx.workspaceId()).query().listOfRows();
        return rows.isEmpty() ? Map.of() : rows.get(0);
    }
}
