package lum.characters;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/** Structure de bibliothèque fournie par les tests (le service catalog n'est pas lancé). */
@Component
@Primary
public class TestCatalogStructure implements CatalogStructure {
    static final Map<UUID, Book> BOOKS = new HashMap<>();

    @Override
    public Structure load(UUID workspaceId) {
        return new Structure(Map.copyOf(BOOKS), true);
    }
}
