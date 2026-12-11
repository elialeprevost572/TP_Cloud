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

/** Organisations, appartenances dans le temps (successives et simultanées), commandements avec plusieurs chefs. */
class OrganizationApiTest extends ApiTestSupport {

    private UUID character(Account a, String name) { return post(a, "", Map.of("displayName", name)).id(); }
    private UUID org(Account a, String name, String type) {
        var r = post(a, "/organizations", Map.of("name", name, "orgType", type));
        assertEquals(201, r.status(), r.text());
        return r.id();
    }
    private static Map<String, Object> year(int y) { return Map.of("year", y); }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> section(Account a, UUID id, String query, String name) {
        return (List<Map<String, Object>>) ((Map<String, Object>) get(a, "/" + id + "/bingo-book" + query).get("sections")).get(name);
    }

    @Test
    void creationModificationEtValidation() {
        var a = newAccount();
        UUID parent = org(a, "Camp", "FACTION");
        var r = post(a, "/organizations", new HashMap<>(Map.of("name", "Hermès", "orgType", "BUNGALOW", "symbol", "Caducée",
                "description", "Bungalow 11", "parentOrgId", parent.toString(), "founded", year(1990))));
        assertEquals(201, r.status(), r.text());
        assertEquals("Caducée", r.get("symbol"));
        assertEquals("Camp", r.get("parentName"));
        assertEquals(1990, ((Map<?, ?>) r.get("founded")).get("year"));
        UUID id = r.id();

        assertEquals(409, post(a, "/organizations", Map.of("name", "hermès", "orgType", "BUNGALOW")).status(), "même nom et même type");
        assertEquals(201, post(a, "/organizations", Map.of("name", "Hermès", "orgType", "DIVINITE")).status(), "même nom, autre type");
        assertEquals(201, post(a, "/organizations", Map.of("name", "X", "orgType", "Secte")).status(), "type libre accepté");
        assertEquals(400, post(a, "/organizations", Map.of("name", "Y", "orgType", "  ")).status(), "type vide refusé");
        assertTrue(get(a, "/organizations/types").text().contains("Secte"), "le type ajouté est reproposé");
        assertEquals(400, post(a, "/organizations", Map.of("orgType", "BUNGALOW")).status(), "nom obligatoire");
        assertEquals(400, post(a, "/organizations", Map.of("name", "  ")).status());

        var p = patch(a, "/organizations/" + id, Map.of("name", "Bungalow Hermès", "dissolved", Map.of("year", 2010, "label", "Fin d’été", "ordinal", 800)));
        assertEquals("Bungalow Hermès", p.get("name"));
        assertEquals("Caducée", p.get("symbol"), "champ absent inchangé");
        assertEquals("Fin d’été", ((Map<?, ?>) p.get("dissolved")).get("label"));
        var clear = new HashMap<String, Object>();
        clear.put("symbol", null);
        clear.put("parentOrgId", null);
        clear.put("dissolved", null);
        p = patch(a, "/organizations/" + id, clear);
        assertNull(p.get("symbol"));
        assertNull(p.get("parentId"));
        assertNull(p.get("dissolved"));
        assertEquals(1990, ((Map<?, ?>) p.get("founded")).get("year"));
        assertEquals(400, patch(a, "/organizations/" + id, Map.of("orgType", "")).status());
        assertEquals(400, patch(a, "/organizations/" + id, Map.of("id", UUID.randomUUID().toString())).status());
        assertEquals(404, patch(a, "/organizations/" + UUID.randomUUID(), Map.of("symbol", "x")).status());
        var types = get(a, "/organizations/types");
        assertEquals(200, types.status());
        assertTrue(types.text().contains("BUNGALOW") && types.text().contains("DIVINITE"));
    }

    @Test
    void hierarchieSansCycleEtSuppressionProtegee() {
        var a = newAccount();
        UUID camp = org(a, "Camp", "FACTION");
        UUID hermes = org(a, "Hermès", "BUNGALOW");
        assertEquals(200, patch(a, "/organizations/" + hermes, Map.of("parentOrgId", camp.toString())).status());
        assertEquals(400, patch(a, "/organizations/" + camp, Map.of("parentOrgId", hermes.toString())).status(), "cycle");
        assertEquals(400, patch(a, "/organizations/" + camp, Map.of("parentOrgId", camp.toString())).status(), "son propre parent");
        assertEquals(404, patch(a, "/organizations/" + camp, Map.of("parentOrgId", UUID.randomUUID().toString())).status());

        UUID c = character(a, "Connor Alatir");
        assertEquals(201, post(a, "/" + c + "/memberships", Map.of("organizationId", hermes.toString())).status());
        assertEquals(409, delete(a, "/organizations/" + camp).status(), "a une sous-organisation");
        assertEquals(409, delete(a, "/organizations/" + hermes).status(), "a un membre");
        UUID free = org(a, "Vide", "EQUIPE");
        assertEquals(204, delete(a, "/organizations/" + free).status());
        assertEquals(404, get(a, "/organizations/" + free).status());
    }

