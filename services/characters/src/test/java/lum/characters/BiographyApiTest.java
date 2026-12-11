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

/** Abécédaire biographique : 20 rubriques dans un ordre fixe, apparence évolutive, traits datés, consultation à une date. */
class BiographyApiTest extends ApiTestSupport {

    private UUID character(Account a) { return post(a, "", Map.of("displayName", "Connor Alatir")).id(); }
    private static Map<String, Object> year(int y) { return Map.of("year", y); }

    @SuppressWarnings("unchecked")
    private Map<String, Object> bio(Account a, UUID id, String query) { return (Map<String, Object>) get(a, "/" + id + "/biography" + query).map().get("sections"); }
    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> rows(Account a, UUID id, String query, String section) { return (List<Map<String, Object>>) bio(a, id, query).get(section); }

    @Test
    void vingtRubriquesDansLOrdreNormalise() {
        var a = newAccount();
        UUID id = character(a);
        var reply = get(a, "/" + id + "/biography");
        assertEquals(200, reply.status(), reply.text());
        @SuppressWarnings("unchecked")
        var order = (List<Map<String, Object>>) reply.get("sectionOrder");
        assertEquals(List.of("identity", "origins", "physical", "personality", "qualities", "flaws", "habits", "interests", "fears", "motivations", "goals",
                "weaknesses", "relations", "evolution", "turningPoints", "secrets", "appearances", "quotations", "plotlines", "finalSituation"),
                order.stream().map(o -> o.get("key")).toList());
        assertEquals("Faiblesses psychologiques", order.get(11).get("title"));
        @SuppressWarnings("unchecked")
        var sections = (Map<String, Object>) reply.get("sections");
        assertEquals(order.size(), sections.size(), "chaque rubrique existe, même vide");
        assertTrue(((List<?>) sections.get("qualities")).isEmpty());
    }

    @Test
    void traitsClassesParRubriqueEtValides() {
        var a = newAccount();
        UUID id = character(a);
        for (String c : List.of("PERSONNALITE", "QUALITE", "DEFAUT", "HABITUDE", "INTERET", "PEUR", "MOTIVATION", "OBJECTIF", "FAIBLESSE"))
            assertEquals(201, post(a, "/" + id + "/bio/traits", Map.of("category", c, "label", "trait " + c, "intensity", 70)).status());
        var s = bio(a, id, "");
        for (String section : List.of("personality", "qualities", "flaws", "habits", "interests", "fears", "motivations", "goals", "weaknesses"))
            assertEquals(1, ((List<?>) s.get(section)).size(), section);

        assertEquals(400, post(a, "/" + id + "/bio/traits", Map.of("category", "MAGIE", "label", "x")).status(), "catégorie inconnue");
        assertEquals(400, post(a, "/" + id + "/bio/traits", Map.of("category", "PEUR")).status(), "libellé obligatoire");
        assertEquals(400, post(a, "/" + id + "/bio/traits", Map.of("label", "x")).status(), "catégorie obligatoire");
        assertEquals(400, post(a, "/" + id + "/bio/traits", Map.of("category", "PEUR", "label", "x", "intensity", 101)).status());
        assertEquals(400, post(a, "/" + id + "/bio/traits", Map.of("category", "PEUR", "label", "x", "couleur", "rouge")).status());
        assertEquals(400, post(a, "/" + id + "/bio/traits", Map.of("category", "PEUR", "label", "x", "status", "N_IMPORTE_QUOI")).status());
        assertEquals(404, get(a, "/" + id + "/bio/inconnu").status());
    }

