package lum.catalog;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lum.catalog.ChapterController.ImportRequest;
import lum.catalog.ManuscriptFiles.Piece;
import lum.catalog.ManuscriptFiles.Source;
import lum.common.ApiException;
import lum.common.WorkspaceContext;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Import de fichiers : plusieurs fichiers TXT/Markdown/HTML/DOCX, une archive ZIP, ou un livre complet dans un seul fichier
 * (découpé aux titres « Chapitre N »). Un aperçu (dryRun) précède l'import ; les chapitres déjà présents (même numéro)
 * ne sont jamais écrasés sans choix explicite.
 */
@RestController
@RequestMapping("/api/catalog")
public class ImportFilesController {

    static final int MAX_CHAPTERS = 500;

    private final JdbcClient jdbc;
    private final ChapterController chapters;

    public ImportFilesController(JdbcClient jdbc, ChapterController chapters) {
        this.jdbc = jdbc;
        this.chapters = chapters;
    }

    /**
     * onConflict : SKIP (défaut, ignore les chapitres dont le numéro existe déjà), NEW_VERSION (nouvelle version du chapitre existant)
     * ou NEW_CHAPTER (crée un chapitre de plus).
     */
    @PostMapping("/books/{bookId}/import-files")
    @ResponseStatus(HttpStatus.OK)
    @Transactional
    public Map<String, Object> importFiles(@org.springframework.web.bind.annotation.PathVariable UUID bookId,
                                           @RequestParam("files") List<MultipartFile> files,
                                           @RequestParam(required = false) UUID partId,
                                           @RequestParam(defaultValue = "true") boolean split,
                                           @RequestParam(defaultValue = "true") boolean dryRun,
                                           @RequestParam(defaultValue = "SKIP") String onConflict) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        if (!List.of("SKIP", "NEW_VERSION", "NEW_CHAPTER").contains(onConflict)) throw ApiException.badRequest("onConflict invalide : " + onConflict);
        if (jdbc.sql("select count(*) from books where id = :b and workspace_id = :w and deleted_at is null").param("b", bookId).param("w", w).query(Long.class).single() == 0)
            throw ApiException.notFound("Livre");
        if (files == null || files.isEmpty()) throw ApiException.badRequest("Aucun fichier");

        List<Source> sources = new ArrayList<>();
        for (MultipartFile f : files) {
            try {
                String name = f.getOriginalFilename() == null ? "fichier" : f.getOriginalFilename();
                sources.addAll(ManuscriptFiles.read(name, f.getBytes()));
            } catch (IOException e) {
                throw ApiException.badRequest("Fichier illisible");
            }
        }
        List<Piece> pieces = new ArrayList<>();
        for (Source s : sources) pieces.addAll(ManuscriptFiles.pieces(s, split));
        if (pieces.isEmpty()) throw ApiException.badRequest("Aucun texte trouvé dans les fichiers");
        if (pieces.size() > MAX_CHAPTERS) throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "Trop de chapitres (" + pieces.size() + ", maximum " + MAX_CHAPTERS + ")");

        List<Map<String, Object>> report = new ArrayList<>();
        int created = 0, versions = 0, skipped = 0;
        for (Piece p : pieces) {
            String title = p.title().length() > 300 ? p.title().substring(0, 300) : p.title();
            int words = p.text().isBlank() ? 0 : p.text().strip().split("\\s+").length;
            UUID existing = p.displayNumber() == null ? null : jdbc.sql("""
                    select id from chapters where book_id = :b and workspace_id = :w and display_number = :d and deleted_at is null order by position limit 1
                    """).param("b", bookId).param("w", w).param("d", p.displayNumber()).query(UUID.class).optional().orElse(null);
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("file", p.file());
            line.put("displayNumber", p.displayNumber());
            line.put("title", title);
            line.put("words", words);
            line.put("conflict", existing != null);
            String action = existing == null ? "CREATE" : switch (onConflict) { case "NEW_VERSION" -> "NEW_VERSION"; case "NEW_CHAPTER" -> "CREATE"; default -> "SKIP"; };
            line.put("action", action);
            if (!dryRun && !action.equals("SKIP")) {
                boolean version = action.equals("NEW_VERSION");
                var res = chapters.importChapter(new ImportRequest(bookId, partId, version ? existing : null, version ? "NEW_VERSION" : "NEW_CHAPTER",
                        p.displayNumber(), title, null, null, null, p.text(), p.file()));
                line.put("chapterId", res.chapterId());
            }
            switch (action) { case "SKIP" -> skipped++; case "NEW_VERSION" -> versions++; default -> created++; }
            report.add(line);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("dryRun", dryRun);
        out.put("created", created);
        out.put("newVersions", versions);
        out.put("skipped", skipped);
        out.put("chapters", report);
        return out;
    }
}
