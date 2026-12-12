package lum.characters;

import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Dates narratives partielles : on ne fabrique jamais de jour ni de mois qui ne sont pas connus. */
@Component
public class Dates {
    private final JdbcClient jdbc;
    private final MomentService moments;

    public Dates(JdbcClient jdbc, MomentService moments) {
        this.jdbc = jdbc;
        this.moments = moments;
    }

    /** Trouve ou crée la date (année + moment, dans le tome indiqué). Un moment sans place cette année-là est placé où la date le demande. */
    public UUID findOrCreate(UUID ws, Facts.D d) {
        if (d == null || d.year() == null) return null;
        if (d.label() == null || d.label().isBlank()) return plain(ws, d.bookId(), d.year());
        return moments.place(ws, d.bookId(), d.year(), d.label(), d.placeAfter(), Boolean.TRUE.equals(d.atStart()), d.ordinal()).id();
    }

    /** Date sans moment (« 2007 » seul), propre au tome indiqué. */
    private UUID plain(UUID ws, UUID bookId, int year) {
        String find = "select id from narrative_dates where workspace_id = :w and year = :y and label is null and book_id is not distinct from cast(:b as uuid)";
        var existing = jdbc.sql(find).param("w", ws).param("y", year).param("b", bookId).query(UUID.class).optional();
        if (existing.isPresent()) return existing.get();
        UUID id = UUID.randomUUID();
        // Deux requêtes simultanées pour la même date : la seconde ne crée rien et relit la première (index unique expression)
        int created = jdbc.sql("insert into narrative_dates(id, workspace_id, book_id, year, precision, label, ordinal, sort_key) values (:i,:w,:b,:y,'ANNEE',null,0,:k) on conflict do nothing")
                .param("i", id).param("w", ws).param("b", bookId).param("y", year).param("k", year * 10000).update();
        return created == 0 ? jdbc.sql(find).param("w", ws).param("y", year).param("b", bookId).query(UUID.class).single() : id;
    }
}
