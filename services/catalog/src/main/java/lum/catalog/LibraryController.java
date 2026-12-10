package lum.catalog;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import lum.common.ApiException;
import lum.common.WorkspaceContext;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Bibliothèque : univers, séries, livres, parties. Toutes les requêtes sont filtrées par espace de travail. */
@RestController
@RequestMapping("/api/catalog")
public class LibraryController {

    record UniverseReq(@NotBlank @Size(max = 200) String name, String description, String genre) {}
    record Universe(UUID id, String name, String description, String genre, String status) {}
    record SeriesReq(UUID universeId, @NotBlank @Size(max = 200) String title, String description, String genre, String synopsis) {}
    record Series(UUID id, UUID universeId, String title, String description, String genre, String synopsis, String writingStatus) {}
    record BookReq(UUID universeId, UUID seriesId, @NotBlank @Size(max = 200) String title, String subtitle,
                   Integer volumeNumber, String synopsis) {}
    record Book(UUID id, UUID universeId, UUID seriesId, String title, String subtitle, Integer volumeNumber,
                String synopsis, String writingStatus, int readingOrder, long chapterCount, long partCount, long wordCount) {}
    record PartReq(UUID parentPartId, Integer number, @NotBlank String title, String description) {}
    record Part(UUID id, UUID bookId, UUID parentPartId, Integer number, String title, String description, int position) {}
    record ChapterSummary(UUID id, UUID bookId, UUID partId, String displayNumber, String title, int position,
                          String narrativeLabel, Integer narrativeSortKey, String analysisStatus, int candidatesCount,
                          int ambiguousCount, String writingStatus, int wordCount, int versionNumber) {}

    private final JdbcClient jdbc;

    public LibraryController(JdbcClient jdbc) { this.jdbc = jdbc; }

    // ---- Univers
    @GetMapping("/universes")
    public List<Universe> universes() {
        UUID w = WorkspaceContext.require().workspaceId();
        return jdbc.sql("select id, name, description, genre, status from universes where workspace_id = :w and deleted_at is null order by name")
                .param("w", w).query(Universe.class).list();
    }

