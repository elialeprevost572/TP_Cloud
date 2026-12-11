package lum.characters;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

/** Rangs et relevés statistiques : une valeur inconnue n'est jamais 0, les limites sont configurables, tout se corrige. */
class StatsApiTest extends ApiTestSupport {

    private UUID character(Account a) { return post(a, "", Map.of("displayName", "Edith Jackson")).id(); }

    private static Map<String, Object> date(int year) { return Map.of("year", year); }
    private static Map<String, Object> date(int year, String label, int ordinal) { return Map.of("year", year, "label", label, "ordinal", ordinal); }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> snapshots(Account a, UUID id) {
        var sections = (Map<String, Object>) get(a, "/" + id + "/bingo-book").get("sections");
        return (List<Map<String, Object>>) ((Map<String, Object>) sections.get("timeline")).get("snapshots");
    }

    private Map<String, Object> only(Account a, UUID id) {
        var list = snapshots(a, id);
        assertEquals(1, list.size());
        return list.get(0);
    }

    private static double num(Object o) { return ((Number) o).doubleValue(); }

    private UUID snapshot(Account a, UUID id, Map<String, Object> body) {
        var r = post(a, "/" + id + "/snapshots", body);
        assertEquals(201, r.status(), r.text());
        return r.id();
    }

    @Test
    void historiqueDeRangs() {
        var a = newAccount();
        UUID id = character(a);
        assertEquals(201, post(a, "/" + id + "/ranks", Map.of("code", "C", "date", date(2004))).status());
        assertEquals(201, post(a, "/" + id + "/ranks", Map.of("code", "B", "date", date(2005), "status", "PROVISOIRE", "comment", "promotion")).status());
        assertEquals(201, post(a, "/" + id + "/ranks", Map.of("code", "A", "date", date(2006, "Début d'été", 200))).status());

        var ranks = get(a, "/" + id + "/ranks").list();
        assertEquals(List.of("C", "B", "A"), ranks.stream().map(r -> r.get("code")).toList());
        assertEquals("PROVISOIRE", ranks.get(1).get("validationStatus"));
        assertEquals("A", get(a, "/" + id + "/bingo-book").get("currentRank"));
        assertEquals("B", get(a, "/" + id + "/bingo-book?view_mode=chronological&as_of=2005").get("currentRank"));
        assertEquals("C", get(a, "/" + id + "/bingo-book?view_mode=chronological&as_of=2004").get("currentRank"));

        UUID b = UUID.fromString((String) ranks.get(1).get("id"));
        UUID c = UUID.fromString((String) ranks.get(0).get("id"));
        // corriger : B devient S+ en 2007, statut confirmé
        var updated = patch(a, "/" + id + "/ranks/" + b, Map.of("code", "S+", "date", date(2007), "status", "CONFIRME"));
        assertEquals(200, updated.status(), updated.text());
        assertEquals(List.of("C", "A", "S+"), updated.list().stream().map(r -> r.get("code")).toList());
        // un même rang à la même date n'existe qu'une fois
        assertEquals(409, patch(a, "/" + id + "/ranks/" + b, Map.of("code", "A", "date", date(2006, "Début d'été", 200))).status());
        assertEquals(400, patch(a, "/" + id + "/ranks/" + b, Map.of("code", " ")).status());
        assertEquals(400, patch(a, "/" + id + "/ranks/" + b, Map.of("couleur", "rouge")).status());
        assertEquals(400, post(a, "/" + id + "/ranks", Map.of("code", "D")).status(), "date requise");

        assertEquals(204, delete(a, "/" + id + "/ranks/" + c).status());
        assertEquals(2, get(a, "/" + id + "/ranks").list().size());
        assertEquals(404, delete(a, "/" + id + "/ranks/" + c).status());
    }

    @Test
    void uneValeurInconnueNEstJamaisZero() {
        var a = newAccount();
        UUID id = character(a);
        UUID snap = snapshot(a, id, Map.of("date", date(2007), "values", Map.of("FOR", 80, "VIT", 90)));
        @SuppressWarnings("unchecked")
        var values = (Map<String, Object>) only(a, id).get("values");
        assertEquals(80.0, num(values.get("FOR")));
        assertNull(values.get("TEC"), "valeur non saisie = inconnue, pas 0");
        assertNull(values.get("END"));
        assertNull(only(a, id).get("average"), "moyenne seulement si les cinq valeurs sont connues");

        assertEquals(200, patch(a, "/snapshots/" + snap, Map.of("values", Map.of("TEC", 70, "POU", 60, "END", 50))).status());
        assertEquals(70.0, num(only(a, id).get("average")), 0.001, "(80+90+70+60+50)/5");

        // retirer une valeur la rend inconnue (et non 0), la moyenne disparaît
        var clear = new HashMap<String, Object>();
        clear.put("TEC", null);
        assertEquals(200, patch(a, "/snapshots/" + snap, Map.of("values", clear)).status());
        @SuppressWarnings("unchecked")
        var after = (Map<String, Object>) only(a, id).get("values");
        assertNull(after.get("TEC"));
        assertEquals(80.0, num(after.get("FOR")), "les autres valeurs ne bougent pas");
        assertNull(only(a, id).get("average"));
        assertEquals(0L, jdbc.sql("select count(*) from stat_values where snapshot_id = :s and value = 0").param("s", snap).query(Long.class).single());
    }

