package lum.characters;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Étude d'une période (un tome, une partie, un chapitre) : rangs, relevés et événements limités à ses dates. */
class PeriodApiTest extends ApiTestSupport {

    private void snapshot(Account a, UUID c, int year, String label, String event) {
        Map<String, Object> date = new HashMap<>();
        date.put("year", year);
        if (label != null) date.put("label", label);
        Map<String, Object> body = new HashMap<>();
        body.put("date", date);
        body.put("values", Map.of("FOR", 50 + year - 2000));
        if (event != null) body.put("eventName", event);
        assertEquals(201, post(a, "/" + c + "/snapshots", body).status());
    }

    @SuppressWarnings("unchecked")
    private List<Integer> years(Map<String, Object> stats) {
        return ((List<Map<String, Object>>) stats.get("snapshots")).stream().map((s) -> ((Number) ((Map<String, Object>) s.get("date")).get("year")).intValue()).toList();
    }

    @SuppressWarnings("unchecked")
    @Test
    void relevesRangsEtEvenementsParPeriode() {
        var a = newAccount();
        UUID c = post(a, "", Map.of("displayName", "Connor")).id();
        snapshot(a, c, 2006, null, "Arrivée au camp");
        snapshot(a, c, 2007, "Début d'été", "Arrivée au camp");
        snapshot(a, c, 2007, "Fin d'été", null);
        snapshot(a, c, 2008, null, null);
        for (var rank : List.of(Map.of("code", "C", "year", 2006), Map.of("code", "B", "year", 2007), Map.of("code", "A", "year", 2008)))
            assertEquals(201, post(a, "/" + c + "/ranks", Map.of("code", rank.get("code"), "date", Map.of("year", rank.get("year")))).status());

        assertEquals(List.of(2006, 2007, 2007, 2008), years(get(a, "/" + c + "/statistics").map()));
        // Tome daté « 2007 » (sans moment) : toute l'année 2007
        assertEquals(List.of(2007, 2007), years(get(a, "/" + c + "/statistics?key_from=20070000&key_to=20070000").map()));
        // Tome qui commence au début d'été 2007 : le relevé de 2006 et celui de 2007 antérieur au moment sont écartés
        var from = get(a, "/" + c + "/statistics?key_from=" + (20070000 + 1)).map();
        assertEquals(List.of(2007, 2007, 2008), years(from));

        // Événements et chronologie limités à la période
        assertEquals(2, get(a, "/events").list().size());
        assertEquals(1, get(a, "/events?key_from=20070000&key_to=20070000").list().size());
        assertEquals(1, get(a, "/" + c + "/timeline?key_from=20080000&key_to=20080000").list().stream().filter((t) -> "RANG".equals(t.get("kind"))).count());

        // Rangs : ceux de la période, précédés du rang atteint avant (rang de départ)
        var sheet = get(a, "/" + c + "/bingo-book?key_from=20070000&key_to=20070000").map();
        var ranks = (List<Map<String, Object>>) ((Map<String, Object>) ((Map<String, Object>) sheet.get("sections")).get("ranks")).get("history");
        assertEquals(List.of("C", "B"), ranks.stream().map((r) -> (String) r.get("code")).toList());
        assertEquals(true, ranks.get(0).get("carriedOver"));
        assertEquals("B", sheet.get("currentRank"));
        assertEquals(200, get(a, "/" + c + "/bingo-book").status());
    }

    @SuppressWarnings("unchecked")
    @Test
    void bilanDUnePeriodePourLesPersonnages() {
        var a = newAccount();
        UUID c = post(a, "", Map.of("displayName", "Connor")).id();
        UUID autre = post(a, "", Map.of("displayName", "Sans donnees")).id();
        snapshot(a, c, 2006, null, "Arrivée au camp");
        snapshot(a, c, 2007, "Début d'été", null);
        snapshot(a, c, 2008, null, null);
        for (var rank : List.of(Map.of("code", "C", "year", 2006), Map.of("code", "B", "year", 2007), Map.of("code", "A", "year", 2008)))
            assertEquals(201, post(a, "/" + c + "/ranks", Map.of("code", rank.get("code"), "date", Map.of("year", rank.get("year")))).status());

        var all = get(a, "/period-summary").map();
        assertEquals(2, ((List<?>) all.get("characters")).size(), "sans période : tous les personnages");

        var tome = get(a, "/period-summary?key_from=20070000&key_to=20070000").map();
        var rows = (List<Map<String, Object>>) tome.get("characters");
        assertEquals(1, rows.size(), "sans donnée sur la période : écarté");
        var row = rows.get(0);
        assertEquals("C", row.get("rankStart"), "rang atteint avant le tome");
        assertEquals("B", row.get("rankEnd"));
        assertEquals(1, ((Number) row.get("rankChanges")).intValue());
        assertEquals(1, ((Number) row.get("snapshotCount")).intValue());
        assertEquals(List.of("FOR", "VIT", "TEC", "POU", "END"), tome.get("indicators"));
        assertEquals(autre.toString().length(), 36);
    }

    @SuppressWarnings("unchecked")
    @Test
    void rangAuDebutEtFiltreParEvenement() {
        var a = newAccount();
        UUID c = post(a, "", Map.of("displayName", "Connor")).id();
        UUID autre = post(a, "", Map.of("displayName", "Luke")).id();
        assertEquals(201, post(a, "/" + c + "/ranks", Map.of("code", "C", "date", Map.of("year", 2007))).status());
        assertEquals(201, post(a, "/" + c + "/ranks", Map.of("code", "A", "date", Map.of("year", 2008))).status());
        snapshot(a, c, 2007, null, "Bataille");
        snapshot(a, autre, 2007, null, null);
        // Sans période : le tout premier rang est le rang de départ
        var all = ((List<Map<String, Object>>) get(a, "/period-summary").map().get("characters")).stream().filter(r -> r.get("id").equals(c.toString())).findFirst().orElseThrow();
        assertEquals("C", all.get("rankStart"));
        assertEquals("A", all.get("rankEnd"));
        // Période sans rang antérieur : le premier rang obtenu dans la période
        var in2008 = ((List<Map<String, Object>>) get(a, "/period-summary?key_from=20080000&key_to=20080000").map().get("characters")).stream().filter(r -> r.get("id").equals(c.toString())).findFirst().orElseThrow();
        assertEquals("C", in2008.get("rankStart"), "rang atteint avant la période");
        var in2007 = ((List<Map<String, Object>>) get(a, "/period-summary?key_from=20070000&key_to=20070000").map().get("characters")).stream().filter(r -> r.get("id").equals(c.toString())).findFirst().orElseThrow();
        assertEquals("C", in2007.get("rankStart"), "premier rang de la période");
        // Filtre par événement : seuls les personnages liés à l'événement
        UUID event = UUID.fromString((String) get(a, "/events").list().get(0).get("id"));
        var byEvent = (List<Map<String, Object>>) get(a, "/period-summary?eventId=" + event).map().get("characters");
        assertEquals(List.of(c.toString()), byEvent.stream().map(r -> (String) r.get("id")).toList());
    }
}
