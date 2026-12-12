package lum.characters;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lum.common.ApiException;
import lum.common.Patches;
import lum.common.Patches.Col;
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
                           String description, UUID originUniverseId, String origin, String familyNote,
                           List<AliasGenerator.Name> names, List<AliasView> aliases, List<BookLink> books, String finalSituation) {}
    record CreateBody(String displayName, List<AliasGenerator.Name> names, List<AliasGenerator.Alias> aliases,
                      String gender, String species, Integer birthYear, Integer importance, String description, UUID originUniverseId,
                      String origin, String familyNote, List<BookLinkBody> books) {}
    // Champs modifiables (clé JSON → colonne). Un champ absent n'est pas touché ; un champ à null est vidé.
    private static final Map<String, Col> PATCH_COLS = Map.of(
            "description", Col.text("description"), "gender", Col.text("gender"), "species", Col.text("species"),
            "origin", Col.text("origin"), "familyNote", Col.text("family_note"), "finalSituation", Col.text("final_situation"), "birthYear", Col.integer("birth_year"),
            "importance", Col.requiredInteger("importance"));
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

    private final ScopeService scopes;
    public CharacterController(JdbcClient jdbc, CharacterService service, DictionaryPublisher dictionary, ScopeService scopes) {
        this.scopes = scopes;
        this.jdbc = jdbc;
        this.service = service;
        this.dictionary = dictionary;
    }

    @GetMapping
    public List<CharacterSummary> list(@RequestParam(required = false) String q, @RequestParam(required = false) UUID seriesId,
                                       @RequestParam(required = false) UUID bookId, @RequestParam(required = false) List<UUID> chapterIds,
                                       @RequestParam(required = false) UUID organizationId,
                                       @RequestParam(required = false) Integer minImportance, @RequestParam(required = false) Integer maxImportance,
                                       @RequestParam(required = false) UUID universeId,
                                       @RequestParam(name = "as_of", required = false) Integer year,
                                       @RequestParam(name = "as_of_ordinal", required = false) Integer ordinal) {
        UUID w = WorkspaceContext.require().workspaceId();
        String nq = q == null || q.isBlank() ? null : "%" + Text.normalize(q) + "%";
        // Recherche insensible à la casse et aux accents : on compare aux noms et alias normalisés.
        var all = jdbc.sql(SUMMARY + """
                where c.workspace_id = :w and c.deleted_at is null
                  and (cast(:q as text) is null or c.normalized_name like :q
                       or exists (select 1 from character_aliases a where a.character_id = c.id and a.normalized_value like :q))
                order by first_name, c.display_name
                """).param("w", w).param("q", nq).query(CharacterSummary.class).list();
        var in = scopes.characterIds(w, new ScopeService.Scope(seriesId, bookId, chapterIds, organizationId, year == null ? null : year * 10000 + (ordinal == null ? 9999 : ordinal), minImportance, maxImportance, universeId));
        return in == null ? all : all.stream().filter(c -> in.contains(c.id())).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public CharacterDetail create(@RequestBody CreateBody b) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        UUID id = service.create(w, new CharacterService.CreateRequest(b.displayName(), b.names(), b.aliases(), b.gender(),
                b.species(), b.birthYear(), b.importance(), b.description(), b.originUniverseId(), b.origin(), b.familyNote()), true);
        if (b.books() != null) for (var link : b.books()) link(w, id, link);
        return get(id);
    }

    @GetMapping("/{id}")
    public CharacterDetail get(@PathVariable UUID id) {
        UUID w = WorkspaceContext.require().workspaceId();
        var c = jdbc.sql("select display_name, gender, species, birth_year, importance, description, origin_universe_id, origin, family_note, final_situation from characters where id = :i and workspace_id = :w and deleted_at is null")
                .param("i", id).param("w", w).query().listOfRows();
        if (c.isEmpty()) throw ApiException.notFound("Personnage");
        var r = c.get(0);
        return new CharacterDetail(id, (String) r.get("display_name"), (String) r.get("gender"), (String) r.get("species"),
                (Integer) r.get("birth_year"), (Integer) r.get("importance"), (String) r.get("description"),
                (UUID) r.get("origin_universe_id"), (String) r.get("origin"), (String) r.get("family_note"), service.names(id),
                jdbc.sql("select id, value, category, source, is_active from character_aliases where character_id = :c order by value").param("c", id).query(AliasView.class).list(),
                jdbc.sql("select book_id, series_id, link_type from character_books where character_id = :c").param("c", id).query(BookLink.class).list(),
                (String) r.get("final_situation"));
    }

    /** Modification partielle : seuls les champs présents changent. « names » remplace tous les noms et régénère les alias issus des noms. */
    @PatchMapping("/{id}")
    @Transactional
    public CharacterDetail patch(@PathVariable UUID id, @RequestBody Map<String, Object> body) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        service.requireExists(w, id);
        Map<String, Object> fields = new java.util.LinkedHashMap<>(body);
        Object rawNames = fields.remove("names");
        var values = Patches.parse(fields, PATCH_COLS);
        if (values.containsKey("importance")) CharacterService.checkImportance((Integer) values.get("importance"));
        Patches.apply(jdbc, "characters", true, id, w, values, PATCH_COLS);
        if (rawNames != null) {
            List<AliasGenerator.Name> names = CharacterService.cleanNames(parseNames(rawNames), true);
            jdbc.sql("delete from character_names where character_id = :c").param("c", id).update();
            int[] pos = new int[3];
            for (var n : names) {
                jdbc.sql("insert into character_names(id, character_id, kind, value, position) values (:i,:c,:k,:v,:p)")
                        .param("i", UUID.randomUUID()).param("c", id).param("k", n.kind()).param("v", n.value())
                        .param("p", ++pos[CharacterService.NAME_KINDS.indexOf(n.kind())]).update();
            }
            String display = AliasGenerator.displayName(names);
            jdbc.sql("update characters set display_name = :d, normalized_name = :n, updated_at = now() where id = :i")
                    .param("d", display).param("n", Text.normalize(display)).param("i", id).update();
            service.syncNameAliases(w, id, names, display);
        }
        dictionary.publish(w, id);
        return get(id);
    }

    private static List<AliasGenerator.Name> parseNames(Object raw) {
        if (!(raw instanceof List<?> list)) throw ApiException.badRequest("« names » doit être une liste");
        List<AliasGenerator.Name> out = new java.util.ArrayList<>();
        for (Object o : list) {
            if (!(o instanceof Map<?, ?> m)) throw ApiException.badRequest("Chaque nom doit avoir un type et une valeur");
            out.add(new AliasGenerator.Name(m.get("kind") == null ? null : m.get("kind").toString(),
                    m.get("value") == null ? null : m.get("value").toString()));
        }
        return out;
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

    private void link(UUID w, UUID id, BookLinkBody b) {
        if (b == null || b.bookId() == null) throw ApiException.badRequest("bookId requis");
        String type = b.linkType() == null ? "MEMBER" : b.linkType();
        if (!type.equals("MEMBER") && !type.equals("MENTIONED")) throw ApiException.badRequest("linkType invalide");
        jdbc.sql("""
                insert into character_books(character_id, workspace_id, book_id, series_id, link_type) values (:c,:w,:b,:s,:t)
                on conflict (character_id, book_id) do update set link_type = excluded.link_type,
                  series_id = coalesce(excluded.series_id, character_books.series_id)
                """).param("c", id).param("w", w).param("b", b.bookId()).param("s", b.seriesId()).param("t", type).update();
    }

    /** Un personnage n'est jamais dupliqué : on le rattache à plusieurs livres. */
    @PostMapping("/{id}/books")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public CharacterDetail linkBook(@PathVariable UUID id, @RequestBody BookLinkBody b) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        service.requireExists(w, id);
        link(w, id, b);
        return get(id);
    }

    /** Détache le personnage d'un livre ; le personnage et ses apparitions restent. */
    @DeleteMapping("/{id}/books/{bookId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void unlinkBook(@PathVariable UUID id, @PathVariable UUID bookId) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        service.requireExists(w, id);
        if (jdbc.sql("delete from character_books where character_id = :c and book_id = :b and workspace_id = :w")
                .param("c", id).param("b", bookId).param("w", w).update() == 0) throw ApiException.notFound("Rattachement");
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
    public List<CharacterSummary> bySeries(@PathVariable UUID seriesId) { return list(null, seriesId, null, null, null, null, null, null, null, null); }

    @GetMapping("/by-book/{bookId}")
    public List<CharacterSummary> byBook(@PathVariable UUID bookId) { return list(null, null, bookId, null, null, null, null, null, null, null); }
}
