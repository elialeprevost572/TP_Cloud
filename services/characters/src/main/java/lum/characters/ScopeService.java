package lum.characters;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Périmètre optionnel d'une consultation : série, tome, chapitres (une partie ou un chapitre se traduisent en liste de chapitres côté interface),
 * organisation, date. Chaque filtre est facultatif ; ceux qui sont présents se cumulent. Un personnage est « dans » un tome ou une série
 * s'il y est rattaché ou s'il y apparaît ; il est « dans » des chapitres s'il y a une apparition enregistrée.
 */
@Component
public class ScopeService {

    private final JdbcClient jdbc;
    private final UniverseService universes;

    public ScopeService(JdbcClient jdbc, UniverseService universes) {
        this.jdbc = jdbc;
        this.universes = universes;
    }

    /** @param asOfKey clé de date narrative (année × 10 000 + ordre) : limite aussi l'appartenance à l'organisation. */
    public record Scope(UUID seriesId, UUID bookId, List<UUID> chapterIds, UUID organizationId, Integer asOfKey, Integer minImportance, Integer maxImportance, UUID universeId) {
        public Scope(UUID seriesId, UUID bookId, List<UUID> chapterIds, UUID organizationId, Integer asOfKey) {
            this(seriesId, bookId, chapterIds, organizationId, asOfKey, null, null, null);
        }
        public Scope(UUID seriesId, UUID bookId, List<UUID> chapterIds, UUID organizationId, Integer asOfKey, Integer minImportance, Integer maxImportance) {
            this(seriesId, bookId, chapterIds, organizationId, asOfKey, minImportance, maxImportance, null);
        }
        public static Scope none() { return new Scope(null, null, null, null, null); }
        public boolean isEmpty() {
            return seriesId == null && bookId == null && (chapterIds == null || chapterIds.isEmpty()) && organizationId == null
                    && minImportance == null && maxImportance == null && universeId == null;
        }
    }

    /** null = aucun filtre (tous les personnages) ; sinon l'ensemble des personnages du périmètre. */
    public Set<UUID> characterIds(UUID w, Scope s) {
        if (s == null || s.isEmpty()) return null;
        Set<UUID> result = null;
        if (s.universeId() != null) result = intersect(result, universes.inUniverse(w, "CHARACTER", s.universeId()));
        if (s.chapterIds() != null && !s.chapterIds().isEmpty()) {
            result = intersect(result, new HashSet<>(jdbc.sql("select distinct character_id from character_appearances where workspace_id = :w and chapter_id in (:ids)")
                    .param("w", w).param("ids", s.chapterIds()).query(UUID.class).list()));
        }
        if (s.bookId() != null) {
            result = intersect(result, new HashSet<>(jdbc.sql("""
                    select character_id from character_books where workspace_id = :w and book_id = :b
                    union select character_id from character_appearances where workspace_id = :w and book_id = :b
                    """).param("w", w).param("b", s.bookId()).query(UUID.class).list()));
        }
        if (s.seriesId() != null) {
            result = intersect(result, new HashSet<>(jdbc.sql("""
                    select character_id from character_books where workspace_id = :w and series_id = :s
                    union select a.character_id from character_appearances a
                      where a.workspace_id = :w and a.book_id in (select book_id from character_books where workspace_id = :w and series_id = :s)
                    """).param("w", w).param("s", s.seriesId()).query(UUID.class).list()));
        }
        if (s.organizationId() != null) {
            result = intersect(result, new HashSet<>(jdbc.sql("""
                    select m.character_id from organization_memberships m left join narrative_dates f on f.id = m.from_date_id
                    where m.workspace_id = :w and m.organization_id = :o and (cast(:k as int) is null or f.sort_key is null or f.sort_key <= :k)
                    """).param("w", w).param("o", s.organizationId()).param("k", s.asOfKey()).query(UUID.class).list()));
        }
        if (s.minImportance() != null || s.maxImportance() != null) {
            // Importance dans l'histoire : de 0 (simple mention) à 5 (personnage central)
            result = intersect(result, new HashSet<>(jdbc.sql("""
                    select id from characters where workspace_id = :w and deleted_at is null
                      and (cast(:mn as int) is null or importance >= :mn) and (cast(:mx as int) is null or importance <= :mx)
                    """).param("w", w).param("mn", s.minImportance()).param("mx", s.maxImportance()).query(UUID.class).list()));
        }
        return result == null ? new HashSet<>() : result;
    }

    private static Set<UUID> intersect(Set<UUID> current, Set<UUID> next) {
        if (current == null) return next;
        current.retainAll(next);
        return current;
    }
}
