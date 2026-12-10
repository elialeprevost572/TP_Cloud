package lum.common;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Topologie commune : exchange topic des événements, exchange de lettres mortes et file DLQ. */
@Configuration
public class EventQueues {
    public static final String EXCHANGE = "lum.events";
    public static final String DLX = "lum.dlx";
    public static final String DLQ = "lum.dlq";

    @Bean
    Declarables commonTopology() {
        DirectExchange dlx = new DirectExchange(DLX, true, false);
        Queue dlq = QueueBuilder.durable(DLQ).build();
        return new Declarables(new TopicExchange(EXCHANGE, true, false), dlx, dlq,
                BindingBuilder.bind(dlq).to(dlx).with("dead"));
    }

    public static final String Q_MENTIONS_DETECTED = "catalog.mentions-detected";
    public static final String Q_CHAPTER_VERSIONS = "analysis.chapter-versions";
    public static final String Q_DICTIONARY = "analysis.dictionary";
    public static final String Q_MENTION_CONFIRMED = "characters.mention-confirmed";

    /**
     * Toutes les files sont déclarées par tous les services (déclaration idempotente) :
     * un événement publié avant le démarrage de son consommateur n'est donc jamais perdu.
     */
    @Bean
    Declarables consumerQueues() {
        List<Declarable> all = new ArrayList<>();
        all.addAll(consumer(Q_MENTIONS_DETECTED, "MentionsDetected").getDeclarables());
        all.addAll(consumer(Q_CHAPTER_VERSIONS, "ChapterVersionCreated").getDeclarables());
        all.addAll(consumer(Q_DICTIONARY, "CharacterDictionaryChanged").getDeclarables());
        all.addAll(consumer(Q_MENTION_CONFIRMED, "MentionConfirmed").getDeclarables());
        return new Declarables(all);
    }

    /** File durable d'un consommateur, liée aux types d'événements voulus, avec lettres mortes. */
    public static Declarables consumer(String queueName, String... eventTypes) {
        Queue q = QueueBuilder.durable(queueName)
                .withArguments(Map.of("x-dead-letter-exchange", DLX, "x-dead-letter-routing-key", "dead")).build();
        List<Declarable> all = new ArrayList<>();
        all.add(q);
        for (String t : eventTypes) {
            Binding b = BindingBuilder.bind(q).to(new TopicExchange(EXCHANGE, true, false)).with(t);
            all.add(b);
        }
        return new Declarables(all);
    }
}