    @Test
    void corrigerEtSupprimerUnTrait() {
        var a = newAccount();
        UUID id = character(a);
        UUID t = post(a, "/" + id + "/bio/traits", new HashMap<>(Map.of("category", "PEUR", "label", "Le feu", "intensity", 80, "trigger", "L'incendie du camp"))).id();
        var clear = new HashMap<String, Object>();
        clear.put("intensity", null);
        clear.put("trigger", null);
        assertEquals(200, patch(a, "/" + id + "/bio/traits/" + t, Map.of("label", "La brûlure", "status", "PROVISOIRE")).status());
        assertEquals(200, patch(a, "/" + id + "/bio/traits/" + t, clear).status());
        var row = get(a, "/" + id + "/bio/traits").list().get(0);
        assertEquals("La brûlure", row.get("label"));
        assertNull(row.get("intensity"));
        assertNull(row.get("trigger"));
        assertEquals("PROVISOIRE", row.get("validationStatus"));
        assertEquals("PEUR", row.get("category"), "champ absent inchangé");
        assertEquals(400, patch(a, "/" + id + "/bio/traits/" + t, Map.of("label", " ")).status(), "libellé obligatoire");
        assertEquals(404, patch(a, "/" + id + "/bio/traits/" + UUID.randomUUID(), Map.of("label", "x")).status());
        assertEquals(204, delete(a, "/" + id + "/bio/traits/" + t).status());
        assertEquals(0, get(a, "/" + id + "/bio/traits").list().size());
        assertEquals(404, delete(a, "/" + id + "/bio/traits/" + t).status());
    }

    // « L'apparence doit pouvoir évoluer au cours du temps »
    @Test
    void apparenceEvolutiveEtConsultationADate() {
        var a = newAccount();
        UUID id = character(a);
        assertEquals(201, post(a, "/" + id + "/bio/physical", Map.of("from", year(2007), "heightCm", 175, "hairColor", "Noirs", "scars", "Cicatrice au bras")).status());
        assertEquals(201, post(a, "/" + id + "/bio/physical", Map.of("from", year(2004), "heightCm", 150, "hairColor", "Châtains")).status());
        var all = rows(a, id, "", "physical");
        assertEquals(List.of(150, 175), all.stream().map(r -> r.get("heightCm")).toList(), "triés dans l'ordre du temps");
        var in2005 = rows(a, id, "?view_mode=chronological&as_of=2005", "physical");
        assertEquals(1, in2005.size());
        assertEquals("Châtains", in2005.get(0).get("hairColor"));
        assertEquals(0, rows(a, id, "?view_mode=chronological&as_of=2003", "physical").size());
        assertEquals(400, post(a, "/" + id + "/bio/physical", Map.of("heightCm", 5000)).status());
        assertEquals(400, get(a, "/" + id + "/biography?view_mode=reader").status(), "mode lecteur : la date de lecture est obligatoire");
        assertEquals(400, get(a, "/" + id + "/biography?view_mode=chronological").status(), "année requise");
    }

    @Test
    void traitsDatesEtFinConnue() {
        var a = newAccount();
        UUID id = character(a);
        assertEquals(201, post(a, "/" + id + "/bio/traits", Map.of("category", "QUALITE", "label", "Loyal", "from", year(2007), "to", year(2010))).status());
        assertEquals(0, rows(a, id, "?view_mode=chronological&as_of=2005", "qualities").size(), "pas encore acquis");
        var in2008 = rows(a, id, "?view_mode=chronological&as_of=2008", "qualities");
        assertEquals(1, in2008.size());
        assertNull(in2008.get(0).get("to"), "la fin n'est pas encore connue en 2008");
        assertEquals(2010, ((Map<?, ?>) rows(a, id, "?view_mode=chronological&as_of=2011", "qualities").get(0).get("to")).get("year"));
    }

    @Test
    void evolutionPersonnelleEtEvenementsDeterminants() {
        var a = newAccount();
        UUID id = character(a);
        assertEquals(201, post(a, "/" + id + "/bio/development", Map.of("description", "Il apprend à faire confiance", "date", year(2006), "emotionalState", "Apaisé", "goals", "Protéger le camp")).status());
        assertEquals(201, post(a, "/" + id + "/bio/development", Map.of("kind", "EVENEMENT_DETERMINANT", "description", "Perte d'un frère", "date", year(2007), "consequences", "Isolement")).status());
        assertEquals(1, rows(a, id, "", "evolution").size());
        assertEquals("Perte d'un frère", rows(a, id, "", "turningPoints").get(0).get("description"));
        assertEquals(0, rows(a, id, "?view_mode=chronological&as_of=2006", "turningPoints").size());
        assertEquals(400, post(a, "/" + id + "/bio/development", Map.of("kind", "AUTRE", "description", "x")).status());
        assertEquals(400, post(a, "/" + id + "/bio/development", Map.of("kind", "EVOLUTION")).status(), "description obligatoire");
    }

