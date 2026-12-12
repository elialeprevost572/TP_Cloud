package lum.catalog;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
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
import org.springframework.web.bind.annotation.PutMapping;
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
    /** universeIds : univers choisis ; universeMode NONE = « n'appartient à aucun univers » ; sans choix (AUTO) l'appartenance se déduit. */
    record SeriesReq(List<UUID> universeIds, String universeMode, @NotBlank @Size(max = 200) String title, String description, String genre, String synopsis) {}
    record SeriesRow(UUID id, String universeMode, String title, String description, String genre, String synopsis, String writingStatus) {}
    record Series(UUID id, List<UUID> universeIds, String universeMode, List<UUID> effectiveUniverseIds, String title, String description, String genre,
                  String synopsis, String writingStatus) {}
    record BookReq(List<UUID> universeIds, String universeMode, UUID seriesId, @NotBlank @Size(max = 200) String title, String subtitle,
                   Integer volumeNumber, String synopsis) {}
    record BookRow(UUID id, String universeMode, UUID seriesId, String title, String subtitle, Integer volumeNumber,
                   String synopsis, String writingStatus, int readingOrder, long chapterCount, long partCount, long wordCount) {}
    record Book(UUID id, List<UUID> universeIds, String universeMode, List<UUID> effectiveUniverseIds, UUID seriesId, String title, String subtitle,
                Integer volumeNumber, String synopsis, String writingStatus, int readingOrder, long chapterCount, long partCount, long wordCount) {}
    record PartReq(UUID parentPartId, Integer number, @NotBlank String title, String description) {}
    record Part(UUID id, UUID bookId, UUID parentPartId, Integer number, String title, String description, int position) {}
    record ChapterSummary(UUID id, UUID bookId, UUID partId, String displayNumber, String title, int position,
                          String narrativeLabel, Integer narrativeSortKey, String analysisStatus, int candidatesCount,
                          int ambiguousCount, String writingStatus, int wordCount, int versionNumber) {}

    private final JdbcClient jdbc;

    private final UniverseResolver resolver;
    public LibraryController(JdbcClient jdbc, UniverseResolver resolver) { this.jdbc = jdbc; this.resolver = resolver; }

    record OrderReq(List<UUID> ids) {}

    // Champs modifiables (clé JSON → colonne). Un champ absent n'est pas touché ; un champ à null remet la colonne à NULL.
    private static final Map<String, Col> UNIVERSE_COLS = Map.of(
            "name", Col.requiredText("name"), "description", Col.text("description"), "genre", Col.text("genre"));
    private static final Map<String, Col> SERIES_COLS = Map.of(
            "title", Col.requiredText("title"), "description", Col.text("description"), "genre", Col.text("genre"),
            "synopsis", Col.text("synopsis"), "writingStatus", Col.requiredText("writing_status"));
    private static final Map<String, Col> BOOK_COLS = Map.of(
            "title", Col.requiredText("title"), "subtitle", Col.text("subtitle"), "synopsis", Col.text("synopsis"),
            "volumeNumber", Col.integer("volume_number"), "readingOrder", Col.requiredInteger("reading_order"),
            "writingStatus", Col.requiredText("writing_status"), "seriesId", Col.uuid("series_id"));
    private static final Map<String, Col> PART_COLS = Map.of(
            "title", Col.requiredText("title"), "description", Col.text("description"), "number", Col.integer("number"),
            "position", Col.requiredInteger("position"), "parentPartId", Col.uuid("parent_part_id"));
    private static final Map<String, Col> CHAPTER_COLS = Map.of(
            "title", Col.requiredText("title"), "displayNumber", Col.text("display_number"), "narrativeLabel", Col.text("narrative_label"),
            "narrativeSortKey", Col.integer("narrative_sort_key"), "povCharacterId", Col.uuid("pov_character_id"),
            "summary", Col.text("summary"), "position", Col.requiredInteger("position"), "partId", Col.uuid("part_id"),
            "writingStatus", Col.requiredText("writing_status"));

    private long count(String sql, Object... named) {
        var spec = jdbc.sql(sql);
        for (int i = 0; i < named.length; i += 2) spec.param((String) named[i], named[i + 1]);
        return spec.query(Long.class).single();
    }

    /** Suppression logique : la ligne reste en base (historique), elle disparaît de l'interface. */
    private void softDelete(String table, UUID id, UUID workspace, String what) {
        if (jdbc.sql("update " + table + " set deleted_at = now() where id = :i and workspace_id = :w and deleted_at is null")
                .param("i", id).param("w", workspace).update() == 0) throw ApiException.notFound(what);
    }

    private static ApiException conflict(String message) { return new ApiException(HttpStatus.CONFLICT, message); }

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

    @PatchMapping("/universes/{id}")
    public Universe patchUniverse(@PathVariable UUID id, @RequestBody Map<String, Object> body) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        var values = Patches.parse(body, UNIVERSE_COLS);
        if (!Patches.apply(jdbc, "universes", true, id, w, values, UNIVERSE_COLS)) throw ApiException.notFound("Univers");
        return universe(id);
    }

    @DeleteMapping("/universes/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void deleteUniverse(@PathVariable UUID id) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        universe(id);
        long series = count("select count(*) from series_universes su join series s on s.id = su.series_id where su.universe_id = :i and s.deleted_at is null", "i", id);
        long books = count("select count(*) from book_universes bu join books b on b.id = bu.book_id where bu.universe_id = :i and b.deleted_at is null", "i", id);
        if (series + books > 0)
            throw conflict("Cet univers contient " + series + " série(s) et " + books + " livre(s) : supprimez-les ou déplacez-les d'abord.");
        softDelete("universes", id, w, "Univers");
    }

    // ---- Univers d'une série ou d'un livre

    private List<UUID> universeIds(Object raw) {
        if (raw == null) return List.of();
        if (!(raw instanceof List<?> list)) throw ApiException.badRequest("universeIds doit être une liste d'identifiants");
        List<UUID> out = new java.util.ArrayList<>();
        for (Object o : list) {
            try { out.add(UUID.fromString(o.toString())); } catch (IllegalArgumentException e) { throw ApiException.badRequest("Identifiant d'univers invalide : " + o); }
        }
        return out.stream().distinct().toList();
    }

    private String universeMode(Object raw) {
        if (raw == null) return "AUTO";
        String m = raw.toString();
        if (!m.equals("AUTO") && !m.equals("NONE")) throw ApiException.badRequest("universeMode : AUTO ou NONE");
        return m;
    }

    /** Enregistre les univers choisis. Une liste vide avec NONE = aucun univers ; vide avec AUTO = déduction. */
    private void saveUniverses(String linkTable, String idColumn, String table, UUID id, UUID w, List<UUID> ids, String mode) {
        for (UUID u : ids) universe(u);
        jdbc.sql("delete from " + linkTable + " where " + idColumn + " = :i").param("i", id).update();
        for (UUID u : ids) jdbc.sql("insert into " + linkTable + "(" + idColumn + ", universe_id) values (:i,:u)").param("i", id).param("u", u).update();
        jdbc.sql("update " + table + " set universe_mode = :m where id = :i and workspace_id = :w").param("m", ids.isEmpty() ? mode : "AUTO").param("i", id).param("w", w).update();
    }

    private List<Series> decorateSeries(UUID w, List<SeriesRow> rows) {
        var links = resolver.load(w);
        return rows.stream().map((r) -> new Series(r.id(), links.explicitSeries(r.id()), r.universeMode(), links.effectiveSeries(r.id()), r.title(), r.description(),
                r.genre(), r.synopsis(), r.writingStatus())).toList();
    }

    private List<Book> decorateBooks(UUID w, List<BookRow> rows) {
        var links = resolver.load(w);
        return rows.stream().map((r) -> new Book(r.id(), links.explicitBook(r.id()), r.universeMode(), links.effectiveBook(r.id()), r.seriesId(), r.title(), r.subtitle(),
                r.volumeNumber(), r.synopsis(), r.writingStatus(), r.readingOrder(), r.chapterCount(), r.partCount(), r.wordCount())).toList();
    }

    // ---- Séries

    private static final String SERIES_SELECT = "select id, universe_mode, title, description, genre, synopsis, writing_status from series";

    @GetMapping("/series")
    public List<Series> seriesList(@RequestParam(required = false) UUID universeId) {
        UUID w = WorkspaceContext.require().workspaceId();
        var rows = jdbc.sql(SERIES_SELECT + " where workspace_id = :w and deleted_at is null order by title").param("w", w).query(SeriesRow.class).list();
        var all = decorateSeries(w, rows);
        return universeId == null ? all : all.stream().filter((s) -> s.effectiveUniverseIds().contains(universeId)).toList();
    }

    @PostMapping("/series")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Series createSeries(@Valid @RequestBody SeriesReq r) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        UUID id = UUID.randomUUID();
        jdbc.sql("insert into series(id, workspace_id, title, description, genre, synopsis) values (:i,:w,:t,:d,:g,:s)")
                .param("i", id).param("w", w).param("t", r.title()).param("d", r.description())
                .param("g", r.genre()).param("s", r.synopsis()).update();
        saveUniverses("series_universes", "series_id", "series", id, w, r.universeIds() == null ? List.of() : r.universeIds().stream().distinct().toList(), universeMode(r.universeMode()));
        return series(id);
    }

    @GetMapping("/series/{id}")
    public Series series(@PathVariable UUID id) {
        UUID w = WorkspaceContext.require().workspaceId();
        var row = jdbc.sql(SERIES_SELECT + " where id = :i and workspace_id = :w and deleted_at is null")
                .param("i", id).param("w", w).query(SeriesRow.class).optional().orElseThrow(() -> ApiException.notFound("Série"));
        return decorateSeries(w, List.of(row)).get(0);
    }

    @PatchMapping("/series/{id}")
    @Transactional
    public Series patchSeries(@PathVariable UUID id, @RequestBody Map<String, Object> body) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        Map<String, Object> rest = new java.util.LinkedHashMap<>(body);
        Object ids = rest.remove("universeIds");
        Object mode = rest.remove("universeMode");
        var values = Patches.parse(rest, SERIES_COLS);
        Patches.checkWritingStatus(values);
        if (!Patches.apply(jdbc, "series", true, id, w, values, SERIES_COLS)) throw ApiException.notFound("Série");
        if (body.containsKey("universeIds") || body.containsKey("universeMode")) {
            Series current = series(id);
            List<UUID> chosen = body.containsKey("universeIds") ? universeIds(ids) : current.universeIds();
            saveUniverses("series_universes", "series_id", "series", id, w, chosen, body.containsKey("universeMode") ? universeMode(mode) : current.universeMode());
        }
        return series(id);
    }

    @DeleteMapping("/series/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void deleteSeries(@PathVariable UUID id) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        series(id);
        long books = count("select count(*) from books where series_id = :i and deleted_at is null", "i", id);
        if (books > 0) throw conflict("Cette série contient " + books + " livre(s) : supprimez-les ou sortez-les de la série d'abord.");
        softDelete("series", id, w, "Série");
    }

    @GetMapping("/series/{id}/books")
    public List<Book> seriesBooks(@PathVariable UUID id) {
        series(id);
        return books(id, null);
    }

    // ---- Livres

    private static final String BOOK_SELECT = """
            select b.id, b.universe_mode, b.series_id, b.title, b.subtitle, b.volume_number, b.synopsis, b.writing_status, b.reading_order,
              (select count(*) from chapters c where c.book_id = b.id and c.deleted_at is null) as chapter_count,
              (select count(*) from parts p where p.book_id = b.id and p.deleted_at is null) as part_count,
              (select coalesce(sum(v.word_count),0) from chapters c join chapter_versions v on v.id = c.current_version_id
                 where c.book_id = b.id and c.deleted_at is null) as word_count
            from books b
            """;

    @GetMapping("/books")
    public List<Book> books(@RequestParam(required = false) UUID seriesId, @RequestParam(required = false) UUID universeId) {
        UUID w = WorkspaceContext.require().workspaceId();
        var rows = jdbc.sql(BOOK_SELECT + " where b.workspace_id = :w and b.deleted_at is null and (cast(:s as uuid) is null or b.series_id = :s) order by b.reading_order, b.volume_number nulls last, b.title")
                .param("w", w).param("s", seriesId).query(BookRow.class).list();
        var all = decorateBooks(w, rows);
        return universeId == null ? all : all.stream().filter((b) -> b.effectiveUniverseIds().contains(universeId)).toList();
    }

    @PostMapping("/books")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Book createBook(@Valid @RequestBody BookReq r) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        if (r.seriesId() != null) series(r.seriesId());
        UUID id = UUID.randomUUID();
        jdbc.sql("insert into books(id, workspace_id, series_id, title, subtitle, volume_number, synopsis, reading_order) values (:i,:w,:s,:t,:st,:v,:sy,coalesce(:v,0))")
                .param("i", id).param("w", w).param("s", r.seriesId()).param("t", r.title())
                .param("st", r.subtitle()).param("v", r.volumeNumber()).param("sy", r.synopsis()).update();
        saveUniverses("book_universes", "book_id", "books", id, w, r.universeIds() == null ? List.of() : r.universeIds().stream().distinct().toList(), universeMode(r.universeMode()));
        return book(id);
    }

    @GetMapping("/books/{id}")
    public Book book(@PathVariable UUID id) {
        UUID w = WorkspaceContext.require().workspaceId();
        var row = jdbc.sql(BOOK_SELECT + " where b.id = :i and b.workspace_id = :w and b.deleted_at is null")
                .param("i", id).param("w", w).query(BookRow.class).optional().orElseThrow(() -> ApiException.notFound("Livre"));
        return decorateBooks(w, List.of(row)).get(0);
    }

    @PatchMapping("/books/{id}")
    @Transactional
    public Book patchBook(@PathVariable UUID id, @RequestBody Map<String, Object> body) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        Map<String, Object> rest = new java.util.LinkedHashMap<>(body);
        Object ids = rest.remove("universeIds");
        Object mode = rest.remove("universeMode");
        var values = Patches.parse(rest, BOOK_COLS);
        Patches.checkWritingStatus(values);
        if (values.get("seriesId") != null) series((UUID) values.get("seriesId"));
        if (!Patches.apply(jdbc, "books", true, id, w, values, BOOK_COLS)) throw ApiException.notFound("Livre");
        if (body.containsKey("universeIds") || body.containsKey("universeMode")) {
            Book current = book(id);
            List<UUID> chosen = body.containsKey("universeIds") ? universeIds(ids) : current.universeIds();
            saveUniverses("book_universes", "book_id", "books", id, w, chosen, body.containsKey("universeMode") ? universeMode(mode) : current.universeMode());
        }
        return book(id);
    }

    /** Sans cascade, refuse de supprimer un livre qui contient des parties ou des chapitres. */
    @DeleteMapping("/books/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void deleteBook(@PathVariable UUID id, @RequestParam(defaultValue = "false") boolean cascade) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        book(id);
        long chapters = count("select count(*) from chapters where book_id = :i and deleted_at is null", "i", id);
        long parts = count("select count(*) from parts where book_id = :i and deleted_at is null", "i", id);
        if (!cascade && chapters + parts > 0)
            throw conflict("Ce livre contient " + parts + " partie(s) et " + chapters + " chapitre(s).");
        jdbc.sql("update chapters set deleted_at = now() where book_id = :i and deleted_at is null").param("i", id).update();
        jdbc.sql("update parts set deleted_at = now() where book_id = :i and deleted_at is null").param("i", id).update();
        softDelete("books", id, w, "Livre");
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

    private Part part(UUID bookId, UUID partId) {
        return jdbc.sql("select id, book_id, parent_part_id, number, title, description, position from parts where id = :p and book_id = :b and deleted_at is null")
                .param("p", partId).param("b", bookId).query(Part.class).optional().orElseThrow(() -> ApiException.notFound("Partie"));
    }

    @PatchMapping("/books/{id}/parts/{partId}")
    @Transactional
    public Part patchPart(@PathVariable UUID id, @PathVariable UUID partId, @RequestBody Map<String, Object> body) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        book(id);
        part(id, partId);
        var values = Patches.parse(body, PART_COLS);
        UUID parent = (UUID) values.get("parentPartId");
        if (parent != null) {
            part(id, parent);
            // Une partie ne peut pas devenir sa propre sous-partie, directement ou par un ancêtre.
            for (UUID cur = parent; cur != null; ) {
                if (cur.equals(partId)) throw ApiException.badRequest("Une partie ne peut pas être placée dans l'une de ses sous-parties");
                cur = jdbc.sql("select parent_part_id from parts where id = :i").param("i", cur).query(UUID.class).optional().orElse(null);
            }
        }
        if (!Patches.apply(jdbc, "parts", false, partId, w, values, PART_COLS)) throw ApiException.notFound("Partie");
        return part(id, partId);
    }

    /** Les chapitres de la partie passent « sans partie » et ses sous-parties remontent d'un niveau : rien n'est perdu. */
    @DeleteMapping("/books/{id}/parts/{partId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void deletePart(@PathVariable UUID id, @PathVariable UUID partId) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        book(id);
        Part p = part(id, partId);
        jdbc.sql("update chapters set part_id = null where part_id = :p").param("p", partId).update();
        jdbc.sql("update parts set parent_part_id = :pp where parent_part_id = :p").param("pp", p.parentPartId()).param("p", partId).update();
        softDelete("parts", partId, w, "Partie");
    }

    /** Réordonne toutes les parties du livre : la liste doit contenir exactement les parties actuelles. Les identifiants ne changent pas. */
    @PutMapping("/books/{id}/parts/order")
    @Transactional
    public List<Part> orderParts(@PathVariable UUID id, @RequestBody OrderReq r) {
        WorkspaceContext.requireWrite();
        book(id);
        reorder("parts", id, r.ids());
        return parts(id);
    }

    @PutMapping("/books/{id}/chapters/order")
    @Transactional
    public List<ChapterSummary> orderChapters(@PathVariable UUID id, @RequestBody OrderReq r) {
        WorkspaceContext.requireWrite();
        book(id);
        reorder("chapters", id, r.ids());
        return chapters(id);
    }

    private void reorder(String table, UUID bookId, List<UUID> ids) {
        Set<UUID> current = new HashSet<>(jdbc.sql("select id from " + table + " where book_id = :b and deleted_at is null")
                .param("b", bookId).query(UUID.class).list());
        if (ids == null || ids.size() != current.size() || !current.equals(new HashSet<>(ids)))
            throw ApiException.badRequest("La liste doit contenir exactement les éléments actuels du livre, sans doublon");
        for (int i = 0; i < ids.size(); i++)
            jdbc.sql("update " + table + " set position = :p where id = :i").param("p", i + 1).param("i", ids.get(i)).update();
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

    /** Renommer, déplacer ou renuméroter un chapitre ne change jamais son identifiant. */
    @PatchMapping("/chapters/{id}")
    @Transactional
    public ChapterSummary patchChapter(@PathVariable UUID id, @RequestBody Map<String, Object> body) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        var values = Patches.parse(body, CHAPTER_COLS);
        Patches.checkWritingStatus(values);
        UUID bookId = jdbc.sql("select book_id from chapters where id = :i and workspace_id = :w and deleted_at is null")
                .param("i", id).param("w", w).query(UUID.class).optional().orElseThrow(() -> ApiException.notFound("Chapitre"));
        if (values.get("partId") != null) part(bookId, (UUID) values.get("partId"));
        if (!Patches.apply(jdbc, "chapters", true, id, w, values, CHAPTER_COLS)) throw ApiException.notFound("Chapitre");
        return jdbc.sql(CHAPTER_SELECT + " where c.id = :i").param("i", id).query(ChapterSummary.class).single();
    }

    /** Suppression logique : les versions restent en base. */
    @DeleteMapping("/chapters/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteChapter(@PathVariable UUID id) {
        softDelete("chapters", id, WorkspaceContext.requireWrite().workspaceId(), "Chapitre");
    }

    record SearchHit(UUID chapterId, UUID bookId, String chapterTitle, int blockPosition, String excerpt) {}

    /** Recherche plein texte (PostgreSQL FTS) dans les versions courantes des manuscrits. */
    @GetMapping("/search/manuscripts")
    public List<SearchHit> search(@RequestParam String q, @RequestParam(required = false) UUID seriesId, @RequestParam(required = false) UUID bookId,
                                  @RequestParam(required = false) UUID partId, @RequestParam(required = false) UUID chapterId) {
        UUID w = WorkspaceContext.require().workspaceId();
        return jdbc.sql("""
                select c.id as chapter_id, c.book_id, c.title as chapter_title, b.position as block_position,
                       ts_headline('french', b.text, plainto_tsquery('french', :q), 'MaxWords=30,MinWords=10') as excerpt
                from chapter_blocks b join chapters c on c.current_version_id = b.version_id
                where c.workspace_id = :w and c.deleted_at is null
                  and (cast(:s as uuid) is null or c.book_id in (select id from books where series_id = :s))
                  and (cast(:bk as uuid) is null or c.book_id = :bk)
                  and (cast(:pt as uuid) is null or c.part_id = :pt or c.part_id in (select id from parts where parent_part_id = :pt))
                  and (cast(:ch as uuid) is null or c.id = :ch)
                  and to_tsvector('french', b.text) @@ plainto_tsquery('french', :q)
                order by c.book_id, c.position, b.position limit 100
                """).param("q", q).param("w", w).param("s", seriesId).param("bk", bookId).param("pt", partId).param("ch", chapterId).query(SearchHit.class).list();
    }

}
