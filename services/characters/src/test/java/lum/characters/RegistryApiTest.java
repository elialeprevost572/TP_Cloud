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

/** Registres (armes, pouvoirs, techniques, spécialités) et ce que les personnages en possèdent, dans le temps. */
class RegistryApiTest extends ApiTestSupport {

    private UUID character(Account a, String name) { return post(a, "", Map.of("displayName", name)).id(); }
    private UUID item(Account a, String type, Map<String, Object> body) {
        var r = post(a, "/registry/" + type, body);
        assertEquals(201, r.status(), r.text());
        return r.id();
    }
    private UUID hold(Account a, UUID character, String type, Map<String, Object> body) {
        var r = post(a, "/" + character + "/holdings/" + type, body);
        assertEquals(201, r.status(), r.text());
        return UUID.fromString((String) r.get("id"));
    }
    private static Map<String, Object> year(int y) { return Map.of("year", y); }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> section(Account a, UUID id, String query, String name) {
        return (List<Map<String, Object>>) ((Map<String, Object>) get(a, "/" + id + "/bingo-book" + query).get("sections")).get(name);
    }

    @Test
    void registreCreerModifierSupprimer() {
        var a = newAccount();
        var r = post(a, "/registry/weapons", Map.of("name", "Anaklusmos", "weaponType", "Épée", "material", "Bronze céleste",
                "specialAbilities", "Redevient un stylo", "creator", "Héphaïstos"));
        assertEquals(201, r.status(), r.text());
        assertEquals("Bronze céleste", r.get("material"));
        UUID id = r.id();

        assertEquals(409, post(a, "/registry/weapons", Map.of("name", "ANAKLUSMOS")).status(), "même nom, casse différente");
        assertEquals(400, post(a, "/registry/weapons", Map.of("description", "sans nom")).status());
        assertEquals(400, post(a, "/registry/weapons", Map.of("name", " ")).status());
        assertEquals(400, post(a, "/registry/weapons", Map.of("name", "X", "couleur", "rouge")).status(), "champ inconnu");
        assertEquals(404, post(a, "/registry/armures", Map.of("name", "X")).status(), "registre inconnu");

        var p = patch(a, "/registry/weapons/" + id, Map.of("name", "Contre-courant", "limitations", "Revient dans la poche"));
        assertEquals("Contre-courant", p.get("name"));
        assertEquals("Bronze céleste", p.get("material"), "champ absent inchangé");
        var clear = new HashMap<String, Object>();
        clear.put("material", null);
        assertNull(patch(a, "/registry/weapons/" + id, clear).get("material"));
        item(a, "weapons", Map.of("name", "Cross Tail"));
        assertEquals(409, patch(a, "/registry/weapons/" + id, Map.of("name", "cross tail")).status(), "renommer vers un nom existant");
        assertEquals(2, get(a, "/registry/weapons").list().size());
        assertEquals(404, get(a, "/registry/weapons/" + UUID.randomUUID()).status());

        assertEquals(204, delete(a, "/registry/weapons/" + id).status());
        assertEquals(1, get(a, "/registry/weapons").list().size());
        assertEquals(404, delete(a, "/registry/weapons/" + id).status());
    }

    @Test
    void validationDesTechniquesEtDesPouvoirs() {
        var a = newAccount();
        assertEquals(400, post(a, "/registry/techniques", Map.of("name", "T", "category", "MAGIQUE")).status());
        assertEquals(400, post(a, "/registry/techniques", Map.of("name", "T", "dangerLevel", 6)).status());
        assertEquals(400, post(a, "/registry/powers", Map.of("name", "P", "nature", "NEUTRE")).status());
        var t = post(a, "/registry/techniques", Map.of("name", "Vague de Styx", "category", "OFFENSIVE", "dangerLevel", 4, "isUltimate", true,
                "effects", "Submerge tout", "drawbacks", "Épuisement"));
        assertEquals(201, t.status(), t.text());
        assertEquals(true, t.get("isUltimate"));
        assertEquals(400, patch(a, "/registry/techniques/" + t.id(), Map.of("isUltimate", "oui")).status(), "un booléen est attendu");
        assertEquals(201, post(a, "/registry/powers", Map.of("name", "Hydromancie", "nature", "ACTIF", "domain", "Eau")).status());
    }