    // Scénario 8 : valeurs au-delà de 100 acceptées tant que le système ne plafonne pas
    @Test
    void valeursAuDessusDe100EtLimitesConfigurables() {
        var a = newAccount();
        UUID id = character(a);
        snapshot(a, id, Map.of("date", date(2007, "Après le Styx", 520), "values", Map.of("FOR", 155, "VIT", 160, "TEC", 150, "POU", 190, "END", 175)));
        assertEquals(166.0, num(only(a, id).get("average")), 0.001);

        // plafond à 100 : refus au-dessus, accepté jusqu'à 100
        assertEquals(200, put(a, "/stats/system/limits", Map.of("maxValue", 100)).status());
        assertEquals(400, post(a, "/" + id + "/snapshots", Map.of("date", date(2008), "values", Map.of("FOR", 101))).status());
        assertEquals(201, post(a, "/" + id + "/snapshots", Map.of("date", date(2008), "values", Map.of("FOR", 100))).status());
        assertEquals(400, post(a, "/" + id + "/snapshots", Map.of("date", date(2008), "values", Map.of("FOR", -1))).status(), "minimum 0");
        UUID last = snapshots(a, id).stream().filter(s -> ((Map<?, ?>) s.get("date")).get("year").equals(2008)).map(s -> UUID.fromString((String) s.get("id"))).findFirst().orElseThrow();
        assertEquals(400, patch(a, "/snapshots/" + last, Map.of("values", Map.of("FOR", 101))).status());
        assertEquals(400, post(a, "/" + id + "/snapshots", Map.of("date", date(2008), "values", Map.of("FAUX", 10))).status(), "indicateur inconnu");

        // plafond retiré : de nouveau sans limite
        var noCap = new HashMap<String, Object>();
        noCap.put("maxValue", null);
        assertEquals(200, put(a, "/stats/system/limits", noCap).status());
        assertEquals(200, patch(a, "/snapshots/" + last, Map.of("values", Map.of("FOR", 250))).status());
    }

    // Scénario 7 : plusieurs relevés la même année, triés dans l'ordre du récit ; meilleur relevé ≠ maximums
    @Test
    @SuppressWarnings("unchecked")
    void plusieursRelevesDansLAnnee() {
        var a = newAccount();
        UUID id = character(a);
        snapshot(a, id, Map.of("date", date(2007, "Manhattan", 600), "values", Map.of("FOR", 100, "VIT", 100, "TEC", 100, "POU", 100, "END", 100)));
        snapshot(a, id, Map.of("date", date(2007, "Début d'été", 200), "values", Map.of("FOR", 60, "VIT", 60, "TEC", 60, "POU", 60, "END", 60)));
        snapshot(a, id, Map.of("date", date(2007, "Après le Styx", 520), "values", Map.of("FOR", 180, "VIT", 20, "TEC", 20, "POU", 20, "END", 20)));
        snapshot(a, id, Map.of("date", date(2007, "Guérilla", 400), "values", Map.of("FOR", 70, "VIT", 70, "TEC", 70, "POU", 70, "END", 70)));

        var sheet = get(a, "/" + id + "/statistics");
        var list = (List<Map<String, Object>>) sheet.get("snapshots");
        assertEquals(List.of("Début d'été", "Guérilla", "Après le Styx", "Manhattan"),
                list.stream().map(s -> ((Map<String, Object>) s.get("date")).get("label")).toList(), "ordre explicite dans l'année");
        var year = ((List<Map<String, Object>>) sheet.get("annual")).get(0);
        assertEquals(4, year.get("count"));
        var best = (Map<String, Object>) year.get("bestSnapshot");
        assertEquals("Manhattan", ((Map<String, Object>) best.get("date")).get("label"), "meilleur relevé annuel = meilleure moyenne");
        var maxima = (Map<String, Object>) sheet.get("maxima");
        assertEquals(180.0, num(((Map<String, Object>) maxima.get("FOR")).get("value")), "maximum de FOR : un autre relevé que le meilleur");
        assertEquals("Après le Styx", ((Map<String, Object>) ((Map<String, Object>) maxima.get("FOR")).get("date")).get("label"));
    }