    @Test
    void citationsEtSituationFinale() {
        var a = newAccount();
        UUID id = character(a);
        UUID q = post(a, "/" + id + "/bio/quotations", Map.of("text", "On ne laisse personne derrière.", "context", "Avant Manhattan", "date", year(2007))).id();
        assertEquals(400, post(a, "/" + id + "/bio/quotations", Map.of("context", "sans texte")).status());
        assertEquals(1, rows(a, id, "", "quotations").size());
        assertEquals(0, rows(a, id, "?view_mode=chronological&as_of=2006", "quotations").size());
        assertEquals(200, patch(a, "/" + id + "/bio/quotations/" + q, Map.of("text", "On n'abandonne personne.")).status());
        assertEquals("On n'abandonne personne.", rows(a, id, "", "quotations").get(0).get("text"));

        assertEquals(200, patch(a, "/" + id, Map.of("finalSituation", "Chef du camp, retiré dans le Maine")).status());
        assertEquals("Chef du camp, retiré dans le Maine", bio(a, id, "").get("finalSituation"));
        assertEquals("Chef du camp, retiré dans le Maine", get(a, "/" + id).get("finalSituation"));
        var clear = new HashMap<String, Object>();
        clear.put("finalSituation", null);
        assertEquals(200, patch(a, "/" + id, clear).status());
        assertNull(bio(a, id, "").get("finalSituation"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void originsEtApparitionsViennentDesMemesDonnees() {
        var a = newAccount();
        UUID id = post(a, "", Map.of("displayName", "Connor Alatir", "origin", "New York", "familyNote", "Frère de Travis")).id();
        assertEquals(201, post(a, "/" + id + "/memberships", Map.of("organization", "Hermès", "relationKind", "PARENT", "status", "PROVISOIRE", "from", year(1992))).status());
        var origins = (Map<String, Object>) bio(a, id, "").get("origins");
        assertEquals("New York", origins.get("origin"));
        assertEquals("Frère de Travis", origins.get("familyNote"));
        var parent = ((List<Map<String, Object>>) origins.get("parents")).get(0);
        assertEquals("Hermès", parent.get("organization"));
        assertEquals("PROVISOIRE", parent.get("validationStatus"));

        jdbc.sql("insert into character_appearances(id, workspace_id, character_id, chapter_id, book_id, importance, mention_count) values (:i,:w,:c,:ch,:b,3,5)")
                .param("i", UUID.randomUUID()).param("w", a.workspaceId()).param("c", id).param("ch", UUID.randomUUID()).param("b", UUID.randomUUID()).update();
        var appearances = rows(a, id, "", "appearances");
        assertEquals(1, appearances.size());
        assertEquals(5, appearances.get(0).get("mentionCount"));
        var identity = (Map<String, Object>) bio(a, id, "").get("identity");
        assertEquals("Connor Alatir", identity.get("displayName"));
    }

    @Test
    void isolationEtDroits() {
        var a = newAccount();
        var b = newAccount();
        UUID id = character(a);
        UUID t = post(a, "/" + id + "/bio/traits", Map.of("category", "PEUR", "label", "Le feu")).id();
        assertEquals(404, get(b, "/" + id + "/biography").status());
        assertEquals(404, get(b, "/" + id + "/bio/traits").status());
        assertEquals(404, post(b, "/" + id + "/bio/traits", Map.of("category", "PEUR", "label", "x")).status());
        assertEquals(404, patch(b, "/" + id + "/bio/traits/" + t, Map.of("label", "piraté")).status());
        assertEquals(404, delete(b, "/" + id + "/bio/traits/" + t).status());
        assertEquals(200, as("READER", a, HttpMethod.GET, "/" + id + "/biography", null).status());
        assertEquals(403, as("READER", a, HttpMethod.POST, "/" + id + "/bio/traits", Map.of("category", "PEUR", "label", "x")).status());
        assertEquals(403, as("READER", a, HttpMethod.PATCH, "/" + id + "/bio/traits/" + t, Map.of("label", "x")).status());
        assertEquals(403, as("READER", a, HttpMethod.DELETE, "/" + id + "/bio/traits/" + t, null).status());
        assertEquals("Le feu", get(a, "/" + id + "/bio/traits").list().get(0).get("label"));
    }
}
