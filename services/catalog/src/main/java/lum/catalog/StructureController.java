package lum.catalog;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import lum.common.WorkspaceContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Vue d'ensemble de la bibliothèque pour le service des personnages : pour chaque livre, ses univers effectifs et la période
 * narrative couverte par ses chapitres. Sert à déduire l'univers d'un personnage, d'une organisation ou d'une arme.
 */
@RestController
@RequestMapping("/api/catalog")
public class StructureController {

    record BookStructure(UUID id, UUID seriesId, List<UUID> universeIds, Integer minKey, Integer maxKey) {}

    private final JdbcClient jdbc;
    private final UniverseResolver resolver;

    public StructureController(JdbcClient jdbc, UniverseResolver resolver) {
        this.jdbc = jdbc;
        this.resolver = resolver;
    }

    @GetMapping("/structure")
    public Map<String, Object> structure() {
        UUID w = WorkspaceContext.require().workspaceId();
        var links = resolver.load(w);
        var spans = jdbc.sql("""
                select book_id, min(narrative_sort_key) as min_key, max(narrative_sort_key) as max_key
                from chapters where workspace_id = :w and deleted_at is null and narrative_sort_key is not null group by book_id
                """).param("w", w).query().listOfRows();
        Map<Object, Map<String, Object>> byBook = new java.util.HashMap<>();
        for (var s : spans) byBook.put(s.get("book_id"), s);
        List<BookStructure> books = jdbc.sql("select id, series_id from books where workspace_id = :w and deleted_at is null").param("w", w).query().listOfRows().stream()
                .map((b) -> {
                    var span = byBook.get(b.get("id"));
                    return new BookStructure((UUID) b.get("id"), (UUID) b.get("series_id"), links.effectiveBook((UUID) b.get("id")),
                            span == null ? null : (Integer) span.get("min_key"), span == null ? null : (Integer) span.get("max_key"));
                }).toList();
        return Map.of("books", books);
    }
}
