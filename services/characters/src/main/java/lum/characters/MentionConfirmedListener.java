package lum.characters;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import lum.common.EventEnvelope;
import lum.common.EventQueues;
import lum.common.Inbox;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Une mention validée dans le texte alimente le registre des apparitions.
 * Le nombre d'occurrences vient des annotations confirmées ; l'importance et les types restent du ressort de l'auteur.
 */
@Component
public class MentionConfirmedListener {
    private static final Logger log = LoggerFactory.getLogger(MentionConfirmedListener.class);
    private final ObjectMapper mapper;
    private final Inbox inbox;
    private final JdbcClient jdbc;

    public MentionConfirmedListener(ObjectMapper mapper, Inbox inbox, JdbcClient jdbc) {
        this.mapper = mapper;
        this.inbox = inbox;
        this.jdbc = jdbc;
    }

    @RabbitListener(queues = EventQueues.Q_MENTION_CONFIRMED)
    @Transactional
    public void onMessage(String body) throws Exception {
        EventEnvelope e = mapper.readValue(body, EventEnvelope.class);
        if (!inbox.firstTime(e.eventId())) return;
        JsonNode p = e.payload();
        UUID ws = e.workspaceId();
        UUID characterId = UUID.fromString(p.path("characterId").asText());
        UUID chapterId = UUID.fromString(p.path("chapterId").asText());
        UUID bookId = p.hasNonNull("bookId") && !p.path("bookId").asText().isEmpty() ? UUID.fromString(p.path("bookId").asText()) : null;
        int count = p.path("mentionCount").asInt();
        if (jdbc.sql("select count(*) from characters where id = :c and workspace_id = :w").param("c", characterId).param("w", ws).query(Long.class).single() == 0) {
            log.warn("MentionConfirmed pour un personnage inconnu characterId={} eventId={}", characterId, e.eventId());
            return;
        }
        if (count <= 0) {
            jdbc.sql("update character_appearances set mention_count = 0 where character_id = :c and chapter_id = :ch")
                    .param("c", characterId).param("ch", chapterId).update();
        } else {
            UUID appearance = jdbc.sql("""
                    insert into character_appearances(id, workspace_id, character_id, chapter_id, book_id, mention_count, validation_status)
                    values (:i,:w,:c,:ch,:b,:n,'PROVISOIRE')
                    on conflict (character_id, chapter_id) do update set mention_count = excluded.mention_count
                    returning id
                    """).param("i", UUID.randomUUID()).param("w", ws).param("c", characterId).param("ch", chapterId)
                    .param("b", bookId).param("n", count).query(UUID.class).single();
            // Type par défaut « Mention » : l'auteur précise ensuite (présence, dialogue, combat...)
            jdbc.sql("insert into character_appearance_types(appearance_id, type_code) select :a, 'M' where not exists (select 1 from character_appearance_types where appearance_id = :a)")
                    .param("a", appearance).update();
            if (bookId != null) {
                String series = p.path("seriesId").asText("");
                jdbc.sql("insert into character_books(character_id, workspace_id, book_id, series_id, link_type) values (:c,:w,:b,:s,'MENTIONED') on conflict do nothing")
                        .param("c", characterId).param("w", ws).param("b", bookId).param("s", series.isEmpty() ? null : UUID.fromString(series)).update();
            }
        }
        log.info("MentionConfirmed traité characterId={} chapterId={} mentions={} eventId={}", characterId, chapterId, count, e.eventId());
    }
}
