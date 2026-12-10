package lum.catalog;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lum.common.ApiException;
import lum.common.Outbox;
import lum.common.WorkspaceContext;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Import, versions et lecture des chapitres. */
@RestController
@RequestMapping("/api/catalog")
public class ChapterController {

    static final int MAX_CHARS = 2_000_000;

    /** mode : NEW_CHAPTER (défaut sans chapterId), NEW_VERSION (défaut avec chapterId). */
    record ImportRequest(UUID bookId, UUID partId, UUID chapterId, String mode, String displayNumber,
                         @NotBlank @Size(max = 300) String title, String narrativeLabel, Integer narrativeSortKey,
                         UUID povCharacterId, @NotBlank String text, String filename) {}
    record ImportResult(UUID chapterId, UUID versionId, int versionNumber, int blocks, int wordCount, String analysisStatus) {}
    record Block(UUID id, int position, String text) {}
    record ChapterDetail(UUID id, UUID bookId, UUID partId, String displayNumber, String title, String narrativeLabel,
                         Integer narrativeSortKey, UUID povCharacterId, String summary, String analysisStatus,
                         int candidatesCount, int ambiguousCount, UUID currentVersionId, int versionNumber,
                         List<Block> blocks, UUID previousChapterId, UUID nextChapterId) {}
    record VersionView(UUID id, int versionNumber, int wordCount, String sha256, String originalFilename, OffsetDateTime createdAt) {}

    private final JdbcClient jdbc;
    private final Outbox outbox;

    public ChapterController(JdbcClient jdbc, Outbox outbox) {
        this.jdbc = jdbc;
        this.outbox = outbox;
    }

    @PostMapping("/chapters/import")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Transactional
    public ImportResult importChapter(@Valid @RequestBody ImportRequest r) {
        var ctx = WorkspaceContext.requireWrite();
        UUID w = ctx.workspaceId();
        if (r.text().length() > MAX_CHARS) throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "Texte trop volumineux");
        List<String> paragraphs = split(r.text());
        if (paragraphs.isEmpty()) throw ApiException.badRequest("Texte vide");

        UUID chapterId = r.chapterId();
        UUID bookId;
        boolean newVersion = chapterId != null && !"NEW_CHAPTER".equals(r.mode());
        if (newVersion) {
            var row = jdbc.sql("select book_id from chapters where id = :i and workspace_id = :w and deleted_at is null")
                    .param("i", chapterId).param("w", w).query().listOfRows();
            if (row.isEmpty()) throw ApiException.notFound("Chapitre");
            bookId = (UUID) row.get(0).get("book_id");
        } else {
            if (r.bookId() == null) throw ApiException.badRequest("bookId requis");
            bookId = r.bookId();
            if (jdbc.sql("select count(*) from books where id = :b and workspace_id = :w and deleted_at is null")
                    .param("b", bookId).param("w", w).query(Long.class).single() == 0) throw ApiException.notFound("Livre");
            if (r.partId() != null && jdbc.sql("select count(*) from parts where id = :p and book_id = :b")
                    .param("p", r.partId()).param("b", bookId).query(Long.class).single() == 0) throw ApiException.notFound("Partie");
            chapterId = UUID.randomUUID();
            int pos = jdbc.sql("select coalesce(max(position),0)+1 from chapters where book_id = :b").param("b", bookId).query(Integer.class).single();
            jdbc.sql("""
                    insert into chapters(id, workspace_id, book_id, part_id, display_number, title, position, narrative_label,
                                         narrative_sort_key, pov_character_id)
                    values (:i,:w,:b,:p,:d,:t,:pos,:nl,:nk,:pov)
                    """).param("i", chapterId).param("w", w).param("b", bookId).param("p", r.partId()).param("d", r.displayNumber())
                    .param("t", r.title()).param("pos", pos).param("nl", r.narrativeLabel()).param("nk", r.narrativeSortKey())
                    .param("pov", r.povCharacterId()).update();
        }

        int versionNumber = jdbc.sql("select coalesce(max(version_number),0)+1 from chapter_versions where chapter_id = :c")
                .param("c", chapterId).query(Integer.class).single();
        UUID versionId = UUID.randomUUID();
        int words = paragraphs.stream().mapToInt(p -> p.split("\\s+").length).sum();
        jdbc.sql("insert into chapter_versions(id, workspace_id, chapter_id, version_number, word_count, sha256, original_filename, created_by) values (:i,:w,:c,:n,:wc,:h,:f,:u)")
                .param("i", versionId).param("w", w).param("c", chapterId).param("n", versionNumber).param("wc", words)
                .param("h", sha256(r.text())).param("f", r.filename()).param("u", ctx.userId()).update();

        List<Block> blocks = new ArrayList<>();
        for (int i = 0; i < paragraphs.size(); i++) {
            UUID bid = UUID.randomUUID();
            blocks.add(new Block(bid, i + 1, paragraphs.get(i)));
            jdbc.sql("insert into chapter_blocks(id, version_id, position, text, text_hash) values (:i,:v,:p,:t,:h)")
                    .param("i", bid).param("v", versionId).param("p", i + 1).param("t", paragraphs.get(i)).param("h", sha256(paragraphs.get(i))).update();
        }
        // L'ancienne version reste disponible : seule la version courante change.
        jdbc.sql("update chapters set current_version_id = :v, analysis_status = 'ANALYSE_EN_ATTENTE', candidates_count = 0, ambiguous_count = 0, updated_at = now() where id = :c")
                .param("v", versionId).param("c", chapterId).update();
        if (newVersion) {
            jdbc.sql("update chapters set title = coalesce(:t, title), narrative_label = coalesce(:nl, narrative_label), narrative_sort_key = coalesce(:nk, narrative_sort_key) where id = :c")
                    .param("t", r.title()).param("nl", r.narrativeLabel()).param("nk", r.narrativeSortKey()).param("c", chapterId).update();
        }

