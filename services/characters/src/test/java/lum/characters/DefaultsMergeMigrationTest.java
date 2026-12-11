package lum.characters;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import lum.common.testing.RequiresDocker;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * Réparation V6 sur une base qui contient déjà des doublons (comme celle d'un utilisateur touché par le bug) :
 * rien n'est perdu, tout ce qui référençait un doublon est rattaché au système conservé.
 */
@RequiresDocker
class DefaultsMergeMigrationTest {

    @Test
    void lesDoublonsSontFusionnesSansPerdreDeDonnees() {
        try (var pg = new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();
            var ds = new DriverManagerDataSource(pg.getJdbcUrl(), pg.getUsername(), pg.getPassword());
            var db = new JdbcTemplate(ds);
            Flyway.configure().dataSource(ds).schemas("characters").defaultSchema("characters").target("5").load().migrate();

            UUID w = UUID.randomUUID(), c = UUID.randomUUID(), date = UUID.randomUUID();
            UUID r1 = UUID.randomUUID(), r2 = UUID.randomUUID();
            UUID r1d = UUID.randomUUID(), r2d = UUID.randomUUID(), r2b = UUID.randomUUID(), r2z = UUID.randomUUID();
            String p = "characters.";
            db.update("insert into " + p + "characters(id, workspace_id, display_name, normalized_name) values (?,?,?,?)", c, w, "Connor", "connor");
            db.update("insert into " + p + "narrative_dates(id, workspace_id, year, precision, ordinal, sort_key) values (?,?,2007,'ANNEE',0,20070000)", date, w);
            // deux échelles « par défaut » ; la seconde est la plus utilisée et possède en plus un rang « Z »
            for (UUID s : new UUID[] {r1, r2}) db.update("insert into " + p + "ranking_systems(id, workspace_id, name, is_default) values (?,?,'Échelle',true)", s, w);
            db.update("insert into " + p + "ranks(id, ranking_system_id, code, position) values (?,?,'D',10)", r1d, r1);
            db.update("insert into " + p + "ranks(id, ranking_system_id, code, position) values (?,?,'D',10)", r2d, r2);
            db.update("insert into " + p + "ranks(id, ranking_system_id, code, position) values (?,?,'B',20)", r2b, r2);
            db.update("insert into " + p + "ranks(id, ranking_system_id, code, position) values (?,?,'Z',30)", r2z, r2);
            db.update("insert into " + p + "character_rank_history(id, workspace_id, character_id, rank_id, date_id) values (?,?,?,?,?)", UUID.randomUUID(), w, c, r1d, date);
            db.update("insert into " + p + "character_rank_history(id, workspace_id, character_id, rank_id, date_id) values (?,?,?,?,?)", UUID.randomUUID(), w, c, r2b, date);
            db.update("insert into " + p + "character_rank_history(id, workspace_id, character_id, rank_id, date_id) values (?,?,?,?,?)", UUID.randomUUID(), w, c, r2z, date);

            // deux systèmes de statistiques « par défaut », un relevé dans chacun
            UUID s1 = UUID.randomUUID(), s2 = UUID.randomUUID(), i1 = UUID.randomUUID(), i2 = UUID.randomUUID(), i2x = UUID.randomUUID();
            for (UUID s : new UUID[] {s1, s2}) db.update("insert into " + p + "stat_systems(id, workspace_id, name, min_value, max_value, is_default) values (?,?,'Bingo',0,null,true)", s, w);
            db.update("insert into " + p + "stat_indicators(id, stat_system_id, code, label, position) values (?,?,'FOR','Force',1)", i1, s1);
            db.update("insert into " + p + "stat_indicators(id, stat_system_id, code, label, position) values (?,?,'FOR','Force',1)", i2, s2);
            db.update("insert into " + p + "stat_indicators(id, stat_system_id, code, label, position) values (?,?,'MAG','Magie',2)", i2x, s2);
            UUID n1 = UUID.randomUUID(), n2 = UUID.randomUUID();
            db.update("insert into " + p + "stat_snapshots(id, workspace_id, character_id, stat_system_id, date_id, observed_rank_id) values (?,?,?,?,?,?)", n1, w, c, s1, date, null);
            db.update("insert into " + p + "stat_snapshots(id, workspace_id, character_id, stat_system_id, date_id, observed_rank_id) values (?,?,?,?,?,?)", n2, w, c, s2, date, r2z);
            db.update("insert into " + p + "stat_values(snapshot_id, indicator_id, value) values (?,?,50)", n1, i1);
            db.update("insert into " + p + "stat_values(snapshot_id, indicator_id, value) values (?,?,70)", n2, i2);
            db.update("insert into " + p + "stat_values(snapshot_id, indicator_id, value) values (?,?,9)", n2, i2x);

            Flyway.configure().dataSource(ds).schemas("characters").defaultSchema("characters").load().migrate();

            assertEquals(1L, db.queryForObject("select count(*) from " + p + "ranking_systems where workspace_id = ? and is_default", Long.class, w));
            assertEquals(1L, db.queryForObject("select count(*) from " + p + "stat_systems where workspace_id = ? and is_default", Long.class, w));
            UUID keeperRanks = db.queryForObject("select id from " + p + "ranking_systems where workspace_id = ?", UUID.class, w);
            assertEquals(3L, db.queryForObject("select count(*) from " + p + "ranks where ranking_system_id = ?", Long.class, keeperRanks), "D, B et Z, une seule fois chacun");
            assertEquals(3L, db.queryForObject("select count(*) from " + p + "character_rank_history h join " + p + "ranks r on r.id = h.rank_id where r.ranking_system_id = ?", Long.class, keeperRanks),
                    "les trois entrées d'historique pointent vers l'échelle conservée");
            assertEquals(keeperRanks, db.queryForObject("select r.ranking_system_id from " + p + "stat_snapshots s join " + p + "ranks r on r.id = s.observed_rank_id where s.id = ?", UUID.class, n2));

            UUID keeperStats = db.queryForObject("select id from " + p + "stat_systems where workspace_id = ?", UUID.class, w);
            assertEquals(2L, db.queryForObject("select count(*) from " + p + "stat_snapshots where stat_system_id = ?", Long.class, keeperStats), "les deux relevés sont conservés");
            assertEquals(2L, db.queryForObject("select count(*) from " + p + "stat_indicators where stat_system_id = ?", Long.class, keeperStats), "FOR et MAG, une seule fois");
            assertEquals(3L, db.queryForObject("select count(*) from " + p + "stat_values v join " + p + "stat_indicators i on i.id = v.indicator_id where i.stat_system_id = ?", Long.class, keeperStats),
                    "les trois valeurs sont conservées et rattachées au système conservé");
            assertEquals(70, db.queryForObject("select value::int from " + p + "stat_values v join " + p + "stat_indicators i on i.id = v.indicator_id where v.snapshot_id = ? and i.code = 'FOR'", Integer.class, n2));

            // le doublon ne peut plus revenir
            var error = assertThrows(Exception.class, () -> db.update("insert into " + p + "ranking_systems(id, workspace_id, name, is_default) values (?,?,'Autre',true)", UUID.randomUUID(), w));
            assertTrue(error.getMessage().contains("ranking_systems_one_default"), error.getMessage());
        }
    }
}
