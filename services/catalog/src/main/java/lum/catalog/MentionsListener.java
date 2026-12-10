package lum.catalog;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import lum.common.EventEnvelope;
import lum.common.Inbox;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Reçoit la fin d'une analyse et met à jour le statut du chapitre. */
@Component
public class MentionsListener {
    private static final Logger log = LoggerFactory.getLogger(MentionsListener.class);
    private final ObjectMapper mapper;
    private final Inbox inbox;
    private final JdbcClient jdbc;

    public MentionsListener(ObjectMapper mapper, Inbox inbox, JdbcClient jdbc) {
        this.mapper = mapper;
        this.inbox = inbox;
        this.jdbc = jdbc;
    }

    @RabbitListener(queues = lum.common.EventQueues.Q_MENTIONS_DETECTED)
    @Transactional
    public void onMessage(String body) throws Exception {
        EventEnvelope e = mapper.readValue(body, EventEnvelope.class);
        if (!inbox.firstTime(e.eventId())) {
            log.info("Événement déjà traité, ignoré eventId={}", e.eventId());
            return;
        }
        JsonNode p = e.payload();
        // Une version plus ancienne que la version courante n'écrase pas le statut.
        int n = jdbc.sql("""
                update chapters set analysis_status = 'ANALYSE_TERMINEE', candidates_count = :c, ambiguous_count = :a,
                       updated_at = now()
                where id = :id and current_version_id = :v and workspace_id = :w
                """)
                .param("c", p.path("candidatesCount").asInt()).param("a", p.path("ambiguousCount").asInt())
                .param("id", UUID.fromString(p.path("chapterId").asText()))
                .param("v", UUID.fromString(p.path("versionId").asText()))
                .param("w", e.workspaceId()).update();
        log.info("MentionsDetected traité chapterId={} mis à jour={} eventId={}", p.path("chapterId").asText(), n, e.eventId());
    }
}
