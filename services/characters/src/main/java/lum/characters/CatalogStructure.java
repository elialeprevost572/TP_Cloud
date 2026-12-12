package lum.characters;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Structure de la bibliothèque (service catalog) : univers effectifs et période narrative de chaque livre. */
public interface CatalogStructure {

    /** minKey / maxKey : première et dernière date narrative des chapitres (année × 10 000 + moment) ; null si aucun chapitre n'est daté. */
    record Book(UUID id, UUID seriesId, Set<UUID> universes, Integer minKey, Integer maxKey) {}

    /** available = false quand le service catalog n'a pas répondu : les déductions sont alors vides. */
    record Structure(Map<UUID, Book> books, boolean available) {}

    Structure load(UUID workspaceId);
}
