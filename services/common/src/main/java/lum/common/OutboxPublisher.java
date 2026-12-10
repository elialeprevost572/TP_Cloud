package lum.common;

import io.micrometer.core.instrument.MeterRegistry;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Pousse les événements de l'outbox vers RabbitMQ. En cas de panne du broker, les lignes restent en attente. */
@Component
@EnableScheduling
public class OutboxPublisher {
    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);

    private final JdbcClient jdbc;
    private final RabbitTemplate rabbit;

    public OutboxPublisher(JdbcClient jdbc, RabbitTemplate rabbit, MeterRegistry registry) {
        this.jdbc = jdbc;
        this.rabbit = rabbit;
        registry.gauge("lum_outbox_pending", this, p -> p.pending());
    }

    double pending() {
        try {
            return jdbc.sql("select count(*) from outbox where published_at is null").query(Long.class).single();
        } catch (Exception e) {
            return -1;
        }
    }

    @Scheduled(fixedDelayString = "${lum.outbox.delay-ms:1000}")
    @Transactional
    public void publish() {
        List<Map<String, Object>> rows = jdbc.sql("""
                select id, event_type, body from outbox
                where published_at is null order by created_at limit 50 for update skip locked
                """).query().listOfRows();
        for (var r : rows) {
            Message m = MessageBuilder.withBody(((String) r.get("body")).getBytes(StandardCharsets.UTF_8))
                    .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                    .setContentEncoding("UTF-8")
                    .setMessageId(r.get("id").toString())
                    .build();
            try {
                rabbit.send(EventQueues.EXCHANGE, (String) r.get("event_type"), m);
            } catch (Exception e) {
                log.warn("Broker indisponible, {} événement(s) restent dans l'outbox : {}", rows.size(), e.getMessage());
                return; // on réessaiera au prochain tick
            }
            jdbc.sql("update outbox set published_at = now() where id = :id").param("id", r.get("id")).update();
            log.info("Événement publié type={} eventId={}", r.get("event_type"), r.get("id"));
        }
    }
}
