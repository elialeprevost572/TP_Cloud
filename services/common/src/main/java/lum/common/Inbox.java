package lum.common;

import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Idempotence des consommateurs : un événement déjà traité est ignoré (livraison « au moins une fois »). */
@Component
public class Inbox {
    private final JdbcClient jdbc;

    public Inbox(JdbcClient jdbc) { this.jdbc = jdbc; }

    /** @return true si c'est la première fois ; à appeler dans la transaction du traitement. */
    public boolean firstTime(UUID eventId) {
        return jdbc.sql("insert into processed_messages(event_id) values (:id) on conflict do nothing")
                .param("id", eventId).update() == 1;
    }
}
