package lum.characters;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;

/**
 * Une page de fiche lance plusieurs requêtes en même temps sur un espace tout neuf : l'échelle de rangs et le système de
 * statistiques par défaut ne doivent être créés qu'une fois, sans quoi toutes les fiches de l'espace plantent ensuite.
 */
class DefaultsRaceTest extends ApiTestSupport {

    @Test
    void lesSystemesParDefautNeSontCreesQuUneFoisSousCharge() throws Exception {
        for (int round = 0; round < 3; round++) {
            var a = newAccount();
            int threads = 16;
            ExecutorService pool = Executors.newFixedThreadPool(threads);
            CountDownLatch go = new CountDownLatch(1);
            List<Future<Integer>> results = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                String path = switch (i % 3) { case 0 -> "/ranking/ranks"; case 1 -> "/stats/system"; default -> "/ranking/ranks"; };
                Callable<Integer> call = () -> { go.await(); return get(a, path).status(); };
                results.add(pool.submit(call));
            }
            go.countDown();
            for (var f : results) assertEquals(200, f.get(), "toutes les requêtes simultanées réussissent");
            pool.shutdown();

            UUID w = a.workspaceId();
            assertEquals(1L, jdbc.sql("select count(*) from ranking_systems where workspace_id = :w and is_default").param("w", w).query(Long.class).single());
            assertEquals(1L, jdbc.sql("select count(*) from stat_systems where workspace_id = :w and is_default").param("w", w).query(Long.class).single());
            assertEquals(16L, jdbc.sql("select count(*) from ranks r join ranking_systems s on s.id = r.ranking_system_id where s.workspace_id = :w").param("w", w).query(Long.class).single(),
                    "l'échelle complète (D- à X) existe une seule fois");
            assertEquals(5L, jdbc.sql("select count(*) from stat_indicators i join stat_systems s on s.id = i.stat_system_id where s.workspace_id = :w").param("w", w).query(Long.class).single());
        }
    }
}
