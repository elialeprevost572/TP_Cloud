package lum.catalog;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lum.catalog.ChapterController.ManuscriptChapter;
import lum.common.ApiException;
import lum.common.WorkspaceContext;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Export du manuscrit assemblé en Markdown : livre entier, une partie ou un chapitre. */
@RestController
@RequestMapping("/api/catalog")
public class ManuscriptExportController {

    private final JdbcClient jdbc;
    private final ChapterController chapters;

    public ManuscriptExportController(JdbcClient jdbc, ChapterController chapters) {
        this.jdbc = jdbc;
        this.chapters = chapters;
    }

    @GetMapping(value = "/books/{id}/export", produces = "text/markdown;charset=UTF-8")
    public ResponseEntity<String> export(@PathVariable UUID id, @RequestParam(required = false) UUID partId, @RequestParam(required = false) UUID chapterId) {
        UUID w = WorkspaceContext.require().workspaceId();
        var book = jdbc.sql("select title, subtitle from books where id = :b and workspace_id = :w and deleted_at is null").param("b", id).param("w", w).query().listOfRows();
        if (book.isEmpty()) throw ApiException.notFound("Livre");
        List<ManuscriptChapter> all = chapters.manuscript(id);
        if (chapterId != null) all = all.stream().filter(c -> c.id().equals(chapterId)).toList();
        else if (partId != null) all = all.stream().filter(c -> partId.equals(c.partId())).toList();
        if (all.isEmpty()) throw ApiException.notFound("Rien à exporter");

        Map<UUID, String> partTitles = new java.util.HashMap<>();
        for (var p : jdbc.sql("select id, title from parts where book_id = :b").param("b", id).query().listOfRows()) partTitles.put((UUID) p.get("id"), (String) p.get("title"));

        StringBuilder md = new StringBuilder("# ").append(book.get(0).get("title")).append("\n\n");
        if (book.get(0).get("subtitle") != null) md.append("*").append(book.get(0).get("subtitle")).append("*\n\n");
        UUID currentPart = null;
        boolean first = true;
        for (ManuscriptChapter c : all) {
            if (c.partId() != null && !c.partId().equals(currentPart) || (first && c.partId() != null)) {
                currentPart = c.partId();
                md.append("## ").append(partTitles.getOrDefault(currentPart, "Partie")).append("\n\n");
            }
            first = false;
            md.append("### ").append(c.displayNumber() == null || c.displayNumber().isBlank() ? "" : c.displayNumber() + ". ").append(c.title()).append("\n\n");
            for (var b : c.blocks()) md.append(b.text()).append("\n\n");
        }
        String file = ((String) book.get(0).get("title")).replaceAll("[^A-Za-z0-9._-]+", "_");
        return ResponseEntity.ok().contentType(new MediaType("text", "markdown", StandardCharsets.UTF_8))
                .header("Content-Disposition", "attachment; filename=\"" + file + ".md\"").body(md.toString());
    }
}