        UUID seriesId = jdbc.sql("select series_id from books where id = :b").param("b", bookId).query(UUID.class).optional().orElse(null);
        outbox.add("ChapterVersionCreated", w, Map.of(
                "chapterId", chapterId, "versionId", versionId, "bookId", bookId,
                "seriesId", seriesId == null ? "" : seriesId.toString(), "title", r.title(),
                "blocks", blocks));
        return new ImportResult(chapterId, versionId, versionNumber, blocks.size(), words, "ANALYSE_EN_ATTENTE");
    }

    @GetMapping("/chapters/{id}")
    public ChapterDetail chapter(@PathVariable UUID id) {
        UUID w = WorkspaceContext.require().workspaceId();
        var c = jdbc.sql("""
                select c.id, c.book_id, c.part_id, c.display_number, c.title, c.narrative_label, c.narrative_sort_key, c.pov_character_id,
                       c.summary, c.analysis_status, c.candidates_count, c.ambiguous_count, c.current_version_id, c.position,
                       coalesce(v.version_number,0) as version_number
                from chapters c left join chapter_versions v on v.id = c.current_version_id
                where c.id = :i and c.workspace_id = :w and c.deleted_at is null
                """).param("i", id).param("w", w).query().listOfRows();
        if (c.isEmpty()) throw ApiException.notFound("Chapitre");
        var r = c.get(0);
        UUID vid = (UUID) r.get("current_version_id");
        List<Block> blocks = vid == null ? List.of()
                : jdbc.sql("select id, position, text from chapter_blocks where version_id = :v order by position").param("v", vid).query(Block.class).list();
        UUID bookId = (UUID) r.get("book_id");
        int pos = (Integer) r.get("position");
        UUID prev = jdbc.sql("select id from chapters where book_id = :b and deleted_at is null and position < :p order by position desc limit 1")
                .param("b", bookId).param("p", pos).query(UUID.class).optional().orElse(null);
        UUID next = jdbc.sql("select id from chapters where book_id = :b and deleted_at is null and position > :p order by position limit 1")
                .param("b", bookId).param("p", pos).query(UUID.class).optional().orElse(null);
        return new ChapterDetail(id, bookId, (UUID) r.get("part_id"), (String) r.get("display_number"), (String) r.get("title"),
                (String) r.get("narrative_label"), (Integer) r.get("narrative_sort_key"), (UUID) r.get("pov_character_id"),
                (String) r.get("summary"), (String) r.get("analysis_status"), (Integer) r.get("candidates_count"),
                (Integer) r.get("ambiguous_count"), vid, (Integer) r.get("version_number"), blocks, prev, next);
    }

    @GetMapping("/chapters/{id}/versions")
    public List<VersionView> versions(@PathVariable UUID id) {
        chapter(id);
        return jdbc.sql("select id, version_number, word_count, sha256, original_filename, created_at from chapter_versions where chapter_id = :c order by version_number desc")
                .param("c", id).query(VersionView.class).list();
    }

    record ManuscriptChapter(UUID id, String displayNumber, String title, UUID partId, List<Block> blocks) {}

    /** Livre assemblé automatiquement : parties, puis chapitres, dans l'ordre. */
    @GetMapping("/books/{id}/manuscript")
    public List<ManuscriptChapter> manuscript(@PathVariable UUID id) {
        UUID w = WorkspaceContext.require().workspaceId();
        var chapters = jdbc.sql("""
                select c.id, c.display_number, c.title, c.part_id, c.current_version_id from chapters c
                left join parts p on p.id = c.part_id
                where c.book_id = :b and c.workspace_id = :w and c.deleted_at is null order by coalesce(p.position,0), c.position
                """).param("b", id).param("w", w).query().listOfRows();
        List<ManuscriptChapter> out = new ArrayList<>();
        for (var c : chapters) {
            UUID vid = (UUID) c.get("current_version_id");
            List<Block> blocks = vid == null ? List.of()
                    : jdbc.sql("select id, position, text from chapter_blocks where version_id = :v order by position").param("v", vid).query(Block.class).list();
            out.add(new ManuscriptChapter((UUID) c.get("id"), (String) c.get("display_number"), (String) c.get("title"), (UUID) c.get("part_id"), blocks));
        }
        return out;
    }

    /** Paragraphes séparés par une ligne vide ; à défaut, une ligne = un bloc. */
    static List<String> split(String text) {
        String t = text.replace("\r\n", "\n").replace('\r', '\n').strip();
        String[] parts = t.split("\\n\\s*\\n");
        if (parts.length == 1) parts = t.split("\\n");
        List<String> out = new ArrayList<>();
        for (String p : parts) {
            String s = p.strip();
            if (!s.isEmpty()) out.add(s);
        }
        return out;
    }

    static String sha256(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
