package lum.common;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Outbox transactionnelle : l'événement est écrit dans la même transaction que la donnée métier.
 * Un broker indisponible ne fait donc jamais perdre une action déjà acceptée.
 */
@Component
public class Outbox {
    private final JdbcClient jdbc;
    private final ObjectMapper mapper;

    public Outbox(JdbcClient jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    public UUID add(String type, UUID workspaceId, Object payload) {
        UUID id = UUID.randomUUID();
        try {
            var env = new EventEnvelope(id, type, Instant.now(), workspaceId, 1, mapper.valueToTree(payload));
            jdbc.sql("insert into outbox(id, event_type, workspace_id, body) values (:id, :t, :w, :b)")
                    .param("id", id).param("t", type).param("w", workspaceId)
                    .param("b", mapper.writeValueAsString(env)).update();
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
        return id;
    }
}
