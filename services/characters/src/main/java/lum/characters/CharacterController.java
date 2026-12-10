package lum.characters;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lum.common.ApiException;
import lum.common.Text;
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

@RestController
@RequestMapping("/api/characters")
public class CharacterController {

    record CharacterSummary(UUID id, String displayName, String firstName, Integer birthYear, int importance, String description) {}
    record AliasView(UUID id, String value, String category, String source, boolean isActive) {}
    record BookLink(UUID bookId, UUID seriesId, String linkType) {}
    record CharacterDetail(UUID id, String displayName, String gender, String species, Integer birthYear, int importance,
                           String description, UUID originUniverseId, List<AliasGenerator.Name> names,
                           List<AliasView> aliases, List<BookLink> books) {}
    record CreateBody(String displayName, List<AliasGenerator.Name> names, List<AliasGenerator.Alias> aliases,
                      String gender, String species, Integer birthYear, Integer importance, String description, UUID originUniverseId) {}
    record PatchBody(String description, String gender, String species, Integer birthYear, Integer importance,
                     List<AliasGenerator.Name> names) {}
    record AliasBody(@NotBlank @Size(max = 200) String value, String category) {}
    record BookLinkBody(UUID bookId, UUID seriesId, String linkType) {}
    record AppearanceView(UUID id, UUID chapterId, UUID bookId, int importance, String description, int mentionCount,
                          String validationStatus, List<String> types) {}
    record AppearancePatch(Integer importance, String description, List<String> types) {}

    private static final String SUMMARY = """
            select c.id, c.display_name, coalesce((select value from character_names n where n.character_id = c.id and n.kind = 'PRENOM' order by position limit 1), c.display_name) as first_name,
                   c.birth_year, c.importance, c.description
            from characters c
            """;

    private final JdbcClient jdbc;
    private final CharacterService service;
    private final DictionaryPublisher dictionary;

    public CharacterController(JdbcClient jdbc, CharacterService service, DictionaryPublisher dictionary) {
        this.jdbc = jdbc;
        this.service = service;
        this.dictionary = dictionary;
    }

    @GetMapping
    public List<CharacterSummary> list(@RequestParam(required = false) String q, @RequestParam(required = false) UUID seriesId,
                                       @RequestParam(required = false) UUID bookId) {
        UUID w = WorkspaceContext.require().workspaceId();
        String nq = q == null || q.isBlank() ? null : "%" + Text.normalize(q) + "%";
        // Recherche insensible à la casse et aux accents : on compare aux noms et alias normalisés.
        return jdbc.sql(SUMMARY + """
                where c.workspace_id = :w and c.deleted_at is null
                  and (cast(:q as text) is null or c.normalized_name like :q
                       or exists (select 1 from character_aliases a where a.character_id = c.id and a.normalized_value like :q))
                  and (cast(:s as uuid) is null or exists (select 1 from character_books b where b.character_id = c.id and b.series_id = :s))
                  and (cast(:b as uuid) is null or exists (select 1 from character_books b where b.character_id = c.id and b.book_id = :b))
                order by first_name, c.display_name
                """).param("w", w).param("q", nq).param("s", seriesId).param("b", bookId).query(CharacterSummary.class).list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CharacterDetail create(@RequestBody CreateBody b) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        UUID id = service.create(w, new CharacterService.CreateRequest(b.displayName(), b.names(), b.aliases(), b.gender(),
                b.species(), b.birthYear(), b.importance(), b.description(), b.originUniverseId()), true);
        return get(id);
    }

    @GetMapping("/{id}")
    public CharacterDetail get(@PathVariable UUID id) {
        UUID w = WorkspaceContext.require().workspaceId();
        var c = jdbc.sql("select display_name, gender, species, birth_year, importance, description, origin_universe_id from characters where id = :i and workspace_id = :w and deleted_at is null")
                .param("i", id).param("w", w).query().listOfRows();
        if (c.isEmpty()) throw ApiException.notFound("Personnage");
        var r = c.get(0);
        return new CharacterDetail(id, (String) r.get("display_name"), (String) r.get("gender"), (String) r.get("species"),
                (Integer) r.get("birth_year"), (Integer) r.get("importance"), (String) r.get("description"),
                (UUID) r.get("origin_universe_id"), service.names(id),
                jdbc.sql("select id, value, category, source, is_active from character_aliases where character_id = :c order by value").param("c", id).query(AliasView.class).list(),
                jdbc.sql("select book_id, series_id, link_type from character_books where character_id = :c").param("c", id).query(BookLink.class).list());
    }

