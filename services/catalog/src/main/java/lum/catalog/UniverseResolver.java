package lum.catalog;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Univers d'une série ou d'un livre. Les univers choisis (explicites) l'emportent ; « n'appartient à aucun univers » (NONE) est respecté ;
 * sinon l'appartenance se déduit : un livre reprend les univers de sa série, une série ceux de ses livres. Ainsi une série dont le
 * tome 1 est dans l'univers A et les tomes 2 et 3 dans l'univers B appartient aux univers A et B.
 */
@Component
public class UniverseResolver {

    /** Liens et modes de tout l'espace de travail, chargés une fois par requête. */
    public record Links(Map<UUID, Set<UUID>> series, Map<UUID, Set<UUID>> books, Map<UUID, String> seriesMode, Map<UUID, String> bookMode,
                        Map<UUID, UUID> bookSeries, Map<UUID, List<UUID>> seriesBooks) {

        public List<UUID> explicitSeries(UUID id) { return sorted(series.get(id)); }
        public List<UUID> explicitBook(UUID id) { return sorted(books.get(id)); }

        public List<UUID> effectiveSeries(UUID id) {
            Set<UUID> own = series.get(id);
            if (own != null && !own.isEmpty()) return sorted(own);
            if ("NONE".equals(seriesMode.get(id))) return List.of();
            Set<UUID> fromBooks = new LinkedHashSet<>();
            for (UUID b : seriesBooks.getOrDefault(id, List.of())) fromBooks.addAll(books.getOrDefault(b, Set.of()));
            return sorted(fromBooks);
        }

        public List<UUID> effectiveBook(UUID id) {
            Set<UUID> own = books.get(id);
            if (own != null && !own.isEmpty()) return sorted(own);
            if ("NONE".equals(bookMode.get(id))) return List.of();
            UUID s = bookSeries.get(id);
            if (s == null) return List.of();
            // Un livre reprend les univers choisis pour sa série (pas ceux qu'elle déduit de ses livres : ce serait circulaire)
            return sorted(series.get(s));
        }

        private static List<UUID> sorted(Set<UUID> ids) {
            if (ids == null) return List.of();
            List<UUID> out = new ArrayList<>(new TreeSet<>(ids));
            out.sort(Comparator.comparing(UUID::toString));
            return out;
        }
    }

    private final JdbcClient jdbc;

    public UniverseResolver(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Links load(UUID w) {
        Map<UUID, Set<UUID>> series = new HashMap<>(), books = new HashMap<>();
        Map<UUID, String> seriesMode = new HashMap<>(), bookMode = new HashMap<>();
        Map<UUID, UUID> bookSeries = new HashMap<>();
        Map<UUID, List<UUID>> seriesBooks = new HashMap<>();
        for (var r : jdbc.sql("select id, universe_mode from series where workspace_id = :w and deleted_at is null").param("w", w).query().listOfRows()) {
            seriesMode.put((UUID) r.get("id"), (String) r.get("universe_mode"));
            series.put((UUID) r.get("id"), new LinkedHashSet<>());
        }
        for (var r : jdbc.sql("select id, series_id, universe_mode from books where workspace_id = :w and deleted_at is null").param("w", w).query().listOfRows()) {
            UUID id = (UUID) r.get("id"), s = (UUID) r.get("series_id");
            bookMode.put(id, (String) r.get("universe_mode"));
            books.put(id, new LinkedHashSet<>());
            if (s != null) {
                bookSeries.put(id, s);
                seriesBooks.computeIfAbsent(s, (k) -> new ArrayList<>()).add(id);
            }
        }
        for (var r : jdbc.sql("select su.series_id, su.universe_id from series_universes su join series s on s.id = su.series_id where s.workspace_id = :w").param("w", w).query().listOfRows())
            series.computeIfAbsent((UUID) r.get("series_id"), (k) -> new LinkedHashSet<>()).add((UUID) r.get("universe_id"));
        for (var r : jdbc.sql("select bu.book_id, bu.universe_id from book_universes bu join books b on b.id = bu.book_id where b.workspace_id = :w").param("w", w).query().listOfRows())
            books.computeIfAbsent((UUID) r.get("book_id"), (k) -> new LinkedHashSet<>()).add((UUID) r.get("universe_id"));
        return new Links(series, books, seriesMode, bookMode, bookSeries, seriesBooks);
    }
}