    @PostMapping("/universes")
    @ResponseStatus(HttpStatus.CREATED)
    public Universe createUniverse(@Valid @RequestBody UniverseReq r) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        UUID id = UUID.randomUUID();
        jdbc.sql("insert into universes(id, workspace_id, name, description, genre) values (:i,:w,:n,:d,:g)")
                .param("i", id).param("w", w).param("n", r.name()).param("d", r.description()).param("g", r.genre()).update();
        return new Universe(id, r.name(), r.description(), r.genre(), "ACTIF");
    }

    @GetMapping("/universes/{id}")
    public Universe universe(@PathVariable UUID id) {
        UUID w = WorkspaceContext.require().workspaceId();
        return jdbc.sql("select id, name, description, genre, status from universes where id = :i and workspace_id = :w and deleted_at is null")
                .param("i", id).param("w", w).query(Universe.class).optional().orElseThrow(() -> ApiException.notFound("Univers"));
    }

    // ---- Séries
    @GetMapping("/series")
    public List<Series> seriesList(@RequestParam(required = false) UUID universeId) {
        UUID w = WorkspaceContext.require().workspaceId();
        return jdbc.sql("""
                select id, universe_id, title, description, genre, synopsis, writing_status from series
                where workspace_id = :w and deleted_at is null and (cast(:u as uuid) is null or universe_id = :u) order by title
                """).param("w", w).param("u", universeId).query(Series.class).list();
    }

    @PostMapping("/series")
    @ResponseStatus(HttpStatus.CREATED)
    public Series createSeries(@Valid @RequestBody SeriesReq r) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        if (r.universeId() != null) universe(r.universeId());
        UUID id = UUID.randomUUID();
        jdbc.sql("insert into series(id, workspace_id, universe_id, title, description, genre, synopsis) values (:i,:w,:u,:t,:d,:g,:s)")
                .param("i", id).param("w", w).param("u", r.universeId()).param("t", r.title()).param("d", r.description())
                .param("g", r.genre()).param("s", r.synopsis()).update();
        return new Series(id, r.universeId(), r.title(), r.description(), r.genre(), r.synopsis(), "BROUILLON");
    }

    @GetMapping("/series/{id}")
    public Series series(@PathVariable UUID id) {
        UUID w = WorkspaceContext.require().workspaceId();
        return jdbc.sql("select id, universe_id, title, description, genre, synopsis, writing_status from series where id = :i and workspace_id = :w and deleted_at is null")
                .param("i", id).param("w", w).query(Series.class).optional().orElseThrow(() -> ApiException.notFound("Série"));
    }

    @GetMapping("/series/{id}/books")
    public List<Book> seriesBooks(@PathVariable UUID id) {
        series(id);
        return books(id);
    }

    // ---- Livres
    private static final String BOOK_SELECT = """
            select b.id, b.universe_id, b.series_id, b.title, b.subtitle, b.volume_number, b.synopsis, b.writing_status, b.reading_order,
              (select count(*) from chapters c where c.book_id = b.id and c.deleted_at is null) as chapter_count,
              (select count(*) from parts p where p.book_id = b.id and p.deleted_at is null) as part_count,
              (select coalesce(sum(v.word_count),0) from chapters c join chapter_versions v on v.id = c.current_version_id
                 where c.book_id = b.id and c.deleted_at is null) as word_count
            from books b
            """;

    @GetMapping("/books")
    public List<Book> books(@RequestParam(required = false) UUID seriesId) {
        UUID w = WorkspaceContext.require().workspaceId();
        return jdbc.sql(BOOK_SELECT + " where b.workspace_id = :w and b.deleted_at is null and (cast(:s as uuid) is null or b.series_id = :s) order by b.reading_order, b.volume_number nulls last, b.title")
                .param("w", w).param("s", seriesId).query(Book.class).list();
    }

    @PostMapping("/books")
    @ResponseStatus(HttpStatus.CREATED)
    public Book createBook(@Valid @RequestBody BookReq r) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        UUID universeId = r.universeId();
        if (r.seriesId() != null) {
            Series s = series(r.seriesId());
            if (universeId == null) universeId = s.universeId();
        }
        if (universeId != null) universe(universeId);
        UUID id = UUID.randomUUID();
        jdbc.sql("insert into books(id, workspace_id, universe_id, series_id, title, subtitle, volume_number, synopsis, reading_order) values (:i,:w,:u,:s,:t,:st,:v,:sy,coalesce(:v,0))")
                .param("i", id).param("w", w).param("u", universeId).param("s", r.seriesId()).param("t", r.title())
                .param("st", r.subtitle()).param("v", r.volumeNumber()).param("sy", r.synopsis()).update();
        return book(id);
    }

    @GetMapping("/books/{id}")
    public Book book(@PathVariable UUID id) {
        UUID w = WorkspaceContext.require().workspaceId();
        return jdbc.sql(BOOK_SELECT + " where b.id = :i and b.workspace_id = :w and b.deleted_at is null")
                .param("i", id).param("w", w).query(Book.class).optional().orElseThrow(() -> ApiException.notFound("Livre"));
    }

    // ---- Parties
    @GetMapping("/books/{id}/parts")
    public List<Part> parts(@PathVariable UUID id) {
        book(id);
        return jdbc.sql("select id, book_id, parent_part_id, number, title, description, position from parts where book_id = :b and deleted_at is null order by position, number")
                .param("b", id).query(Part.class).list();
    }

    @PostMapping("/books/{id}/parts")
    @ResponseStatus(HttpStatus.CREATED)
    public Part createPart(@PathVariable UUID id, @Valid @RequestBody PartReq r) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        book(id);
        UUID pid = UUID.randomUUID();
        int pos = jdbc.sql("select coalesce(max(position),0)+1 from parts where book_id = :b").param("b", id).query(Integer.class).single();
        jdbc.sql("insert into parts(id, workspace_id, book_id, parent_part_id, number, title, description, position) values (:i,:w,:b,:pp,:n,:t,:d,:pos)")
                .param("i", pid).param("w", w).param("b", id).param("pp", r.parentPartId()).param("n", r.number())
                .param("t", r.title()).param("d", r.description()).param("pos", pos).update();
        return new Part(pid, id, r.parentPartId(), r.number(), r.title(), r.description(), pos);
    }

    // ---- Chapitres (liste, édition des métadonnées)
    @GetMapping("/books/{id}/chapters")
    public List<ChapterSummary> chapters(@PathVariable UUID id) {
        book(id);
        return jdbc.sql(CHAPTER_SELECT + " where c.book_id = :b and c.deleted_at is null order by coalesce(p.position, 0), c.position")
                .param("b", id).query(ChapterSummary.class).list();
    }

    static final String CHAPTER_SELECT = """
            select c.id, c.book_id, c.part_id, c.display_number, c.title, c.position, c.narrative_label, c.narrative_sort_key,
                   c.analysis_status, c.candidates_count, c.ambiguous_count, c.writing_status,
                   coalesce(v.word_count, 0) as word_count, coalesce(v.version_number, 0) as version_number
            from chapters c left join parts p on p.id = c.part_id left join chapter_versions v on v.id = c.current_version_id
            """;

    record ChapterPatch(String title, String displayNumber, String narrativeLabel, Integer narrativeSortKey,
                        UUID povCharacterId, String summary, Integer position) {}

    /** Renommer, déplacer ou renuméroter un chapitre ne change jamais son identifiant. */
    @PatchMapping("/chapters/{id}")
    public ChapterSummary patchChapter(@PathVariable UUID id, @RequestBody ChapterPatch p) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        int n = jdbc.sql("""
                update chapters set title = coalesce(:t, title), display_number = coalesce(:d, display_number),
                  narrative_label = coalesce(:nl, narrative_label), narrative_sort_key = coalesce(:nk, narrative_sort_key),
                  pov_character_id = coalesce(:pov, pov_character_id), summary = coalesce(:s, summary),
                  position = coalesce(:pos, position), updated_at = now()
                where id = :i and workspace_id = :w and deleted_at is null
                """).param("t", p.title()).param("d", p.displayNumber()).param("nl", p.narrativeLabel())
                .param("nk", p.narrativeSortKey()).param("pov", p.povCharacterId()).param("s", p.summary())
                .param("pos", p.position()).param("i", id).param("w", w).update();
        if (n == 0) throw ApiException.notFound("Chapitre");
        return jdbc.sql(CHAPTER_SELECT + " where c.id = :i").param("i", id).query(ChapterSummary.class).single();
    }

    record SearchHit(UUID chapterId, UUID bookId, String chapterTitle, int blockPosition, String excerpt) {}

    /** Recherche plein texte (PostgreSQL FTS) dans les versions courantes des manuscrits. */
    @GetMapping("/search/manuscripts")
    public List<SearchHit> search(@RequestParam String q) {
        UUID w = WorkspaceContext.require().workspaceId();
        return jdbc.sql("""
                select c.id as chapter_id, c.book_id, c.title as chapter_title, b.position as block_position,
                       ts_headline('french', b.text, plainto_tsquery('french', :q), 'MaxWords=30,MinWords=10') as excerpt
                from chapter_blocks b join chapters c on c.current_version_id = b.version_id
                where c.workspace_id = :w and c.deleted_at is null
                  and to_tsvector('french', b.text) @@ plainto_tsquery('french', :q)
                order by c.book_id, c.position, b.position limit 100
                """).param("q", q).param("w", w).query(SearchHit.class).list();
    }

}
