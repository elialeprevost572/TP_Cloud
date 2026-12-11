package lum.characters;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Lieux, intrigues, secrets (jamais révélés avant leur date) et indicateurs psychologiques (inconnu ≠ 0). */
class WorldApiTest extends ApiTestSupport {

    private UUID character(Account a) { return post(a, "", Map.of("displayName", "Connor Alatir")).id(); }

    @SuppressWarnings("unchecked")
    private Map<String, Object> sections(Account a, UUID id, String q) { return (Map<String, Object>) get(a, "/" + id + "/biography" + q).map().get("sections"); }

    @Test
    void lieuxHierarchiquesEtRattaches() {
        var a = newAccount();
        UUID c = character(a);
        UUID camp = post(a, "/places", Map.of("name", "Camp", "type", "CAMP")).id();
        UUID bungalow = post(a, "/places", Map.of("name", "Bungalow 11", "parentId", camp)).id();
        assertEquals(409, post(a, "/places", Map.of("name", "camp")).status(), "nom déjà pris");
        assertEquals(400, patch(a, "/places/" + camp, Map.of("parentId", bungalow)).status(), "boucle refusée");
        assertEquals(201, post(a, "/" + c + "/bio/places", Map.of("placeId", bungalow, "relation", "RESIDENCE", "from", Map.of("year", 2004))).status());
        assertEquals(400, post(a, "/" + c + "/bio/places", Map.of("placeId", UUID.randomUUID())).status(), "lieu inconnu");
        @SuppressWarnings("unchecked")
        var origins = (Map<String, Object>) sections(a, c, "").get("origins");
        assertEquals(1, ((List<?>) origins.get("places")).size());
        assertEquals(409, delete(a, "/places/" + camp).status(), "lieu parent d'un autre");
    }

    @SuppressWarnings("unchecked")
    @Test
    void secretCacheAvantSaRevelation() {
        var a = newAccount();
        UUID c = character(a);
        assertEquals(201, post(a, "/" + c + "/bio/secrets", Map.of("title", "Fils d'Hermès", "revealed", Map.of("year", 2006))).status());
        assertEquals(201, post(a, "/" + c + "/bio/secrets", Map.of("title", "Jamais révélé")).status());
        assertEquals(2, ((List<?>) sections(a, c, "").get("secrets")).size(), "mode auteur : tout");
        assertEquals(0, ((List<?>) sections(a, c, "?view_mode=chronological&as_of=2005").get("secrets")).size());
        var at2006 = (List<Map<String, Object>>) sections(a, c, "?view_mode=chronological&as_of=2006").get("secrets");
        assertEquals(1, at2006.size());
        assertEquals("Fils d'Hermès", at2006.get(0).get("title"));
    }

    @SuppressWarnings("unchecked")
    @Test
    void intriguesPartagees() {
        var a = newAccount();
        UUID c = character(a);
        var created = post(a, "/plotlines", Map.of("title", "La trahison", "type", "PRINCIPALE", "start", Map.of("year", 2005),
                "end", Map.of("year", 2007), "status", "RESOLUE", "members", List.of(Map.of("characterId", c, "role", "témoin"))));
        assertEquals(201, created.status(), created.text());
        assertEquals(400, post(a, "/plotlines", Map.of("title", "x", "type", "AUTRE")).status());
        var plots = (List<Map<String, Object>>) sections(a, c, "").get("plotlines");
        assertEquals("RESOLUE", plots.get(0).get("status"));
        var at2006 = (List<Map<String, Object>>) sections(a, c, "?view_mode=chronological&as_of=2006").get("plotlines");
        assertEquals("EN_COURS", at2006.get(0).get("status"), "pas encore résolue en 2006");
        assertTrue(((List<?>) sections(a, c, "?view_mode=chronological&as_of=2004").get("plotlines")).isEmpty());
    }

    @SuppressWarnings("unchecked")
    @Test
    void indicateursPsychologiquesInconnusNeSontPasZero() {
        var a = newAccount();
        UUID c = character(a);
        assertEquals(6, get(a, "/psych/indicators").list().size());
        Map<String, Object> body = new HashMap<>();
        body.put("date", Map.of("year", 2007));
        body.put("values", Map.of("MAT", 70, "TRA", 85));
        assertEquals(201, post(a, "/" + c + "/psych", body).status());
        body.put("values", Map.of("MAT", 120));
        assertEquals(400, post(a, "/" + c + "/psych", body).status());
        body.put("values", Map.of("XXX", 10));
        assertEquals(400, post(a, "/" + c + "/psych", body).status());
        var r = get(a, "/" + c + "/psych").map();
        var snaps = (List<Map<String, Object>>) r.get("snapshots");
        assertEquals(1, snaps.size());
        var values = (Map<String, Object>) snaps.get(0).get("values");
        assertEquals(70, values.get("MAT"));
        assertNull(values.get("STA"));
    }

    @SuppressWarnings("unchecked")
    @Test
    void modeLecteurMasqueLesFaitsNonConfirmesEtLesRelationsSecretes() {
        var a = newAccount();
        UUID c = character(a);
        UUID other = post(a, "", Map.of("displayName", "Luke Castellan")).id();
        post(a, "/" + c + "/bio/traits", Map.of("category", "PEUR", "label", "Confirmée"));
        post(a, "/" + c + "/bio/traits", Map.of("category", "PEUR", "label", "Hypothèse", "status", "HYPOTHESE"));
        post(a, "/relationships", Map.of("characterAId", c, "characterBId", other, "kind", "ALLIANCE", "visibility", "SECRETE"));
        post(a, "/relationships", Map.of("characterAId", c, "characterBId", other, "kind", "AMITIE"));
        assertEquals(2, ((List<?>) sections(a, c, "").get("fears")).size());
        assertEquals(1, ((List<?>) sections(a, c, "?view_mode=reader&as_of=2010").get("fears")).size());
        assertEquals(2, ((List<?>) sections(a, c, "").get("relations")).size());
        var rel = (List<Map<String, Object>>) sections(a, c, "?view_mode=reader&as_of=2010").get("relations");
        assertEquals(1, rel.size());
        assertEquals("AMITIE", rel.get(0).get("kind"));
        assertEquals(400, get(a, "/" + c + "/bingo-book?view_mode=reader").status());
        assertEquals(200, get(a, "/" + c + "/bingo-book?view_mode=reader&as_of=2010").status());
    }
}
