package lum.characters;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lum.common.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Moments de l'année. La bibliothèque ne contient que des noms (« Arrivée au camp ») ; la place d'un moment dans l'année se règle année
 * par année : en 2006 il peut venir avant la bataille et en 2007 après. L'ordre est l'ordinal de la date (année + moment). L'utilisateur
 * place un moment « après » un autre moment de la même année ; le service calcule l'ordinal et renumérote l'année si l'espace manque.
 */
@Service
public class MomentService {

    public record Moment(UUID id, String label) {}
    public record Placed(UUID id, int year, String label, int ordinal) {}

    static final int MAX = 9000;

    private final JdbcClient jdbc;
    private final OrphanService orphans;

    public MomentService(JdbcClient jdbc, OrphanService orphans) {
        this.jdbc = jdbc;
        this.orphans = orphans;
    }

    // ---- Bibliothèque de noms

    private static String clean(String label) {
        if (label == null || label.isBlank()) throw ApiException.badRequest("Le nom du moment est obligatoire");
        String l = label.strip();
        if (l.length() > 100) throw ApiException.badRequest("Nom de moment trop long (100 caractères maximum)");
        return l;
    }

    public Moment byLabel(UUID w, String label) {
        return jdbc.sql("select id, label from moments where workspace_id = :w and lower(label) = lower(:l)").param("w", w).param("l", label.strip()).query(Moment.class).optional().orElse(null);
    }

    /** Nom canonique d'un moment (créé s'il n'existe pas encore). */
    public String ensureName(UUID w, String label) {
        String l = clean(label);
        Moment existing = byLabel(w, l);
        if (existing != null) return existing.label();
        jdbc.sql("insert into moments(id, workspace_id, label) values (:i,:w,:l) on conflict do nothing").param("i", UUID.randomUUID()).param("w", w).param("l", l).update();
        return byLabel(w, l).label();
    }

    public Moment createName(UUID w, String label) {
        String l = clean(label);
        if (byLabel(w, l) != null) throw new ApiException(HttpStatus.CONFLICT, "Le moment « " + l + " » existe déjà");
        UUID id = UUID.randomUUID();
        jdbc.sql("insert into moments(id, workspace_id, label) values (:i,:w,:l)").param("i", id).param("w", w).param("l", l).update();
        return new Moment(id, l);
    }

    public List<Map<String, Object>> list(UUID w) {
        orphans.purge(w);
        return jdbc.sql("""
                select m.id, m.label,
                       (select count(*) from narrative_dates d where d.workspace_id = m.workspace_id and lower(d.label) = lower(m.label)) as usage,
                       (select count(distinct d.year) from narrative_dates d where d.workspace_id = m.workspace_id and lower(d.label) = lower(m.label)) as years
                from moments m where m.workspace_id = :w order by lower(m.label)
                """).param("w", w).query().listOfRows();
    }

    public void rename(UUID w, UUID id, String label) {
        String l = clean(label);
        Moment current = jdbc.sql("select id, label from moments where id = :i and workspace_id = :w").param("i", id).param("w", w).query(Moment.class).optional()
                .orElseThrow(() -> ApiException.notFound("Moment"));
        Moment clash = byLabel(w, l);
        if (clash != null && !clash.id().equals(id)) throw new ApiException(HttpStatus.CONFLICT, "Le moment « " + l + " » existe déjà");
        jdbc.sql("update moments set label = :l where id = :i").param("l", l).param("i", id).update();
        jdbc.sql("update narrative_dates set label = :l where workspace_id = :w and lower(label) = lower(:old)").param("l", l).param("w", w).param("old", current.label()).update();
    }

    public void delete(UUID w, UUID id) {
        orphans.purge(w);
        Moment m = jdbc.sql("select id, label from moments where id = :i and workspace_id = :w").param("i", id).param("w", w).query(Moment.class).optional()
                .orElseThrow(() -> ApiException.notFound("Moment"));
        int used = jdbc.sql("select count(*) from narrative_dates where workspace_id = :w and lower(label) = lower(:l)").param("w", w).param("l", m.label()).query(Integer.class).single();
        if (used > 0) throw new ApiException(HttpStatus.CONFLICT, "Le moment « " + m.label() + " » est utilisé à " + used + " date(s) : modifiez-les d'abord.");
        jdbc.sql("delete from moments where id = :i").param("i", id).update();
    }

    // ---- Ordre dans une année

    public List<Placed> yearRows(UUID w, int year) {
        return jdbc.sql("select id, year, label, ordinal from narrative_dates where workspace_id = :w and year = :y and label is not null order by ordinal, lower(label)")
                .param("w", w).param("y", year).query(Placed.class).list();
    }

    public List<Integer> years(UUID w) {
        orphans.purge(w);
        return jdbc.sql("select distinct year from narrative_dates where workspace_id = :w and label is not null order by year").param("w", w).query(Integer.class).list();
    }

