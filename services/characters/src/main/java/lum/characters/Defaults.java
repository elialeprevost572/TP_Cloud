package lum.characters;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Échelle de rangs et système de statistiques par défaut d'un espace de travail, créés à la demande. */
@Component
public class Defaults {
    public static final List<String> RANK_LETTERS = List.of("D", "C", "B", "A", "S");
    public static final List<String[]> STATS = List.of(
            new String[]{"FOR", "Force"}, new String[]{"VIT", "Vitesse"}, new String[]{"TEC", "Technique"},
            new String[]{"POU", "Pouvoir"}, new String[]{"END", "Endurance"});

    private final JdbcClient jdbc;

    private final CatalogStructure catalog;

    public Defaults(JdbcClient jdbc, CatalogStructure catalog) {
        this.jdbc = jdbc;
        this.catalog = catalog;
    }

    /** Codes de l'échelle par défaut dans l'ordre croissant : D-, D, D+, C-, ..., S-, S, S+, X. */
    public static List<String> defaultRankCodes() {
        var out = new java.util.ArrayList<String>();
        for (String l : RANK_LETTERS) { out.add(l + "-"); out.add(l); out.add(l + "+"); }
        out.add("X");
        return out;
    }

    /**
     * Échelle de rangs par défaut de l'espace, créée à la première demande. La création est une seule instruction SQL
     * (système et rangs ensemble) protégée par un index d'unicité : plusieurs requêtes simultanées sur un espace neuf
     * n'en créent qu'une, et personne ne voit un système sans ses rangs.
     */
    public UUID rankingSystem(UUID ws) {
        return existing("ranking_systems", ws).orElseGet(() -> {
            StringBuilder codes = new StringBuilder();
            int pos = 10;
            for (String code : defaultRankCodes()) { codes.append(codes.length() == 0 ? "" : ",").append("('").append(code).append("',").append(pos).append(')'); pos += 10; }
            jdbc.sql("""
                    with s as (
                      insert into ranking_systems(id, workspace_id, name, is_default) values (:i, :w, 'Échelle par défaut', true)
                      on conflict do nothing returning id)
                    insert into ranks(id, ranking_system_id, code, position)
                    select gen_random_uuid(), s.id, c.code, c.pos from s, (values %s) as c(code, pos)
                    """.formatted(codes)).param("i", UUID.randomUUID()).param("w", ws).update();
            return existing("ranking_systems", ws).orElseThrow();
        });
    }

    /** Système de statistiques par défaut (FOR, VIT, TEC, POU, END), sans plafond. Même principe de création atomique. */
    public UUID statSystem(UUID ws) {
        return existing("stat_systems", ws).orElseGet(() -> {
            StringBuilder inds = new StringBuilder();
            int pos = 1;
            for (String[] st : STATS) { inds.append(inds.length() == 0 ? "" : ",").append("('").append(st[0]).append("','").append(st[1]).append("',").append(pos++).append(')'); }
            // max_value null : aucun plafond (certains personnages dépassent 100)
            jdbc.sql("""
                    with s as (
                      insert into stat_systems(id, workspace_id, name, min_value, max_value, is_default) values (:i, :w, 'Bingo Book', 0, null, true)
                      on conflict do nothing returning id)
                    insert into stat_indicators(id, stat_system_id, code, label, position)
                    select gen_random_uuid(), s.id, c.code, c.label, c.pos from s, (values %s) as c(code, label, pos)
                    """.formatted(inds)).param("i", UUID.randomUUID()).param("w", ws).update();
            return existing("stat_systems", ws).orElseThrow();
        });
    }

    /** Le système par défaut de l'espace, s'il existe (les noms de table viennent du code, jamais d'une requête). */
    private java.util.Optional<UUID> existing(String table, UUID ws) {
        return jdbc.sql("select id from " + table + " where workspace_id = :w and is_default").param("w", ws).query(UUID.class).optional();
    }

    // ---- Échelles propres à une série ou à un tome

    static final String RANKING = "ranking", STATS_KIND = "stats";

    private static String table(String kind) {
        return switch (kind) {
            case RANKING -> "ranking_systems";
            case STATS_KIND -> "stat_systems";
            default -> throw new IllegalArgumentException(kind);
        };
    }

    private UUID global(String kind, UUID ws) {
        return kind.equals(RANKING) ? rankingSystem(ws) : statSystem(ws);
    }

    /** Série d'un tome : le catalog la connaît ; à défaut, les rattachements des personnages au tome. */
    public UUID seriesOf(UUID ws, UUID bookId) {
        if (bookId == null) return null;
        var b = catalog.load(ws).books().get(bookId);
        if (b != null) return b.seriesId();
        return jdbc.sql("select series_id from character_books where workspace_id = :w and book_id = :b and series_id is not null limit 1")
                .param("w", ws).param("b", bookId).query(UUID.class).optional().orElse(null);
    }

    /** Système propre à ce périmètre exact (tome si bookId, sinon série si seriesId), s'il a été personnalisé. */
    public java.util.Optional<UUID> own(String kind, UUID ws, UUID seriesId, UUID bookId) {
        if (bookId == null && seriesId == null) return java.util.Optional.of(global(kind, ws));
        return jdbc.sql("select id from " + table(kind) + " where workspace_id = :w and not is_default and book_id is not distinct from cast(:b as uuid) and series_id is not distinct from cast(:s as uuid)")
                .param("w", ws).param("b", bookId).param("s", bookId == null ? seriesId : null).query(UUID.class).optional();
    }