    @Test
    void appartenancesSuccessivesEtSimultanees() {
        var a = newAccount();
        UUID c = character(a, "Connor Alatir");
        UUID hermes = org(a, "Hermès", "BUNGALOW");
        UUID armee = org(a, "Armée de Chiron", "ARMEE");
        assertEquals(201, post(a, "/" + c + "/memberships", Map.of("organizationId", hermes.toString(), "role", "membre", "from", year(2004), "to", year(2006))).status());
        assertEquals(201, post(a, "/" + c + "/memberships", Map.of("organizationId", armee.toString(), "role", "soldat", "from", year(2005))).status());
        assertEquals(201, post(a, "/" + c + "/memberships", Map.of("organization", "Nouvelle équipe", "orgType", "EQUIPE", "from", year(2007))).status(), "création par le nom");

        // en 2005 : bungalow et armée en même temps ; en 2004 : seulement le bungalow ; avant : rien
        assertEquals(List.of("Hermès", "Armée de Chiron"), section(a, c, "?view_mode=chronological&as_of=2005", "organization").stream().map(o -> o.get("organization")).toList());
        assertEquals(List.of("Hermès"), section(a, c, "?view_mode=chronological&as_of=2004", "organization").stream().map(o -> o.get("organization")).toList());
        assertEquals(0, section(a, c, "?view_mode=chronological&as_of=2003", "organization").size());
        assertEquals(3, get(a, "/" + c + "/memberships?kind=AFFILIATION").list().size());

        // le détail de l'organisation liste ses membres
        var detail = get(a, "/organizations/" + hermes);
        assertEquals("Connor Alatir", ((Map<?, ?>) ((List<?>) detail.get("members")).get(0)).get("characterName"));
        assertEquals(1, ((Number) detail.get("memberCount")).intValue());

        // correction : changer de rôle, de fin, de statut ; changer d'organisation
        UUID m = UUID.fromString((String) get(a, "/" + c + "/memberships?kind=AFFILIATION").list().stream()
                .filter(x -> "Hermès".equals(x.get("organization"))).findFirst().orElseThrow().get("id"));
        var cleared = new HashMap<String, Object>();
        cleared.put("to", null);
        assertEquals(200, patch(a, "/" + c + "/memberships/" + m, Map.of("role", "chef", "status", "PROVISOIRE")).status());
        assertEquals(200, patch(a, "/" + c + "/memberships/" + m, cleared).status());
        var row = get(a, "/" + c + "/memberships?kind=AFFILIATION").list().stream().filter(x -> x.get("id").equals(m.toString())).findFirst().orElseThrow();
        assertEquals("chef", row.get("role"));
        assertEquals("PROVISOIRE", row.get("validationStatus"));
        assertNull(row.get("to"), "fin retirée : toujours membre");
        assertEquals(200, patch(a, "/" + c + "/memberships/" + m, Map.of("organizationId", armee.toString())).status());
        assertEquals(400, patch(a, "/" + c + "/memberships/" + m, Map.of("organizationId", "pas-un-uuid")).status());
        assertEquals(404, patch(a, "/" + c + "/memberships/" + m, Map.of("organizationId", UUID.randomUUID().toString())).status());
        assertEquals(400, patch(a, "/" + c + "/memberships/" + m, Map.of("couleur", "rouge")).status());
        assertEquals(404, patch(a, "/" + c + "/memberships/" + UUID.randomUUID(), Map.of("role", "x")).status());
    }