    // Historique des propriétaires d'une arme ; l'acquisition ne touche pas aux statistiques
    @Test
    @SuppressWarnings("unchecked")
    void possessionHistoriseeDUneArme() {
        var a = newAccount();
        UUID connor = character(a, "Connor Alatir");
        UUID travis = character(a, "Travis Alatir");
        assertEquals(201, post(a, "/" + connor + "/snapshots", Map.of("date", year(2004), "values", Map.of("FOR", 80))).status());
        var statsBefore = get(a, "/" + connor + "/statistics").text();

        // création de l'arme au vol, par son nom, au moment de la première acquisition
        var first = post(a, "/" + connor + "/holdings/weapons", Map.of("name", "Cross Tail", "weaponType", "Lance", "from", year(2005), "to", year(2006),
                "acquisitionMode", "Don", "masteryLevel", "Maîtrise parfaite"));
        assertEquals(201, first.status(), first.text());
        UUID weapon = UUID.fromString((String) first.get("itemId"));
        // deuxième propriétaire : on réutilise l'arme du registre, aucun doublon
        var second = post(a, "/" + travis + "/holdings/weapons", Map.of("name", "cross tail", "from", year(2006), "acquisitionMode", "Héritage"));
        assertEquals(weapon.toString(), second.get("itemId"));
        assertEquals(1, get(a, "/registry/weapons").list().size());

        var detail = get(a, "/registry/weapons/" + weapon);
        assertEquals(2, ((List<?>) detail.get("holders")).size());
        assertEquals(2, ((Number) detail.get("usage")).intValue());

        // consultation à une date : propriétaire en 2005, plus en 2007 (la fin est connue), personne en 2003
        assertEquals(1, section(a, connor, "?view_mode=chronological&as_of=2005", "weapons").size());
        assertEquals(0, section(a, connor, "?view_mode=chronological&as_of=2003", "weapons").size());
        assertEquals(0, section(a, travis, "?view_mode=chronological&as_of=2005", "weapons").size(), "Travis ne l'a pas encore");
        var travisIn2006 = section(a, travis, "?view_mode=chronological&as_of=2006", "weapons");
        assertEquals("Héritage", travisIn2006.get(0).get("acquisitionMode"));

        // le registre de Connor : correction, fin retirée, suppression
        var holdings = get(a, "/" + connor + "/holdings/weapons").list();
        assertEquals("Cross Tail", holdings.get(0).get("name"));
        assertEquals("Don", holdings.get(0).get("acquisitionMode"));
        UUID link = UUID.fromString((String) holdings.get(0).get("id"));
        var cleared = new HashMap<String, Object>();
        cleared.put("to", null);
        assertEquals(200, patch(a, "/" + connor + "/holdings/weapons/" + link, Map.of("masteryLevel", "Moyen", "status", "PROVISOIRE")).status());
        assertEquals(200, patch(a, "/" + connor + "/holdings/weapons/" + link, cleared).status());
        var after = get(a, "/" + connor + "/holdings/weapons").list().get(0);
        assertEquals("Moyen", after.get("masteryLevel"));
        assertNull(after.get("to"));
        assertEquals("PROVISOIRE", after.get("validationStatus"));
        assertEquals(400, patch(a, "/" + connor + "/holdings/weapons/" + link, Map.of("couleur", "rouge")).status());
        assertEquals(404, patch(a, "/" + connor + "/holdings/weapons/" + UUID.randomUUID(), Map.of("masteryLevel", "x")).status());

        assertEquals(409, delete(a, "/registry/weapons/" + weapon).status(), "arme encore possédée");
        assertEquals(204, delete(a, "/" + connor + "/holdings/weapons/" + link).status());
        assertEquals(409, delete(a, "/registry/weapons/" + weapon).status(), "Travis la possède encore");
        UUID travisLink = UUID.fromString((String) get(a, "/" + travis + "/holdings/weapons").list().get(0).get("id"));
        assertEquals(204, delete(a, "/" + travis + "/holdings/weapons/" + travisLink).status());
        assertEquals(204, delete(a, "/registry/weapons/" + weapon).status());

        assertEquals(statsBefore, get(a, "/" + connor + "/statistics").text(), "l'acquisition d'une arme ne modifie aucune statistique");
    }

