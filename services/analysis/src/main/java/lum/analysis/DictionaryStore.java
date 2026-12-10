package lum.analysis;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Copie locale des alias : remplacée en entier pour un personnage à chaque événement (dernier état gagne). */
@Component
public class DictionaryStore {
    private final JdbcClient jdbc;

    public DictionaryStore(JdbcClient jdbc) { this.jdbc = jdbc; }

    @Transactional
    public void apply(UUID ws, JsonNode snapshot) {
        UUID cid = UUID.fromString(snapshot.path("characterId").asText());
        jdbc.sql("delete from dictionary_entries where character_id = :c and workspace_id = :w").param("c", cid).param("w", ws).update();
        if (snapshot.path("deleted").asBoolean(false)) return;
        String name = snapshot.path("displayName").asText();
        for (JsonNode e : snapshot.path("entries")) {
            jdbc.sql("""
                    insert into dictionary_entries(workspace_id, character_id, display_name, value, normalized_value, category)
                    values (:w,:c,:d,:v,:n,:cat) on conflict do nothing
                    """).param("w", ws).param("c", cid).param("d", name).param("v", e.path("value").asText())
                    .param("n", e.path("normalizedValue").asText()).param("cat", e.path("category").asText()).update();
        }
    }
}
