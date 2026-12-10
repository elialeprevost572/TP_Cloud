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

    public Defaults(JdbcClient jdbc) { this.jdbc = jdbc; }

    /** Codes de l'échelle par défaut dans l'ordre croissant : D-, D, D+, C-, ..., S-, S, S+, X. */
    public static List<String> defaultRankCodes() {
        var out = new java.util.ArrayList<String>();
        for (String l : RANK_LETTERS) { out.add(l + "-"); out.add(l); out.add(l + "+"); }
        out.add("X");
        return out;
    }

    public UUID rankingSystem(UUID ws) {
        var id = jdbc.sql("select id from ranking_systems where workspace_id = :w and is_default").param("w", ws).query(UUID.class).optional();
        if (id.isPresent()) return id.get();
        UUID sys = UUID.randomUUID();
        jdbc.sql("insert into ranking_systems(id, workspace_id, name, is_default) values (:i,:w,'Échelle par défaut',true)")
                .param("i", sys).param("w", ws).update();
        int pos = 10;
        for (String code : defaultRankCodes()) {
            jdbc.sql("insert into ranks(id, ranking_system_id, code, position) values (:i,:s,:c,:p)")
                    .param("i", UUID.randomUUID()).param("s", sys).param("c", code).param("p", pos).update();
            pos += 10;
        }
        return sys;
    }

    public UUID statSystem(UUID ws) {
        var id = jdbc.sql("select id from stat_systems where workspace_id = :w and is_default").param("w", ws).query(UUID.class).optional();
        if (id.isPresent()) return id.get();
        UUID sys = UUID.randomUUID();
        // max_value null : aucun plafond (certains personnages dépassent 100)
        jdbc.sql("insert into stat_systems(id, workspace_id, name, min_value, max_value, is_default) values (:i,:w,'Bingo Book',0,null,true)")
                .param("i", sys).param("w", ws).update();
        int pos = 1;
        for (String[] s : STATS) {
            jdbc.sql("insert into stat_indicators(id, stat_system_id, code, label, position) values (:i,:s,:c,:l,:p)")
                    .param("i", UUID.randomUUID()).param("s", sys).param("c", s[0]).param("l", s[1]).param("p", pos++).update();
        }
        return sys;
    }

    public UUID rankId(UUID ws, String code) {
        UUID sys = rankingSystem(ws);
        return jdbc.sql("select id from ranks where ranking_system_id = :s and code = :c").param("s", sys).param("c", code)
                .query(UUID.class).optional().orElse(null);
    }

    /** Ajoute un rang inconnu à la fin de l'échelle par défaut (l'utilisateur pourra le déplacer). */
    public UUID addRank(UUID ws, String code) {
        UUID sys = rankingSystem(ws);
        UUID id = UUID.randomUUID();
        jdbc.sql("insert into ranks(id, ranking_system_id, code, position) values (:i,:s,:c,(select coalesce(max(position),0)+10 from ranks where ranking_system_id = :s))")
                .param("i", id).param("s", sys).param("c", code).update();
        return id;
    }
}