    /**
     * Date (année, moment) : renvoyée telle quelle si elle existe ; sinon créée à la place demandée de cette année
     * (juste après `afterLabel`, au début, ou à la fin par défaut). `explicitOrdinal` impose l'ordre (clients de l'API).
     */
    public Placed place(UUID w, int year, String label, String afterLabel, boolean atStart, Integer explicitOrdinal) {
        String l = ensureName(w, label);
        var existing = jdbc.sql("select id, year, label, ordinal from narrative_dates where workspace_id = :w and year = :y and lower(label) = lower(:l)")
                .param("w", w).param("y", year).param("l", l).query(Placed.class).optional();
        if (existing.isPresent()) return existing.get();
        List<Placed> rows = yearRows(w, year);
        int ordinal;
        if (explicitOrdinal != null && explicitOrdinal >= 1 && explicitOrdinal < MAX && rows.stream().noneMatch((r) -> r.ordinal() == explicitOrdinal)) ordinal = explicitOrdinal;
        else ordinal = ordinalAt(rows, indexAfter(rows, afterLabel, atStart));
        UUID id = UUID.randomUUID();
        int n = jdbc.sql("""
                insert into narrative_dates(id, workspace_id, year, precision, label, ordinal, sort_key) values (:i,:w,:y,'PERIODE',:l,:o,:k) on conflict do nothing
                """).param("i", id).param("w", w).param("y", year).param("l", l).param("o", ordinal).param("k", year * 10000 + ordinal).update();
        if (n == 0) return jdbc.sql("select id, year, label, ordinal from narrative_dates where workspace_id = :w and year = :y and lower(label) = lower(:l)")
                .param("w", w).param("y", year).param("l", l).query(Placed.class).single();
        return new Placed(id, year, l, ordinal);
    }

    /** Déplace une date dans son année : juste après `afterId` ou au début. */
    public Placed move(UUID w, UUID dateId, UUID afterId, boolean atStart) {
        Placed current = jdbc.sql("select id, year, label, ordinal from narrative_dates where id = :i and workspace_id = :w and label is not null").param("i", dateId).param("w", w)
                .query(Placed.class).optional().orElseThrow(() -> ApiException.notFound("Date"));
        if (afterId != null && afterId.equals(dateId)) throw ApiException.badRequest("Un moment ne peut pas être placé après lui-même");
        List<Placed> others = new ArrayList<>(yearRows(w, current.year()));
        others.removeIf((r) -> r.id().equals(dateId));
        int index = atStart ? 0 : others.size();
        if (!atStart && afterId != null) {
            index = -1;
            for (int i = 0; i < others.size(); i++) if (others.get(i).id().equals(afterId)) index = i + 1;
            if (index < 0) throw ApiException.badRequest("Le moment de référence n'est pas dans la même année");
        }
        int ordinal = ordinalAt(others, index);
        setOrdinal(dateId, current.year(), ordinal);
        return new Placed(dateId, current.year(), current.label(), ordinal);
    }

    /** Date narrative d'un chapitre (stockée côté catalog) : créée et épinglée pour garder son ordre dans l'année. */
    public Placed resolveForChapter(UUID w, int year, String label, String afterLabel, boolean atStart) {
        if (label == null || label.isBlank()) return null;
        Placed p = place(w, year, label, afterLabel, atStart, null);
        jdbc.sql("update narrative_dates set pinned = true where id = :i").param("i", p.id()).update();
        return p;
    }

    private static int indexAfter(List<Placed> rows, String afterLabel, boolean atStart) {
        if (atStart) return 0;
        if (afterLabel == null || afterLabel.isBlank()) return rows.size();
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).label().equalsIgnoreCase(afterLabel.strip())) return i + 1;
        return rows.size();
    }

    private void setOrdinal(UUID id, int year, int ordinal) {
        jdbc.sql("update narrative_dates set ordinal = :o, sort_key = :k where id = :i").param("o", ordinal).param("k", year * 10000 + ordinal).param("i", id).update();
    }

    /** Ordinal d'une insertion à `index` parmi `others` ; si l'espace manque, toute l'année est répartie à nouveau (l'ordre est conservé). */
    private int ordinalAt(List<Placed> others, int index) {
        int prev = index == 0 ? 0 : others.get(index - 1).ordinal();
        int next = index >= others.size() ? MAX : others.get(index).ordinal();
        if (next - prev >= 2) return prev + (next - prev) / 2;
        int n = others.size() + 1;
        int step = Math.max(1, Math.min(100, (MAX - 100) / (n + 1)));
        int newOrdinal = 0;
        for (int pos = 0; pos < n; pos++) {
            int o = step * (pos + 1);
            if (pos == index) { newOrdinal = o; continue; }
            Placed r = others.get(pos < index ? pos : pos - 1);
            setOrdinal(r.id(), r.year(), o);
        }
        return newOrdinal;
    }
}