    // Scénario 9 : un pouvoir acquis en 2007 n'apparaît pas dans une consultation de 2005 ; un même pouvoir peut être partagé
    @Test
    @SuppressWarnings("unchecked")
    void pouvoirPartageEtConsultationADate() {
        var a = newAccount();
        UUID edith = character(a, "Edith Jackson");
        UUID connor = character(a, "Connor Alatir");
        UUID power = item(a, "powers", Map.of("name", "Malédiction d'Achille", "nature", "PASSIF"));

        hold(a, edith, "powers", Map.of("itemId", power.toString(), "from", year(2007), "awakened", Map.of("year", 2008, "label", "Fin d’été", "ordinal", 800),
                "to", year(2010), "masteryLevel", "Débutant", "restrictions", "Seulement près de l'eau"));
        hold(a, connor, "powers", Map.of("itemId", power.toString(), "from", year(2005)));
        assertEquals(409, post(a, "/" + edith + "/holdings/powers", Map.of("itemId", power.toString())).status(), "un pouvoir ne se rattache qu'une fois par personnage");
        assertEquals(2, ((List<?>) get(a, "/registry/powers/" + power).get("holders")).size(), "pouvoir partagé");

        assertEquals(0, section(a, edith, "?view_mode=chronological&as_of=2005", "powers").size());
        var in2008 = section(a, edith, "?view_mode=chronological&as_of=2008", "powers");
        assertEquals(1, in2008.size());
        assertEquals("Débutant", in2008.get(0).get("masteryLevel"));
        assertNull(in2008.get(0).get("to"), "la perte n'est pas encore connue en 2008");
        assertEquals(2010, ((Map<String, Object>) section(a, edith, "?view_mode=chronological&as_of=2011", "powers").get(0).get("to")).get("year"));
        assertEquals(1, section(a, edith, "", "powers").size(), "mode auteur : tout");

        var mine = get(a, "/" + edith + "/holdings/powers").list().get(0);
        assertEquals("Seulement près de l'eau", mine.get("restrictions"));
        assertEquals("Fin d’été", ((Map<?, ?>) mine.get("awakened")).get("label"));
        assertEquals(2010, ((Map<?, ?>) mine.get("to")).get("year"));
    }

    @Test
    void techniquesCombineesEtLeursPrerequis() {
        var a = newAccount();
        UUID edith = character(a, "Edith Jackson");
        UUID connor = character(a, "Connor Alatir");
        UUID weapon = item(a, "weapons", Map.of("name", "Trident"));
        UUID power = item(a, "powers", Map.of("name", "Hydromancie"));
        UUID technique = item(a, "techniques", Map.of("name", "Marée jumelle", "category", "COMBINEE"));
        // technique combinée : plusieurs utilisateurs
        hold(a, edith, "techniques", Map.of("itemId", technique.toString(), "from", year(2007), "firstUse", Map.of("year", 2007, "label", "Manhattan", "ordinal", 600)));
        hold(a, connor, "techniques", Map.of("itemId", technique.toString(), "from", year(2007)));

        var put = put(a, "/registry/techniques/" + technique + "/requirements", Map.of("weaponIds", List.of(weapon.toString()), "powerIds", List.of(power.toString(), power.toString())));
        assertEquals(200, put.status(), put.text());
        assertEquals(1, ((List<?>) put.get("requiredWeapons")).size());
        assertEquals(1, ((List<?>) put.get("requiredPowers")).size(), "pas de doublon");
        assertEquals(2, ((List<?>) put.get("holders")).size());

        assertEquals(400, put(a, "/registry/techniques/" + technique + "/requirements", Map.of("weaponIds", List.of("n'importe quoi"))).status());
        assertEquals(404, put(a, "/registry/techniques/" + technique + "/requirements", Map.of("weaponIds", List.of(UUID.randomUUID().toString()))).status());
        assertEquals(400, put(a, "/registry/techniques/" + technique + "/requirements", Map.of("armes", List.of())).status());

        assertEquals(409, delete(a, "/registry/weapons/" + weapon).status(), "exigée par une technique");
        assertEquals(409, delete(a, "/registry/powers/" + power).status());
        // une liste absente ne change rien ; une liste vide retire les exigences
        assertEquals(200, put(a, "/registry/techniques/" + technique + "/requirements", Map.of("powerIds", List.of())).status());
        assertEquals(409, delete(a, "/registry/weapons/" + weapon).status(), "l'arme est toujours exigée");
        assertEquals(204, delete(a, "/registry/powers/" + power).status());
        assertEquals(200, put(a, "/registry/techniques/" + technique + "/requirements", Map.of("weaponIds", List.of())).status());
        assertEquals(204, delete(a, "/registry/weapons/" + weapon).status());

        var mine = get(a, "/" + edith + "/holdings/techniques").list().get(0);
        assertEquals("Manhattan", ((Map<?, ?>) mine.get("firstUse")).get("label"));
        UUID link = UUID.fromString((String) mine.get("id"));
        assertEquals(200, patch(a, "/" + edith + "/holdings/techniques/" + link, Map.of("comment", "Découverte pendant la bataille")).status());
        assertEquals("Découverte pendant la bataille", get(a, "/" + edith + "/holdings/techniques").list().get(0).get("comment"));
    }