    /** Système qui s'applique : celui du tome, sinon celui de sa série, sinon l'échelle globale. */
    public UUID effective(String kind, UUID ws, UUID seriesId, UUID bookId) {
        if (bookId != null) {
            var book = own(kind, ws, null, bookId);
            if (book.isPresent()) return book.get();
            UUID series = seriesId != null ? seriesId : seriesOf(ws, bookId);
            if (series != null) { var s = own(kind, ws, series, null); if (s.isPresent()) return s.get(); }
        } else if (seriesId != null) {
            var s = own(kind, ws, seriesId, null);
            if (s.isPresent()) return s.get();
        }
        return global(kind, ws);
    }

    /** D'où vient le système qui s'applique : GLOBAL, SERIES ou BOOK. */
    public String source(String kind, UUID ws, UUID seriesId, UUID bookId) {
        UUID id = effective(kind, ws, seriesId, bookId);
        var row = jdbc.sql("select series_id, book_id from " + table(kind) + " where id = :i").param("i", id).query().singleRow();
        return row.get("book_id") != null ? "BOOK" : row.get("series_id") != null ? "SERIES" : "GLOBAL";
    }

    /** Personnalise le périmètre : crée une copie du système dont il hérite (rangs ou indicateurs, avec les limites). Idempotent. */
    public UUID customize(String kind, UUID ws, UUID seriesId, UUID bookId) {
        var existing = own(kind, ws, seriesId, bookId);
        if (existing.isPresent()) return existing.get();
        UUID parent = bookId != null ? effective(kind, ws, seriesId, null) : global(kind, ws);
        if (bookId != null && seriesId == null) parent = effective(kind, ws, seriesOf(ws, bookId), null);
        UUID id = UUID.randomUUID();
        UUID book = bookId, series = bookId == null ? seriesId : null;
        if (kind.equals(RANKING)) {
            jdbc.sql("insert into ranking_systems(id, workspace_id, name, is_default, series_id, book_id) select :i, :w, name, false, :s, :b from ranking_systems where id = :p")
                    .param("i", id).param("w", ws).param("s", series).param("b", book).param("p", parent).update();
            jdbc.sql("insert into ranks(id, ranking_system_id, code, position, description) select gen_random_uuid(), :i, code, position, description from ranks where ranking_system_id = :p")
                    .param("i", id).param("p", parent).update();
        } else {
            jdbc.sql("insert into stat_systems(id, workspace_id, name, min_value, max_value, is_default, series_id, book_id) select :i, :w, name, min_value, max_value, false, :s, :b from stat_systems where id = :p")
                    .param("i", id).param("w", ws).param("s", series).param("b", book).param("p", parent).update();
            jdbc.sql("insert into stat_indicators(id, stat_system_id, code, label, position) select gen_random_uuid(), :i, code, label, position from stat_indicators where stat_system_id = :p")
                    .param("i", id).param("p", parent).update();
        }
        return id;
    }

    /** Supprime la personnalisation (retour à l'échelle héritée) ; refusé si des rangs ou relevés l'utilisent encore. */
    public void removeOverride(String kind, UUID ws, UUID seriesId, UUID bookId) {
        if (bookId == null && seriesId == null) throw lum.common.ApiException.badRequest("L'échelle globale ne se supprime pas");
        var sys = own(kind, ws, seriesId, bookId);
        if (sys.isEmpty()) return;
        long used = kind.equals(RANKING)
                ? jdbc.sql("select (select count(*) from character_rank_history h join ranks r on r.id = h.rank_id where r.ranking_system_id = :s) + (select count(*) from stat_snapshots n join ranks r on r.id = n.observed_rank_id where r.ranking_system_id = :s)")
                        .param("s", sys.get()).query(Long.class).single()
                : jdbc.sql("select count(*) from stat_snapshots where stat_system_id = :s").param("s", sys.get()).query(Long.class).single();
        if (used > 0) throw new lum.common.ApiException(org.springframework.http.HttpStatus.CONFLICT, "Cette échelle est utilisée (" + used + " rang(s) ou relevé(s)) : supprimez-les d'abord.");
        if (kind.equals(RANKING)) jdbc.sql("delete from ranks where ranking_system_id = :s").param("s", sys.get()).update();
        else jdbc.sql("delete from stat_indicators where stat_system_id = :s").param("s", sys.get()).update();
        jdbc.sql("delete from " + table(kind) + " where id = :s").param("s", sys.get()).update();
    }

    /** Rang du tome portant ce code (échelle du tome, de sa série ou globale). */
    public UUID rankId(UUID ws, UUID bookId, String code) {
        UUID sys = effective(RANKING, ws, null, bookId);
        return jdbc.sql("select id from ranks where ranking_system_id = :s and code = :c").param("s", sys).param("c", code)
                .query(UUID.class).optional().orElse(null);
    }

    /** Ajoute un rang inconnu à la fin de l'échelle qui s'applique au tome (l'utilisateur pourra le déplacer). */
    public UUID addRank(UUID ws, UUID bookId, String code) {
        UUID sys = effective(RANKING, ws, null, bookId);
        UUID id = UUID.randomUUID();
        jdbc.sql("insert into ranks(id, ranking_system_id, code, position) values (:i,:s,:c,(select coalesce(max(position),0)+10 from ranks where ranking_system_id = :s))")
                .param("i", id).param("s", sys).param("c", code).update();
        return id;
    }

    public UUID rankId(UUID ws, String code) { return rankId(ws, null, code); }

    public UUID addRank(UUID ws, String code) { return addRank(ws, null, code); }
}