    @Test
    void corrigerEtSupprimerUnReleve() {
        var a = newAccount();
        UUID id = character(a);
        assertEquals(201, post(a, "/" + id + "/ranks", Map.of("code", "S", "date", date(2007))).status());
        UUID snap = snapshot(a, id, Map.of("date", date(2007), "values", Map.of("FOR", 50), "comment", "avant correction"));

        var body = new HashMap<String, Object>();
        body.put("date", date(2008, "Fin d’été", 800));
        body.put("ageStated", 15);
        body.put("rankCode", "S");
        body.put("state", "Blessé au bras");
        body.put("role", "Éclaireur");
        body.put("eventName", "Bataille du Labyrinthe");
        body.put("status", "HYPOTHESE");
        body.put("comment", null);
        assertEquals(200, patch(a, "/snapshots/" + snap, body).status());
        var s = only(a, id);
        assertEquals(2008, ((Map<?, ?>) s.get("date")).get("year"));
        assertEquals("Fin d’été", ((Map<?, ?>) s.get("date")).get("label"));
        assertEquals(15, s.get("ageStated"));
        assertEquals("S", s.get("rank"));
        assertEquals("Blessé au bras", s.get("physicalState"));
        assertEquals("Éclaireur", s.get("role"));
        assertEquals("Bataille du Labyrinthe", s.get("event"));
        assertEquals("HYPOTHESE", s.get("validationStatus"));
        assertNull(s.get("comment"), "commentaire vidé");
        assertEquals(50.0, num(((Map<?, ?>) s.get("values")).get("FOR")), "la valeur n'a pas bougé");

        var clear = new HashMap<String, Object>();
        clear.put("ageStated", null);
        clear.put("rankCode", null);
        clear.put("eventName", null);
        assertEquals(200, patch(a, "/snapshots/" + snap, clear).status());
        s = only(a, id);
        assertNull(s.get("ageStated"));
        assertNull(s.get("rank"));
        assertNull(s.get("event"));

        assertEquals(400, patch(a, "/snapshots/" + snap, Map.of("date", Map.of("label", "sans année"))).status(), "une date sans année");
        assertEquals(400, patch(a, "/snapshots/" + snap, Map.of("ageStated", -3)).status());
        assertEquals(400, patch(a, "/snapshots/" + snap, Map.of("status", "N_IMPORTE_QUOI")).status());
        assertEquals(400, patch(a, "/snapshots/" + snap, Map.of("characterId", id.toString())).status(), "champ non modifiable");
        assertEquals(404, patch(a, "/snapshots/" + UUID.randomUUID(), Map.of("comment", "x")).status());

        assertEquals(204, delete(a, "/snapshots/" + snap).status());
        assertEquals(0, snapshots(a, id).size());
        assertEquals(404, delete(a, "/snapshots/" + snap).status());
    }

    @Test
    void isolationEtDroitsSurRangsEtReleves() {
        var a = newAccount();
        var b = newAccount();
        UUID id = character(a);
        UUID snap = snapshot(a, id, Map.of("date", date(2007), "values", Map.of("FOR", 10)));
        assertEquals(201, post(a, "/" + id + "/ranks", Map.of("code", "B", "date", date(2007))).status());
        UUID entry = UUID.fromString((String) get(a, "/" + id + "/ranks").list().get(0).get("id"));

        assertEquals(404, get(b, "/" + id + "/ranks").status());
        assertEquals(404, patch(b, "/snapshots/" + snap, Map.of("comment", "piraté")).status());
        assertEquals(404, delete(b, "/snapshots/" + snap).status());
        assertEquals(404, patch(b, "/" + id + "/ranks/" + entry, Map.of("code", "S")).status());

        assertEquals(200, as("READER", a, HttpMethod.GET, "/" + id + "/ranks", null).status());
        assertEquals(403, as("READER", a, HttpMethod.PATCH, "/snapshots/" + snap, Map.of("comment", "x")).status());
        assertEquals(403, as("READER", a, HttpMethod.DELETE, "/snapshots/" + snap, null).status());
        assertEquals(403, as("READER", a, HttpMethod.PATCH, "/" + id + "/ranks/" + entry, Map.of("code", "S")).status());
        assertEquals(403, as("READER", a, HttpMethod.DELETE, "/" + id + "/ranks/" + entry, null).status());
        assertEquals(403, as("READER", a, HttpMethod.POST, "/" + id + "/snapshots", Map.of("date", date(2008))).status());
        assertTrue(snapshots(a, id).size() == 1 && "B".equals(get(a, "/" + id + "/ranks").list().get(0).get("code")), "rien n'a bougé");
    }
}
