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
 * Moments de l'année, propres à chaque tome : « 2007 — Bataille de Manhattan » du tome 1 et celle du tome 2 sont deux dates distinctes,
 * chacune avec sa place dans l'année. Sans tome (bookId vide), on retrouve la bibliothèque globale des données antérieures.
 * La bibliothèque d'un tome ne contient que des noms ; l'ordre se règle année par année (l'ordinal de la date).
 */
@Service
public class MomentService {

    public record Moment(UUID id, String label) {}
    public record Placed(UUID id, int year, String label, int ordinal) {}

    static final int MAX = 9000;
    private static final String BOOK = "book_id is not distinct from cast(:b as uuid)";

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

    public Moment byLabel(UUID w, UUID book, String label) {
        return jdbc.sql("select id, label from moments where workspace_id = :w and " + BOOK + " and lower(label) = lower(:l)").param("w", w).param("b", book).param("l", label.strip())
                .query(Moment.class).optional().orElse(null);
    }

    /** Nom canonique d'un moment dans ce tome (créé s'il n'existe pas encore). */
    public String ensureName(UUID w, UUID book, String label) {
        String l = clean(label);
        Moment existing = byLabel(w, book, l);
        if (existing != null) return existing.label();
        jdbc.sql("insert into moments(id, workspace_id, book_id, label) values (:i,:w,:b,:l) on conflict do nothing").param("i", UUID.randomUUID()).param("w", w).param("b", book).param("l", l).update();
        return byLabel(w, book, l).label();
    }

    public Moment createName(UUID w, UUID book, String label) {
        String l = clean(label);
        if (byLabel(w, book, l) != null) throw new ApiException(HttpStatus.CONFLICT, "Le moment « " + l + " » existe déjà dans ce tome");
        UUID id = UUID.randomUUID();
        jdbc.sql("insert into moments(id, workspace_id, book_id, label) values (:i,:w,:b,:l)").param("i", id).param("w", w).param("b", book).param("l", l).update();
        return new Moment(id, l);
    }

    public List<Map<String, Object>> list(UUID w, UUID book) {
        orphans.purge(w);
        return jdbc.sql("""
                select m.id, m.label,
                       (select count(*) from narrative_dates d where d.workspace_id = m.workspace_id and d.book_id is not distinct from m.book_id and lower(d.label) = lower(m.label)) as usage,
                       (select count(distinct d.year) from narrative_dates d where d.workspace_id = m.workspace_id and d.book_id is not distinct from m.book_id and lower(d.label) = lower(m.label)) as years
                from moments m where m.workspace_id = :w and m.book_id is not distinct from cast(:b as uuid) order by lower(m.label)
                """).param("w", w).param("b", book).query().listOfRows();
    }

    private Map<String, Object> row(UUID w, UUID id) {
        var rows = jdbc.sql("select id, label, book_id from moments where id = :i and workspace_id = :w").param("i", id).param("w", w).query().listOfRows();
        if (rows.isEmpty()) throw ApiException.notFound("Moment");
        return rows.get(0);
    }

    public void rename(UUID w, UUID id, String label) {
        String l = clean(label);
        var current = row(w, id);
        UUID book = (UUID) current.get("book_id");
        Moment clash = byLabel(w, book, l);
        if (clash != null && !clash.id().equals(id)) throw new ApiException(HttpStatus.CONFLICT, "Le moment « " + l + " » existe déjà dans ce tome");
        jdbc.sql("update moments set label = :l where id = :i").param("l", l).param("i", id).update();
        jdbc.sql("update narrative_dates set label = :l where workspace_id = :w and " + BOOK + " and lower(label) = lower(:old)").param("l", l).param("w", w).param("b", book).param("old", current.get("label")).update();
    }

    public void delete(UUID w, UUID id, boolean force) {
        orphans.purge(w);
        var m = row(w, id);
        UUID book = (UUID) m.get("book_id");
        List<UUID> dates = jdbc.sql("select id from narrative_dates where workspace_id = :w and " + BOOK + " and lower(label) = lower(:l)").param("w", w).param("b", book).param("l", m.get("label")).query(UUID.class).list();
        if (!dates.isEmpty()) {
            var refs = orphans.references(dates);
            if (!force) throw new ApiException(HttpStatus.CONFLICT, "Le moment « " + m.get("label") + " » est encore utilisé par : " + orphans.describe(refs)
                    + ". Modifiez-les d'abord, ou forcez la suppression.");
            orphans.release(dates);
            jdbc.sql("delete from narrative_dates where id in (:ids)").param("ids", dates).update();
        }
        jdbc.sql("delete from moments where id = :i").param("i", id).update();
    }

    // ---- Ordre dans une année

    public List<Placed> yearRows(UUID w, UUID book, int year) {
        return jdbc.sql("select id, year, label, ordinal from narrative_dates where workspace_id = :w and " + BOOK + " and year = :y and label is not null order by ordinal, lower(label)")
                .param("w", w).param("b", book).param("y", year).query(Placed.class).list();
    }

    public List<Integer> years(UUID w, UUID book) {
        orphans.purge(w);
        return jdbc.sql("select distinct year from narrative_dates where workspace_id = :w and " + BOOK + " and label is not null order by year").param("w", w).param("b", book).query(Integer.class).list();
    }

    /**
     * Date (tome, année, moment) : renvoyée telle quelle si elle existe ; sinon créée à la place demandée de cette année
     * (juste après `afterLabel`, au début, ou à la fin par défaut). `explicitOrdinal` impose l'ordre (clients de l'API).
     */
    public Placed place(UUID w, UUID book, int year, String label, String afterLabel, boolean atStart, Integer explicitOrdinal) {
        String l = ensureName(w, book, label);
        String find = "select id, year, label, ordinal from narrative_dates where workspace_id = :w and " + BOOK + " and year = :y and lower(label) = lower(:l)";
        var existing = jdbc.sql(find).param("w", w).param("b", book).param("y", year).param("l", l).query(Placed.class).optional();
        if (existing.isPresent()) return existing.get();
        List<Placed> rows = yearRows(w, book, year);
        int ordinal;
        if (explicitOrdinal != null && explicitOrdinal >= 1 && explicitOrdinal < MAX && rows.stream().noneMatch((r) -> r.ordinal() == explicitOrdinal)) ordinal = explicitOrdinal;
        else ordinal = ordinalAt(rows, indexAfter(rows, afterLabel, atStart));
        UUID id = UUID.randomUUID();
        int n = jdbc.sql("""
                insert into narrative_dates(id, workspace_id, book_id, year, precision, label, ordinal, sort_key) values (:i,:w,:b,:y,'PERIODE',:l,:o,:k) on conflict do nothing
                """).param("i", id).param("w", w).param("b", book).param("y", year).param("l", l).param("o", ordinal).param("k", year * 10000 + ordinal).update();
        if (n == 0) return jdbc.sql(find).param("w", w).param("b", book).param("y", year).param("l", l).query(Placed.class).single();
        return new Placed(id, year, l, ordinal);
    }

    /** Déplace une date dans son année : juste après `afterId` ou au début. */
    public Placed move(UUID w, UUID dateId, UUID afterId, boolean atStart) {
        var cur = jdbc.sql("select id, year, label, ordinal, book_id from narrative_dates where id = :i and workspace_id = :w and label is not null").param("i", dateId).param("w", w).query().listOfRows();
        if (cur.isEmpty()) throw ApiException.notFound("Date");
        int year = ((Number) cur.get(0).get("year")).intValue();
        UUID book = (UUID) cur.get(0).get("book_id");
        if (afterId != null && afterId.equals(dateId)) throw ApiException.badRequest("Un moment ne peut pas être placé après lui-même");
        List<Placed> others = new ArrayList<>(yearRows(w, book, year));
        others.removeIf((r) -> r.id().equals(dateId));
        int index = atStart ? 0 : others.size();
        if (!atStart && afterId != null) {
            index = -1;
            for (int i = 0; i < others.size(); i++) if (others.get(i).id().equals(afterId)) index = i + 1;
            if (index < 0) throw ApiException.badRequest("Le moment de référence n'est pas dans la même année et le même tome");
        }
        int ordinal = ordinalAt(others, index);
        setOrdinal(dateId, year, ordinal);
        return new Placed(dateId, year, (String) cur.get(0).get("label"), ordinal);
    }

    /** Date narrative d'un chapitre (stockée côté catalog) : créée dans le tome du chapitre et épinglée pour garder son ordre dans l'année. */
    public Placed resolveForChapter(UUID w, UUID book, int year, String label, String afterLabel, boolean atStart) {
        if (label == null || label.isBlank()) return null;
        Placed p = place(w, book, year, label, afterLabel, atStart, null);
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
