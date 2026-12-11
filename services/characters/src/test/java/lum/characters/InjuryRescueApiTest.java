package lum.characters;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

/** Blessures et sauvetages : saisis une fois, visibles dans les fiches concernées, à la bonne date. */
class InjuryRescueApiTest extends ApiTestSupport {

    private UUID character(Account a, String name) { return post(a, "", Map.of("displayName", name)).id(); }
    private static Map<String, Object> manhattan() { return Map.of("year", 2007, "label", "Manhattan", "ordinal", 600); }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> section(Account a, UUID id, String query, String name) {
        return (List<Map<String, Object>>) ((Map<String, Object>) get(a, "/" + id + "/bingo-book" + query).get("sections")).get(name);
    }

    @Test
    void blessureDatee_soigneurEtGuerison() {
        var a = newAccount();
        UUID connor = character(a, "Connor Alatir");
        UUID will = character(a, "Will Solace");
        // un état physique noté dans un relevé reste affiché dans la même rubrique
        assertEquals(201, post(a, "/" + connor + "/snapshots", Map.of("date", Map.of("year", 2006), "state", "Épuisé")).status());
        var r = post(a, "/" + connor + "/injuries", new HashMap<>(Map.of("injuryType", "Fracture", "location", "Bras gauche", "severity", "GRAVE",
                "date", manhattan(), "healerId", will.toString(), "healedDate", Map.of("year", 2008), "consequences", "Combat impossible",
                "treatment", "Attelle", "permanentEffects", "Raideur", "comment", "Pendant la bataille")));
        assertEquals(201, r.status(), r.text());
        UUID injury = UUID.fromString((String) r.get("id"));

        assertEquals(1, section(a, connor, "?view_mode=chronological&as_of=2006", "injuries").size(), "en 2006 : seulement l'état physique");
        var in2007 = section(a, connor, "?view_mode=chronological&as_of=2007&as_of_ordinal=700", "injuries");
        assertEquals(2, in2007.size());
        var fracture = in2007.get(1);
        assertEquals("BLESSURE", fracture.get("kind"));
        assertEquals("Fracture — Bras gauche", fracture.get("state"));
        assertNull(fracture.get("healedDate"), "la guérison n'est pas encore connue en 2007");
        assertEquals("Will Solace", fracture.get("healer"));
        var in2008 = section(a, connor, "?view_mode=chronological&as_of=2008", "injuries");
        assertEquals(2008, ((Map<?, ?>) in2008.get(1).get("healedDate")).get("year"));
        assertEquals(0, section(a, connor, "?view_mode=chronological&as_of=2005", "injuries").size(), "avant 2006 : rien");

        var list = get(a, "/" + connor + "/injuries").list();
        assertEquals("Attelle", list.get(0).get("treatment"));
        assertEquals("Raideur", list.get(0).get("permanentEffects"));

        // correction : gravité, soigneur retiré, guérison retirée
        var clear = new HashMap<String, Object>();
        clear.put("healerId", null);
        clear.put("healedDate", null);
        assertEquals(200, patch(a, "/" + connor + "/injuries/" + injury, Map.of("severity", "CRITIQUE", "status", "PROVISOIRE")).status());
        assertEquals(200, patch(a, "/" + connor + "/injuries/" + injury, clear).status());
        var after = get(a, "/" + connor + "/injuries").list().get(0);
        assertEquals("CRITIQUE", after.get("severity"));
        assertNull(after.get("healer"));
        assertNull(after.get("healedDate"));
        assertEquals("PROVISOIRE", after.get("validationStatus"));
        assertEquals("Fracture", after.get("injuryType"), "champ absent inchangé");

        assertEquals(400, post(a, "/" + connor + "/injuries", Map.of("location", "Dos")).status(), "type obligatoire");
        assertEquals(400, post(a, "/" + connor + "/injuries", Map.of("injuryType", "Brûlure", "severity", "TERRIBLE")).status());
        assertEquals(400, post(a, "/" + connor + "/injuries", Map.of("injuryType", "Brûlure", "couleur", "rouge")).status());
        assertEquals(404, post(a, "/" + connor + "/injuries", Map.of("injuryType", "Brûlure", "healerId", UUID.randomUUID().toString())).status());
        assertEquals(404, patch(a, "/" + connor + "/injuries/" + UUID.randomUUID(), Map.of("location", "x")).status());

        assertEquals(204, delete(a, "/" + connor + "/injuries/" + injury).status());
        assertEquals(0, get(a, "/" + connor + "/injuries").list().size());
        assertEquals(404, delete(a, "/" + connor + "/injuries/" + injury).status());
    }

