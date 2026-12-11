package lum.characters;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Relations dirigées : une relation par couple et par type, relevés distincts dans chaque sens, valeurs inconnues, date consultée. */
class RelationshipApiTest extends ApiTestSupport {

    private UUID character(Account a, String name) { return post(a, "", Map.of("displayName", name)).id(); }

    private Map<String, Object> snap(UUID source, int year, Integer att, Integer con) {
        Map<String, Object> m = new HashMap<>();
        m.put("sourceId", source);
        m.put("date", Map.of("year", year));
        m.put("att", att);
        m.put("con", con);
        return m;
    }

    @SuppressWarnings("unchecked")
    @Test
    void relationUniqueEtReleveDansChaqueSens() {
        var a = newAccount();
        UUID connor = character(a, "Connor Alatir"), luke = character(a, "Luke Castellan");
        var created = post(a, "/relationships", Map.of("characterAId", connor, "characterBId", luke, "kind", "meilleur ami", "from", Map.of("year", 2004)));
        assertEquals(201, created.status(), created.text());
        UUID rel = created.id();
        assertEquals(409, post(a, "/relationships", Map.of("characterAId", luke, "characterBId", connor, "kind", "MEILLEUR_AMI")).status(), "couple inversé = même relation");
        assertEquals(201, post(a, "/relationships", Map.of("characterAId", luke, "characterBId", connor, "kind", "RIVALITE")).status(), "un autre type est permis");
        assertEquals(400, post(a, "/relationships", Map.of("characterAId", luke, "characterBId", luke, "kind", "AMITIE")).status());

        assertEquals(201, post(a, "/relationships/" + rel + "/snapshots", snap(connor, 2004, 90, 95)).status());
        assertEquals(201, post(a, "/relationships/" + rel + "/snapshots", snap(luke, 2004, 60, null)).status());
        assertEquals(201, post(a, "/relationships/" + rel + "/snapshots", snap(connor, 2006, 75, 10)).status());
        assertEquals(400, post(a, "/relationships/" + rel + "/snapshots", snap(connor, 2006, 101, null)).status(), "au-delà de 100 refusé");
        assertEquals(400, post(a, "/relationships/" + rel + "/snapshots", snap(UUID.randomUUID(), 2006, 5, 5)).status(), "source étrangère à la relation");

        var detail = get(a, "/relationships/" + rel).map();
        var latest = (Map<String, Object>) detail.get("latest");
        var aToB = (Map<String, Object>) latest.get("aToB");
        var bToA = (Map<String, Object>) latest.get("bToA");
        assertEquals(75, aToB.get("att"));
        assertEquals(60, bToA.get("att"));
        assertNull(bToA.get("con"), "inconnu n'est pas zéro");

        // À 2005, la dégradation de 2006 n'est pas encore connue
        List<Map<String, Object>> at2005 = get(a, "/relationships?view_mode=chronological&as_of=2005").list();
        assertEquals(2, at2005.size());
        var friend = at2005.stream().filter(r -> "MEILLEUR_AMI".equals(r.get("kind"))).findFirst().orElseThrow();
        assertEquals(90, ((Map<String, Object>) ((Map<String, Object>) friend.get("latest")).get("aToB")).get("att"), "la baisse de 2006 n'est pas encore connue");
        assertEquals(404 , get(a, "/relationships/" + UUID.randomUUID()).status());
    }
}