    // Exemple du cahier des charges : deux chefs simultanés à partir de 2005
    @Test
    void plusieursChefsSimultanes() {
        var a = newAccount();
        UUID connor = character(a, "Connor Alatir");
        UUID travis = character(a, "Travis Alatir");
        UUID hermes = org(a, "Hermès", "BUNGALOW");
        for (UUID c : List.of(connor, travis))
            assertEquals(201, post(a, "/" + c + "/commands", Map.of("organizationId", hermes.toString(), "function", "Chef de bungalow", "from", year(2005))).status());

        var detail = get(a, "/organizations/" + hermes);
        assertEquals(2, ((List<?>) detail.get("commands")).size());
        assertEquals(1, section(a, connor, "?view_mode=chronological&as_of=2005", "command").size());
        assertEquals(0, section(a, connor, "?view_mode=chronological&as_of=2004", "command").size());

        var list = get(a, "/" + connor + "/commands").list();
        assertEquals("Hermès", list.get(0).get("organization"));
        UUID cmd = UUID.fromString((String) list.get(0).get("id"));
        assertEquals(200, patch(a, "/" + connor + "/commands/" + cmd, Map.of("function", "Co-chef", "to", year(2008), "status", "A_VERIFIER")).status());
        var after = get(a, "/" + connor + "/commands").list().get(0);
        assertEquals("Co-chef", after.get("function"));
        assertEquals(2008, ((Map<?, ?>) after.get("to")).get("year"));
        assertEquals("A_VERIFIER", after.get("validationStatus"));
        assertEquals(400, patch(a, "/" + connor + "/commands/" + cmd, Map.of("function", " ")).status());

        // un commandement sans organisation reste possible (fonction seule)
        assertEquals(201, post(a, "/" + travis + "/commands", Map.of("function", "Éclaireur en chef")).status());
        var clear = new HashMap<String, Object>();
        clear.put("organizationId", null);
        assertEquals(200, patch(a, "/" + connor + "/commands/" + cmd, clear).status());
        assertNull(get(a, "/" + connor + "/commands").list().get(0).get("organization"));

        assertEquals(204, delete(a, "/" + connor + "/commands/" + cmd).status());
        assertEquals(0, get(a, "/" + connor + "/commands").list().size());
        assertEquals(404, delete(a, "/" + connor + "/commands/" + cmd).status());
        assertEquals(409, delete(a, "/organizations/" + hermes).status(), "le commandement de Travis la retient");
    }

    @Test
    void isolationEtDroits() {
        var a = newAccount();
        var b = newAccount();
        UUID hermes = org(a, "Hermès", "BUNGALOW");
        UUID c = character(a, "Connor Alatir");
        UUID ours = org(b, "Hermès", "BUNGALOW");
        assertEquals(1, get(b, "/organizations").list().size(), "chaque espace a sa propre organisation du même nom");
        assertEquals(404, get(b, "/organizations/" + hermes).status());
        assertEquals(404, patch(b, "/organizations/" + hermes, Map.of("symbol", "x")).status());
        assertEquals(404, delete(b, "/organizations/" + hermes).status());
        assertEquals(404, post(b, "/" + c + "/memberships", Map.of("organizationId", ours.toString())).status(), "personnage d'un autre espace");
        // une organisation d'un autre espace ne peut pas être rattachée
        assertEquals(404, post(a, "/" + c + "/memberships", Map.of("organizationId", ours.toString())).status());

        assertEquals(200, as("READER", a, HttpMethod.GET, "/organizations", null).status());
        assertEquals(403, as("READER", a, HttpMethod.POST, "/organizations", Map.of("name", "X")).status());
        assertEquals(403, as("READER", a, HttpMethod.PATCH, "/organizations/" + hermes, Map.of("symbol", "x")).status());
        assertEquals(403, as("READER", a, HttpMethod.DELETE, "/organizations/" + hermes, null).status());
        assertEquals(403, as("READER", a, HttpMethod.POST, "/" + c + "/commands", Map.of("function", "Chef")).status());
        assertEquals(403, as("READER", a, HttpMethod.PATCH, "/" + c + "/memberships/" + UUID.randomUUID(), Map.of("role", "x")).status());
    }

    @Test
    void personnageSupprimeNeBloquePasLaSuppressionDeLOrganisation() {
        var a = newAccount();
        UUID c = post(a, "", Map.of("displayName", "Connor")).id();
        assertEquals(201, post(a, "/" + c + "/memberships", Map.of("organization", "Hermès", "orgType", "DIVINITE", "relationKind", "PARENT")).status());
        UUID org = UUID.fromString((String) get(a, "/organizations").list().get(0).get("id"));
        assertEquals(409, delete(a, "/organizations/" + org).status(), "membre actif : refus");
        assertEquals(204, delete(a, "/" + c).status());
        assertEquals(204, delete(a, "/organizations/" + org).status(), "le lien du personnage supprimé ne bloque plus");
    }
}
