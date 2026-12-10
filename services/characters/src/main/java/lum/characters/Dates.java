package lum.characters;

import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Dates narratives partielles : on ne fabrique jamais de jour ni de mois qui ne sont pas connus. */
@Component
public class Dates {
    private final JdbcClient jdbc;

    public Dates(JdbcClient jdbc) { this.jdbc = jdbc; }

    /** Trouve ou crée la date (année + libellé). @return null si l'année est inconnue. */
    public UUID findOrCreate(UUID ws, Integer year, String label, Integer ordinal) {
        if (year == null) return null;
        String lbl = label == null || label.isBlank() ? null : label.strip();
        var existing = jdbc.sql("select id from narrative_dates where workspace_id = :w and year = :y and coalesce(label,'') = coalesce(:l,'')")
                .param("w", ws).param("y", year).param("l", lbl).query(UUID.class).optional();
        if (existing.isPresent()) return existing.get();
        int ord = ordinal == null ? 0 : ordinal;
        UUID id = UUID.randomUUID();
        jdbc.sql("insert into narrative_dates(id, workspace_id, year, precision, label, ordinal, sort_key) values (:i,:w,:y,:p,:l,:o,:k)")
                .param("i", id).param("w", ws).param("y", year).param("p", lbl == null ? "ANNEE" : "PERIODE")
                .param("l", lbl).param("o", ord).param("k", year * 10000 + ord).update();
        return id;
    }
}
