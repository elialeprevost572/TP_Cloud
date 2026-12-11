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

    /** Trouve ou crée la date. Un moment inconnu de cette année y est placé là où la date le demande (après tel moment, au début, ou à la fin). */
    public UUID findOrCreate(UUID ws, Facts.D d) {
        if (d == null || d.year() == null) return null;
        if (d.label() == null || d.label().isBlank()) return findOrCreate(ws, d.year(), null, d.ordinal());
        return moments.place(ws, d.year(), d.label(), d.placeAfter(), Boolean.TRUE.equals(d.atStart()), d.ordinal()).id();
    }

    /** Trouve ou crée la date (année + libellé). @return null si l'année est inconnue. */
    public UUID findOrCreate(UUID ws, Integer year, String label, Integer ordinal) {
        if (year == null) return null;
        if (label != null && !label.isBlank()) return moments.place(ws, year, label, null, false, ordinal).id();
        var existing = jdbc.sql("select id from narrative_dates where workspace_id = :w and year = :y and label is null")
                .param("w", ws).param("y", year).query(UUID.class).optional();
        if (existing.isPresent()) return existing.get();
        UUID id = UUID.randomUUID();
        // Deux requêtes simultanées pour la même date : la seconde ne crée rien et relit la première (index unique expression)
        int created = jdbc.sql("insert into narrative_dates(id, workspace_id, year, precision, label, ordinal, sort_key) values (:i,:w,:y,'ANNEE',null,0,:k) on conflict do nothing")
                .param("i", id).param("w", ws).param("y", year).param("k", year * 10000).update();
        if (created == 0) {
            return jdbc.sql("select id from narrative_dates where workspace_id = :w and year = :y and label is null").param("w", ws).param("y", year).query(UUID.class).single();
        }
        return id;
    }
}
