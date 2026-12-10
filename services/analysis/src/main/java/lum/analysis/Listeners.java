package lum.analysis;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lum.common.EventEnvelope;
import lum.common.EventQueues;
import lum.common.Inbox;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Consommateurs idempotents : nouvelle version de chapitre, changement du dictionnaire. */
@Component
public class Listeners {
    private static final Logger log = LoggerFactory.getLogger(Listeners.class);

    private final ObjectMapper mapper;
    private final Inbox inbox;
    private final AnalysisService analysis;
    private final DictionaryStore dictionary;

    public Listeners(ObjectMapper mapper, Inbox inbox, AnalysisService analysis, DictionaryStore dictionary) {
        this.mapper = mapper;
        this.inbox = inbox;
        this.analysis = analysis;
        this.dictionary = dictionary;
    }

    static UUID uuidOrNull(JsonNode n) {
        String s = n.asText("");
        return s.isEmpty() ? null : UUID.fromString(s);
    }

    @RabbitListener(queues = EventQueues.Q_CHAPTER_VERSIONS)
    @Transactional
    public void onChapterVersion(String body) throws Exception {
        EventEnvelope e = mapper.readValue(body, EventEnvelope.class);
        if (!inbox.firstTime(e.eventId())) {
            log.info("ChapterVersionCreated déjà traité eventId={}", e.eventId());
            return;
        }
        JsonNode p = e.payload();
        UUID chapterId = UUID.fromString(p.path("chapterId").asText());
        UUID versionId = UUID.fromString(p.path("versionId").asText());
        List<AnalysisService.IncomingBlock> blocks = new ArrayList<>();
        for (JsonNode b : p.path("blocks")) {
            blocks.add(new AnalysisService.IncomingBlock(UUID.fromString(b.path("id").asText()), b.path("position").asInt(), b.path("text").asText()));
        }
        log.info("ChapterVersionCreated reçu chapterId={} versionId={} blocs={} eventId={}", chapterId, versionId, blocks.size(), e.eventId());
        analysis.storeVersion(e.workspaceId(), chapterId, versionId, uuidOrNull(p.path("bookId")), uuidOrNull(p.path("seriesId")),
                p.path("title").asText(null), blocks);
        analysis.analyze(e.workspaceId(), chapterId, versionId);
    }

    @RabbitListener(queues = EventQueues.Q_DICTIONARY)
    @Transactional
    public void onDictionary(String body) throws Exception {
        EventEnvelope e = mapper.readValue(body, EventEnvelope.class);
        if (!inbox.firstTime(e.eventId())) return;
        dictionary.apply(e.workspaceId(), e.payload());
        log.info("Dictionnaire mis à jour characterId={} eventId={}", e.payload().path("characterId").asText(), e.eventId());
    }
}
