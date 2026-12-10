package lum.characters;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import lum.common.Outbox;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Publie CharacterDictionaryChanged : le service analysis tient une copie locale des alias. */
@Component
public class DictionaryPublisher {
    private final JdbcClient jdbc;
    private final Outbox outbox;

    public DictionaryPublisher(JdbcClient jdbc, Outbox outbox) {
        this.jdbc = jdbc;
        this.outbox = outbox;
    }

    public record Entry(String value, String normalizedValue, String category) {}

    public Map<String, Object> snapshot(UUID ws, UUID characterId) {
        var c = jdbc.sql("select display_name, deleted_at is not null as deleted from characters where id = :i and workspace_id = :w")
                .param("i", characterId).param("w", ws).query().listOfRows();
        List<Entry> entries = c.isEmpty() ? List.of() : jdbc.sql("""
                select value, normalized_value, category from character_aliases
                where character_id = :c and is_active order by value
                """).param("c", characterId).query(Entry.class).list();
        boolean deleted = c.isEmpty() || (Boolean) c.get(0).get("deleted");
        return Map.of("characterId", characterId, "displayName", c.isEmpty() ? "" : c.get(0).get("display_name"),
                "deleted", deleted, "entries", deleted ? List.of() : entries);
    }

    public void publish(UUID ws, UUID characterId) {
        outbox.add("CharacterDictionaryChanged", ws, snapshot(ws, characterId));
    }
}
