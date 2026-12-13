package lum.characters;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Contexte d'un formulaire : les univers, séries et tomes auxquels appartient l'élément édité (ou que la page a choisis). Il détermine quelles
 * personnalisations (champs masqués, listes de propositions, champs supplémentaires) s'appliquent.
 */
@Component
public class FormContext {

    public record Ctx(Set<UUID> universes, Set<UUID> series, Set<UUID> books) {
        static Ctx empty() { return new Ctx(new HashSet<>(), new HashSet<>(), new HashSet<>()); }
    }

    /** Formulaires qui portent sur la fiche d'un personnage : leur contexte est celui de ses tomes. */
    private static final Set<String> CHARACTER_FORMS = Set.of("CHARACTER", "BINGO", "BIO", "TRAIT", "PHYSICAL", "DEVELOPMENT", "QUOTATION", "SECRET", "PLACE_LINK");

    private final JdbcClient jdbc;
    private final UniverseService universes;
    private final CatalogStructure catalog;

    public FormContext(JdbcClient jdbc, UniverseService universes, CatalogStructure catalog) {
        this.jdbc = jdbc;
        this.universes = universes;
        this.catalog = catalog;
    }

    public Ctx of(UUID w, String entity, UUID entityId, UUID universeId, UUID seriesId, UUID bookId) {
        Ctx c = Ctx.empty();
        if (universeId != null) c.universes().add(universeId);
        if (seriesId != null) c.series().add(seriesId);
        if (bookId != null) c.books().add(bookId);
        var structure = catalog.load(w);
        if (bookId != null) {
            var b = structure.books().get(bookId);
            if (b != null) { if (b.seriesId() != null) c.series().add(b.seriesId()); c.universes().addAll(b.universes()); }
        }
        if (entityId != null) {
            if (CHARACTER_FORMS.contains(entity)) {
                for (var r : jdbc.sql("select book_id, series_id from character_books where workspace_id = :w and character_id = :c and link_type = 'MEMBER'").param("w", w).param("c", entityId).query().listOfRows()) {
                    UUID b = (UUID) r.get("book_id");
                    c.books().add(b);
                    if (r.get("series_id") != null) c.series().add((UUID) r.get("series_id"));
                    var known = structure.books().get(b);
                    if (known != null) { if (known.seriesId() != null) c.series().add(known.seriesId()); c.universes().addAll(known.universes()); }
                }
                try { c.universes().addAll(universes.info(w, "CHARACTER", entityId).effective()); } catch (RuntimeException ignored) { /* personnage inconnu */ }
            } else {
                try { c.universes().addAll(universes.info(w, entity, entityId).effective()); } catch (RuntimeException ignored) { /* type sans univers */ }
            }
        }
        return c;
    }
}