    @PatchMapping("/{id}")
    @Transactional
    public CharacterDetail patch(@PathVariable UUID id, @RequestBody PatchBody p) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        service.requireExists(w, id);
        jdbc.sql("""
                update characters set description = coalesce(:d, description), gender = coalesce(:g, gender),
                  species = coalesce(:s, species), birth_year = coalesce(:b, birth_year), importance = coalesce(:i, importance),
                  updated_at = now() where id = :id
                """).param("d", p.description()).param("g", p.gender()).param("s", p.species()).param("b", p.birthYear())
                .param("i", p.importance()).param("id", id).update();
        if (p.names() != null && !p.names().isEmpty()) {
            jdbc.sql("delete from character_names where character_id = :c").param("c", id).update();
            int[] pos = new int[3];
            for (var n : p.names()) {
                int k = List.of("PRENOM", "DEUXIEME_PRENOM", "NOM").indexOf(n.kind());
                if (k < 0) throw ApiException.badRequest("Type de nom invalide : " + n.kind());
                jdbc.sql("insert into character_names(id, character_id, kind, value, position) values (:i,:c,:k,:v,:p)")
                        .param("i", UUID.randomUUID()).param("c", id).param("k", n.kind()).param("v", n.value().strip()).param("p", ++pos[k]).update();
            }
            String display = AliasGenerator.displayName(p.names());
            jdbc.sql("update characters set display_name = :d, normalized_name = :n where id = :i")
                    .param("d", display).param("n", Text.normalize(display)).param("i", id).update();
            service.syncNameAliases(w, id, p.names(), display);
        }
        dictionary.publish(w, id);
        return get(id);
    }

    /** Suppression logique : l'identité et l'historique restent en base. */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void delete(@PathVariable UUID id) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        service.requireExists(w, id);
        jdbc.sql("update characters set deleted_at = now() where id = :i").param("i", id).update();
        dictionary.publish(w, id);
    }

    @PostMapping("/{id}/aliases")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public CharacterDetail addAlias(@PathVariable UUID id, @Valid @RequestBody AliasBody b) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        service.requireExists(w, id);
        service.addAlias(w, id, b.value(), b.category());
        dictionary.publish(w, id);
        return get(id);
    }

    @DeleteMapping("/{id}/aliases/{aliasId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void removeAlias(@PathVariable UUID id, @PathVariable UUID aliasId) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        service.requireExists(w, id);
        jdbc.sql("delete from character_aliases where id = :a and character_id = :c").param("a", aliasId).param("c", id).update();
        dictionary.publish(w, id);
    }

    /** Un personnage n'est jamais dupliqué : on le rattache à plusieurs livres. */
    @PostMapping("/{id}/books")
    @ResponseStatus(HttpStatus.CREATED)
    public CharacterDetail linkBook(@PathVariable UUID id, @RequestBody BookLinkBody b) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        service.requireExists(w, id);
        if (b.bookId() == null) throw ApiException.badRequest("bookId requis");
        String type = b.linkType() == null ? "MEMBER" : b.linkType();
        if (!type.equals("MEMBER") && !type.equals("MENTIONED")) throw ApiException.badRequest("linkType invalide");
        jdbc.sql("""
                insert into character_books(character_id, workspace_id, book_id, series_id, link_type) values (:c,:w,:b,:s,:t)
                on conflict (character_id, book_id) do update set link_type = excluded.link_type,
                  series_id = coalesce(excluded.series_id, character_books.series_id)
                """).param("c", id).param("w", w).param("b", b.bookId()).param("s", b.seriesId()).param("t", type).update();
        return get(id);
    }

    @GetMapping("/dictionary")
    public List<Map<String, Object>> dictionary() {
        UUID w = WorkspaceContext.require().workspaceId();
        return jdbc.sql("select id from characters where workspace_id = :w and deleted_at is null").param("w", w)
                .query(UUID.class).list().stream().map(id -> dictionary.snapshot(w, id)).toList();
    }

    // ---- Apparitions (narratif) : alimentées par la validation des mentions, ajustables par l'auteur
    @GetMapping("/{id}/appearances")
    public List<AppearanceView> appearances(@PathVariable UUID id) {
        UUID w = WorkspaceContext.require().workspaceId();
        service.requireExists(w, id);
        var rows = jdbc.sql("select id, chapter_id, book_id, importance, description, mention_count, validation_status from character_appearances where character_id = :c order by chapter_id")
                .param("c", id).query().listOfRows();
        return rows.stream().map(r -> new AppearanceView((UUID) r.get("id"), (UUID) r.get("chapter_id"), (UUID) r.get("book_id"),
                (Integer) r.get("importance"), (String) r.get("description"), (Integer) r.get("mention_count"),
                (String) r.get("validation_status"),
                jdbc.sql("select type_code from character_appearance_types where appearance_id = :a order by type_code").param("a", r.get("id")).query(String.class).list())).toList();
    }

    @PutMapping("/appearances/{appearanceId}")
    @Transactional
    public void updateAppearance(@PathVariable UUID appearanceId, @RequestBody AppearancePatch p) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        int n = jdbc.sql("update character_appearances set importance = coalesce(:i, importance), description = coalesce(:d, description) where id = :a and workspace_id = :w")
                .param("i", p.importance()).param("d", p.description()).param("a", appearanceId).param("w", w).update();
        if (n == 0) throw ApiException.notFound("Apparition");
        if (p.types() != null) {
            jdbc.sql("delete from character_appearance_types where appearance_id = :a").param("a", appearanceId).update();
            for (String t : p.types()) {
                jdbc.sql("insert into character_appearance_types(appearance_id, type_code) values (:a,:t)").param("a", appearanceId).param("t", t).update();
            }
        }
    }

    // ---- Listes par série et par livre (routes du cahier des charges)
    @GetMapping("/by-series/{seriesId}")
    public List<CharacterSummary> bySeries(@PathVariable UUID seriesId) { return list(null, seriesId, null); }

    @GetMapping("/by-book/{bookId}")
    public List<CharacterSummary> byBook(@PathVariable UUID bookId) { return list(null, null, bookId); }
}