    // « Un sauvetage doit automatiquement apparaître dans les fiches des personnages concernés »
    @Test
    @SuppressWarnings("unchecked")
    void sauvetageVisibleDansLesDeuxFiches() {
        var a = newAccount();
        UUID aidan = character(a, "Aidan Khan");
        UUID edith = character(a, "Edith Jackson");
        UUID connor = character(a, "Connor Alatir");
        var created = post(a, "/" + aidan + "/rescues", Map.of("rescuerId", edith.toString(), "date", manhattan(), "danger", "Encerclé par des monstres",
                "consequences", "Aidan est sauf", "participantIds", List.of(connor.toString(), edith.toString(), aidan.toString())));
        assertEquals(201, created.status(), created.text());

        var forAidan = section(a, aidan, "", "rescues");
        assertEquals("SAUVE_PAR", forAidan.get(0).get("direction"));
        assertEquals("Edith Jackson", forAidan.get(0).get("otherName"));
        var forEdith = section(a, edith, "", "rescues");
        assertEquals("A_SAUVE", forEdith.get(0).get("direction"));
        assertEquals("Aidan Khan", forEdith.get(0).get("otherName"));
        assertEquals(0, section(a, connor, "", "rescues").size(), "un simple participant n'est ni sauveteur ni sauvé");
        assertEquals(0, section(a, edith, "?view_mode=chronological&as_of=2006", "rescues").size());

        var rows = get(a, "/" + aidan + "/rescues").list();
        assertEquals(1, rows.size());
        assertEquals("Aidan est sauf", rows.get(0).get("consequences"));
        var participants = (List<Map<String, Object>>) rows.get(0).get("participants");
        assertEquals(List.of("Connor Alatir"), participants.stream().map(p -> p.get("name")).toList(), "le sauveteur et le sauvé ne sont pas des « autres » participants");
        UUID rescue = UUID.fromString((String) rows.get(0).get("id"));
        assertEquals(1, get(a, "/" + edith + "/rescues").list().size(), "même sauvetage vu depuis l'autre fiche");

        // correction depuis la fiche du sauveteur : inverser les rôles, changer la date, vider les participants
        assertEquals(200, patch(a, "/" + edith + "/rescues/" + rescue, Map.of("rescuerId", aidan.toString(), "rescuedId", edith.toString(),
                "danger", "Poursuite", "participantIds", List.of(), "status", "HYPOTHESE")).status());
        assertEquals("A_SAUVE", section(a, aidan, "", "rescues").get(0).get("direction"));
        assertEquals("SAUVE_PAR", section(a, edith, "", "rescues").get(0).get("direction"));
        var changed = get(a, "/" + aidan + "/rescues").list().get(0);
        assertEquals("Poursuite", changed.get("danger"));
        assertEquals(0, ((List<?>) changed.get("participants")).size());
        assertEquals("HYPOTHESE", changed.get("validationStatus"));

        assertEquals(400, patch(a, "/" + edith + "/rescues/" + rescue, Map.of("rescuerId", edith.toString())).status(), "plus de rôle double");
        assertEquals(400, post(a, "/" + aidan + "/rescues", Map.of("rescuerId", aidan.toString())).status(), "se sauver soi-même");
        assertEquals(400, patch(a, "/" + edith + "/rescues/" + rescue, Map.of("couleur", "rouge")).status());
        assertEquals(404, post(a, "/" + aidan + "/rescues", Map.of("rescuerId", UUID.randomUUID().toString())).status());
        assertEquals(404, patch(a, "/" + connor + "/rescues/" + rescue, Map.of("danger", "x")).status(), "Connor n'est pas concerné");
        assertEquals(404, delete(a, "/" + connor + "/rescues/" + rescue).status());

        assertEquals(204, delete(a, "/" + aidan + "/rescues/" + rescue).status());
        assertEquals(0, section(a, edith, "", "rescues").size());
        assertEquals(0, get(a, "/" + edith + "/rescues").list().size());
    }

    @Test
    void isolationEtDroits() {
        var a = newAccount();
        var b = newAccount();
        UUID connor = character(a, "Connor Alatir");
        UUID edith = character(a, "Edith Jackson");
        UUID injury = UUID.fromString((String) post(a, "/" + connor + "/injuries", Map.of("injuryType", "Entaille")).get("id"));
        assertEquals(201, post(a, "/" + connor + "/rescues", Map.of("rescuerId", edith.toString())).status());
        UUID rescue = UUID.fromString((String) get(a, "/" + connor + "/rescues").list().get(0).get("id"));

        assertEquals(404, get(b, "/" + connor + "/injuries").status());
        assertEquals(404, patch(b, "/" + connor + "/injuries/" + injury, Map.of("location", "x")).status());
        assertEquals(404, get(b, "/" + connor + "/rescues").status());
        assertEquals(404, delete(b, "/" + connor + "/rescues/" + rescue).status());
        UUID foreign = character(b, "Étranger");
        assertEquals(404, post(a, "/" + connor + "/rescues", Map.of("rescuerId", foreign.toString())).status(), "sauveteur d'un autre espace");

        assertEquals(200, as("READER", a, HttpMethod.GET, "/" + connor + "/injuries", null).status());
        assertEquals(200, as("READER", a, HttpMethod.GET, "/" + connor + "/rescues", null).status());
        assertEquals(403, as("READER", a, HttpMethod.POST, "/" + connor + "/injuries", Map.of("injuryType", "x")).status());
        assertEquals(403, as("READER", a, HttpMethod.PATCH, "/" + connor + "/injuries/" + injury, Map.of("location", "x")).status());
        assertEquals(403, as("READER", a, HttpMethod.DELETE, "/" + connor + "/injuries/" + injury, null).status());
        assertEquals(403, as("READER", a, HttpMethod.PATCH, "/" + connor + "/rescues/" + rescue, Map.of("danger", "x")).status());
        assertEquals(403, as("READER", a, HttpMethod.DELETE, "/" + connor + "/rescues/" + rescue, null).status());
        assertEquals(1, get(a, "/" + connor + "/injuries").list().size());
    }
}
