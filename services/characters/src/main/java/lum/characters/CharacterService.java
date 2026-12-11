package lum.characters;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lum.common.ApiException;
import lum.common.Text;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CharacterService {

    public record CreateRequest(String displayName, List<AliasGenerator.Name> names, List<AliasGenerator.Alias> aliases,
                                String gender, String species, Integer birthYear, Integer importance,
                                String description, UUID originUniverseId, String origin, String familyNote) {}

    private final JdbcClient jdbc;
    private final DictionaryPublisher dictionary;

    public CharacterService(JdbcClient jdbc, DictionaryPublisher dictionary) {
        this.jdbc = jdbc;
        this.dictionary = dictionary;
    }

    @Transactional
    public UUID create(UUID ws, CreateRequest r, boolean publish) {
        List<AliasGenerator.Name> names = r.names() == null ? new ArrayList<>() : cleanNames(r.names(), false);
        String display = r.displayName();
        if (names.isEmpty()) {
            if (display == null || display.isBlank()) throw ApiException.badRequest("Nom requis");
            String[] parts = display.strip().split("\\s+", 2);
            names.add(new AliasGenerator.Name("PRENOM", parts[0]));
            if (parts.length > 1) names.add(new AliasGenerator.Name("NOM", parts[1]));
        }
        if (display == null || display.isBlank()) display = AliasGenerator.displayName(names);
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                insert into characters(id, workspace_id, origin_universe_id, display_name, normalized_name, gender, species,
                                       birth_year, importance, description, origin, family_note)
                values (:i,:w,:u,:d,:n,:g,:s,:b,:imp,:desc,:o,:f)
                """).param("i", id).param("w", ws).param("u", r.originUniverseId()).param("d", display)
                .param("n", Text.normalize(display)).param("g", r.gender()).param("s", r.species()).param("b", r.birthYear())
                .param("imp", checkImportance(r.importance())).param("desc", r.description())
                .param("o", r.origin()).param("f", r.familyNote()).update();
        int[] pos = new int[3];
        for (var n : names) {
            int k = List.of("PRENOM", "DEUXIEME_PRENOM", "NOM").indexOf(n.kind());
            jdbc.sql("insert into character_names(id, character_id, kind, value, position) values (:i,:c,:k,:v,:p)")
                    .param("i", UUID.randomUUID()).param("c", id).param("k", n.kind()).param("v", n.value().strip()).param("p", ++pos[k]).update();
        }
        syncNameAliases(ws, id, names, display);
        if (r.aliases() != null) for (var a : r.aliases()) addAlias(ws, id, a.value(), a.category());
        if (publish) dictionary.publish(ws, id);
        return id;
    }

    static final List<String> NAME_KINDS = List.of("PRENOM", "DEUXIEME_PRENOM", "NOM");

    /** Valeur d'importance : 0 (simple mention) à 5 (personnage central). */
    static int checkImportance(Integer v) {
        if (v == null) return 0;
        if (v < 0 || v > 5) throw ApiException.badRequest("L'importance doit être comprise entre 0 et 5");
        return v;
    }

    /**
     * Noms nettoyés : types valides, valeurs non vides. Avec {@code required}, il faut au moins un prénom ou un nom
     * (le nom affiché en dépend).
     */
    static List<AliasGenerator.Name> cleanNames(List<AliasGenerator.Name> names, boolean required) {
        List<AliasGenerator.Name> out = new ArrayList<>();
        for (var n : names) {
            if (n == null || n.value() == null || n.value().isBlank()) continue;
            if (!NAME_KINDS.contains(n.kind())) throw ApiException.badRequest("Type de nom invalide : " + n.kind());
            out.add(new AliasGenerator.Name(n.kind(), n.value().strip()));
        }
        if (required && out.stream().noneMatch(n -> !n.kind().equals("DEUXIEME_PRENOM")))
            throw ApiException.badRequest("Renseignez au moins un prénom ou un nom");
        return out;
    }

    /** Régénère les alias issus des noms ; les alias manuels sont conservés. */
    public void syncNameAliases(UUID ws, UUID id, List<AliasGenerator.Name> names, String display) {
        jdbc.sql("delete from character_aliases where character_id = :c and source = 'NAMES'").param("c", id).update();
        for (var a : AliasGenerator.generate(names, display)) {
            jdbc.sql("""
                    insert into character_aliases(id, workspace_id, character_id, value, normalized_value, category, source)
                    values (:i,:w,:c,:v,:n,:cat,'NAMES') on conflict (character_id, normalized_value) do nothing
                    """).param("i", UUID.randomUUID()).param("w", ws).param("c", id).param("v", a.value())
                    .param("n", Text.normalize(a.value())).param("cat", a.category()).update();
        }
    }

    public void addAlias(UUID ws, UUID id, String value, String category) {
        String n = Text.normalize(value);
        if (n.length() < 2) throw ApiException.badRequest("Alias trop court");
        jdbc.sql("""
                insert into character_aliases(id, workspace_id, character_id, value, normalized_value, category, source)
                values (:i,:w,:c,:v,:n,:cat,'MANUAL') on conflict (character_id, normalized_value) do nothing
                """).param("i", UUID.randomUUID()).param("w", ws).param("c", id).param("v", value.strip())
                .param("n", n).param("cat", category == null ? "ALIAS" : category).update();
    }

    public void requireExists(UUID ws, UUID id) {
        if (jdbc.sql("select count(*) from characters where id = :i and workspace_id = :w and deleted_at is null")
                .param("i", id).param("w", ws).query(Long.class).single() == 0) throw ApiException.notFound("Personnage");
    }

    public List<AliasGenerator.Name> names(UUID id) {
        return jdbc.sql("select kind, value from character_names where character_id = :c order by position")
                .param("c", id).query(AliasGenerator.Name.class).list();
    }
}
