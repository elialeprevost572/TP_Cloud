package lum.common;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.UUID;

/** Enveloppe commune des événements RabbitMQ (contrat décrit dans contracts/events). */
public record EventEnvelope(UUID eventId, String type, Instant occurredAt, UUID workspaceId,
                            int schemaVersion, JsonNode payload) {
}