    @Test
    void specialites() {
        var a = newAccount();
        UUID c = character(a, "Will Solace");
        hold(a, c, "specialties", Map.of("name", "Soins"));
        UUID d = character(a, "Connor Alatir");
        var again = post(a, "/" + d + "/holdings/specialties", Map.of("name", "soins"));
        assertEquals(201, again.status());
        assertEquals(1, get(a, "/registry/specialties").list().size(), "même spécialité réutilisée");
        assertEquals(409, post(a, "/" + c + "/holdings/specialties", Map.of("name", "Soins")).status());
        assertEquals(400, post(a, "/" + c + "/holdings/specialties", Map.of("itemId", UUID.randomUUID().toString(), "name", "x", "couleur", "rouge")).status());
        assertEquals(404, post(a, "/" + c + "/holdings/specialties", Map.of("itemId", UUID.randomUUID().toString())).status());
        assertEquals(400, post(a, "/" + c + "/holdings/specialties", Map.of()).status(), "nom ou identifiant requis");
        assertEquals(1, section(a, c, "", "specialties").size());
        UUID link = UUID.fromString((String) get(a, "/" + c + "/holdings/specialties").list().get(0).get("id"));
        assertEquals(204, delete(a, "/" + c + "/holdings/specialties/" + link).status());
        assertEquals(0, get(a, "/" + c + "/holdings/specialties").list().size());
    }

    @Test
    void isolationEtDroits() {
        var a = newAccount();
        var b = newAccount();
        UUID ca = character(a, "Connor Alatir");
        UUID cb = character(b, "Autre Perso");
        UUID weapon = item(a, "weapons", Map.of("name", "Secret"));
        hold(a, ca, "weapons", Map.of("itemId", weapon.toString()));

        assertEquals(0, get(b, "/registry/weapons").list().size());
        assertEquals(404, get(b, "/registry/weapons/" + weapon).status());
        assertEquals(404, patch(b, "/registry/weapons/" + weapon, Map.of("name", "piraté")).status());
        assertEquals(404, delete(b, "/registry/weapons/" + weapon).status());
        assertEquals(404, get(b, "/" + ca + "/holdings/weapons").status());
        assertEquals(404, post(b, "/" + cb + "/holdings/weapons", Map.of("itemId", weapon.toString())).status(), "élément d'un autre espace");
        // un même nom peut exister dans deux espaces
        assertEquals(201, post(b, "/registry/weapons", Map.of("name", "Secret")).status());

        assertEquals(200, as("READER", a, HttpMethod.GET, "/registry/weapons", null).status());
        assertEquals(200, as("READER", a, HttpMethod.GET, "/" + ca + "/holdings/weapons", null).status());
        assertEquals(403, as("READER", a, HttpMethod.POST, "/registry/weapons", Map.of("name", "X")).status());
        assertEquals(403, as("READER", a, HttpMethod.PATCH, "/registry/weapons/" + weapon, Map.of("name", "X")).status());
        assertEquals(403, as("READER", a, HttpMethod.DELETE, "/registry/weapons/" + weapon, null).status());
        assertEquals(403, as("READER", a, HttpMethod.POST, "/" + ca + "/holdings/weapons", Map.of("name", "X")).status());
        assertEquals(403, as("READER", a, HttpMethod.PUT, "/registry/techniques/" + UUID.randomUUID() + "/requirements", Map.of()).status());
        assertTrue(get(a, "/registry/weapons/" + weapon).status() == 200);
    }
}
