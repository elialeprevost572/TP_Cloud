package lum.characters;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

class CharacterApiTest extends ApiTestSupport {

    private static Map<String, String> name(String kind, String value) { return Map.of("kind", kind, "value", value); }

    private UUID create(Account a, String first, String last) {
        var r = post(a, "", Map.of("names", List.of(name("PRENOM", first), name("NOM", last))));
        assertEquals(201, r.status(), r.text());
        return r.id();
    }

    @SuppressWarnings("unchecked")
    private static List<String> aliasValues(Reply r) {
        return ((List<Map<String, Object>>) r.get("aliases")).stream().map(m -> (String) m.get("value")).toList();
    }

    private Reply sheet(Account a, UUID id, String query) { return get(a, "/" + id + "/bingo-book" + query); }

    @Test
    void creationAvecPlusieursPrenomsGenereLeNomAfficheEtLesAlias() {
        var a = newAccount();
        var r = post(a, "", Map.of("names", List.of(name("PRENOM", "Connor"), name("PRENOM", "Conn"), name("DEUXIEME_PRENOM", "Lee"),
                name("NOM", "Alatir")), "gender", "Masculin", "species", "Demi-dieu", "importance", 5, "birthYear", 1992,
                "origin", "New York", "familyNote", "Un frère, Travis"));
        assertEquals(201, r.status(), r.text());
        assertEquals("Connor Lee Alatir", r.get("displayName"));
        assertEquals("New York", r.get("origin"));
        assertEquals("Un frère, Travis", r.get("familyNote"));
        var aliases = aliasValues(r);
        assertTrue(aliases.containsAll(List.of("Connor", "Conn", "Alatir", "Connor Alatir", "Conn Alatir")), aliases.toString());
    }

    @Test
    void creationRefuseLesDonneesInvalides() {
        var a = newAccount();
        assertEquals(400, post(a, "", Map.of("names", List.of())).status(), "aucun nom");
        assertEquals(400, post(a, "", Map.of("displayName", "  ")).status(), "nom vide");
        assertEquals(400, post(a, "", Map.of("names", List.of(name("SURNOM", "X")))).status(), "type de nom inconnu");
        assertEquals(400, post(a, "", Map.of("names", List.of(name("PRENOM", "X")), "importance", 6)).status(), "importance > 5");
        assertEquals(201, post(a, "", Map.of("displayName", "Edith Jackson")).status(), "nom complet seul : découpé en prénom et nom");
    }

    // Scénario 2 : un personnage récurrent reste une seule fiche, rattachée à plusieurs tomes
    @Test
    void unPersonnageRattacheACinqLivresResteUnique() {
        var a = newAccount();
        List<UUID> books = java.util.stream.IntStream.range(0, 5).mapToObj(i -> UUID.randomUUID()).toList();
        UUID series = UUID.randomUUID();
        var body = new HashMap<String, Object>();
        body.put("names", List.of(name("PRENOM", "Connor"), name("NOM", "Alatir")));
        body.put("books", books.stream().map(b -> Map.of("bookId", b.toString(), "seriesId", series.toString())).toList());
        var r = post(a, "", body);
        assertEquals(5, ((List<?>) r.get("books")).size());
        UUID id = r.id();

        // rattacher deux fois le même livre ne crée ni doublon de rattachement ni nouveau personnage
        assertEquals(201, post(a, "/" + id + "/books", Map.of("bookId", books.get(0).toString())).status());
        assertEquals(5, ((List<?>) get(a, "/" + id).get("books")).size());
        assertEquals(1, get(a, "?q=alatir").list().size());
        for (UUID b : books) assertEquals(List.of(id.toString()), get(a, "?bookId=" + b).list().stream().map(m -> m.get("id")).toList());
        assertEquals(1, get(a, "?seriesId=" + series).list().size());

        // détacher d'un livre
        assertEquals(204, delete(a, "/" + id + "/books/" + books.get(0)).status());
        assertEquals(4, ((List<?>) get(a, "/" + id).get("books")).size());
        assertEquals(0, get(a, "?bookId=" + books.get(0)).list().size());
        assertEquals(404, delete(a, "/" + id + "/books/" + books.get(0)).status(), "déjà détaché");
    }

    @Test
    void modificationPartielleEtEffacementDUnChamp() {
        var a = newAccount();
        UUID id = create(a, "Edith", "Jackson");
        patch(a, "/" + id, Map.of("species", "Demi-dieu", "description", "Fille de Poséidon", "importance", 4, "birthYear", 1993));
        var r = get(a, "/" + id);
        assertEquals("Demi-dieu", r.get("species"));
        assertEquals(4, r.get("importance"));
        assertEquals(1993, r.get("birthYear"));

        // un champ absent n'est pas touché
        patch(a, "/" + id, Map.of("gender", "Féminin"));
        r = get(a, "/" + id);
        assertEquals("Féminin", r.get("gender"));
        assertEquals("Demi-dieu", r.get("species"));
        assertEquals("Fille de Poséidon", r.get("description"));

        // un champ à null est vidé
        var clear = new HashMap<String, Object>();
        clear.put("species", null);
        clear.put("birthYear", null);
        r = patch(a, "/" + id, clear);
        assertNull(r.get("species"));
        assertNull(r.get("birthYear"));
        assertEquals("Fille de Poséidon", r.get("description"));

        assertEquals(400, patch(a, "/" + id, Map.of("importance", 9)).status());
        assertEquals(400, patch(a, "/" + id, Map.of("displayName", "Pirate")).status(), "le nom affiché se déduit des noms");
        assertEquals(404, patch(a, "/" + UUID.randomUUID(), Map.of("gender", "x")).status());
    }

    @Test
    void changerLesNomsRecalculeLeNomAfficheEtGardeLesAliasManuels() {
        var a = newAccount();
        UUID id = create(a, "Will", "Solace");
        post(a, "/" + id + "/aliases", Map.of("value", "Doc", "category", "SURNOM"));
        var r = patch(a, "/" + id, Map.of("names", List.of(name("PRENOM", "William"), name("PRENOM", "Will"), name("NOM", "Solace"))));
        assertEquals("William Solace", r.get("displayName"));
        var aliases = aliasValues(r);
        assertTrue(aliases.containsAll(List.of("William", "Will", "Solace", "William Solace", "Will Solace", "Doc")), aliases.toString());
        assertEquals(400, patch(a, "/" + id, Map.of("names", List.of())).status(), "il faut au moins un nom");
        assertEquals(400, patch(a, "/" + id, Map.of("names", List.of(name("PRENOM", "  ")))).status());
        assertEquals("William Solace", get(a, "/" + id).get("displayName"), "aucun changement après un refus");
        // l'analyse est prévenue : l'événement de dictionnaire est dans l'outbox
        long events = jdbc.sql("select count(*) from outbox where event_type = 'CharacterDictionaryChanged' and workspace_id = :w")
                .param("w", a.workspaceId()).query(Long.class).single();
        assertTrue(events >= 3, "événements publiés : " + events);
    }

    @Test
    void ageCalculeADateDonnee() {
        var a = newAccount();
        UUID id = post(a, "", Map.of("names", List.of(name("PRENOM", "Connor")), "birthYear", 1992)).id();
        @SuppressWarnings("unchecked")
        var age = (Map<String, Object>) sheet(a, id, "?view_mode=chronological&as_of=2005").get("age");
        assertEquals("CALCULE", age.get("kind"));
        assertEquals(13, age.get("value"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void statutNarratifAvecHistorique() {
        var a = newAccount();
        UUID id = create(a, "Aidan", "Khan");
        assertEquals("VIVANT", sheet(a, id, "").get("narrativeStatus"));

        assertEquals(201, post(a, "/" + id + "/events", Map.of("kind", "DISPARITION", "date", Map.of("year", 2006))).status());
        assertEquals(201, post(a, "/" + id + "/events", Map.of("kind", "RESURRECTION", "date", Map.of("year", 2007, "label", "Début d'été", "ordinal", 200))).status());
        assertEquals(201, post(a, "/" + id + "/events", Map.of("kind", "DECES", "date", Map.of("year", 2007, "label", "Manhattan", "ordinal", 600),
                "status", "PROVISOIRE", "comment", "Mort au combat")).status());
        assertEquals(400, post(a, "/" + id + "/events", Map.of("kind", "N_IMPORTE_QUOI")).status());

        assertEquals("DISPARU", sheet(a, id, "?view_mode=chronological&as_of=2006").get("narrativeStatus"));
        assertEquals("RESSUSCITE", sheet(a, id, "?view_mode=chronological&as_of=2007&as_of_ordinal=300").get("narrativeStatus"));
        assertEquals("DECEDE", sheet(a, id, "?view_mode=chronological&as_of=2007&as_of_ordinal=700").get("narrativeStatus"));
        assertEquals("DECEDE", sheet(a, id, "").get("narrativeStatus"));
        assertEquals("VIVANT", sheet(a, id, "?view_mode=chronological&as_of=2005").get("narrativeStatus"), "avant tout événement");

        var events = get(a, "/" + id + "/life-events").list();
        assertEquals(List.of("DISPARITION", "RESURRECTION", "DECES"), events.stream().map(e -> e.get("category")).toList());
        assertEquals("PROVISOIRE", events.get(2).get("validationStatus"));

        // retirer le décès : le statut revient à « ressuscité » et l'événement orphelin disparaît
        UUID death = UUID.fromString((String) events.get(2).get("id"));
        assertEquals(204, delete(a, "/" + id + "/life-events/" + death).status());
        assertEquals("RESSUSCITE", sheet(a, id, "").get("narrativeStatus"));
        assertEquals(0L, jdbc.sql("select count(*) from events where id = :e").param("e", death).query(Long.class).single());
        assertEquals(404, delete(a, "/" + id + "/life-events/" + death).status());
    }

    @Test
    @SuppressWarnings("unchecked")
    void parentDivinAjouteEtRetire() {
        var a = newAccount();
        UUID id = create(a, "Connor", "Alatir");
        assertEquals(201, post(a, "/" + id + "/memberships", Map.of("organization", "Hermès", "relationKind", "PARENT", "status", "PROVISOIRE")).status());
        assertEquals(201, post(a, "/" + id + "/memberships", Map.of("organization", "Bungalow 11", "orgType", "BUNGALOW", "from", Map.of("year", 2004))).status());

        var parents = get(a, "/" + id + "/memberships?kind=PARENT").list();
        assertEquals(1, parents.size());
        assertEquals("Hermès", parents.get(0).get("organization"));
        assertEquals("PROVISOIRE", parents.get(0).get("validationStatus"));
        assertEquals(2, get(a, "/" + id + "/memberships").list().size());

        var section = (List<Map<String, Object>>) ((Map<String, Object>) sheet(a, id, "").get("sections")).get("parent");
        assertEquals("Hermès", section.get(0).get("organization"));

        UUID pid = UUID.fromString((String) parents.get(0).get("id"));
        assertEquals(204, delete(a, "/" + id + "/memberships/" + pid).status());
        assertEquals(0, get(a, "/" + id + "/memberships?kind=PARENT").list().size());
        assertEquals(1, get(a, "/" + id + "/memberships").list().size(), "l'autre appartenance reste");
        assertEquals(404, delete(a, "/" + id + "/memberships/" + pid).status());
    }

    @Test
    void suppressionLogiqueGardeLHistorique() {
        var a = newAccount();
        UUID id = create(a, "Luke", "Castellan");
        assertEquals(204, delete(a, "/" + id).status());
        assertEquals(404, get(a, "/" + id).status());
        assertEquals(0, get(a, "?q=castellan").list().size());
        assertEquals(1L, jdbc.sql("select count(*) from characters where id = :i and deleted_at is not null").param("i", id).query(Long.class).single());
    }

    @Test
    void isolationEntreEspacesEtDroits() {
        var a = newAccount();
        var b = newAccount();
        UUID id = create(a, "Secret", "DeA");

        assertEquals(0, get(b, "").list().size());
        assertEquals(404, get(b, "/" + id).status());
        assertEquals(404, patch(b, "/" + id, Map.of("gender", "x")).status());
        assertEquals(404, delete(b, "/" + id).status());
        assertEquals(404, get(b, "/" + id + "/life-events").status());
        assertEquals(404, call(HttpMethod.GET, "", token(b.userId(), b.workspaceId(), "OWNER"), a.workspaceId(), null).status(), "espace étranger");

        assertEquals(200, as("READER", a, HttpMethod.GET, "/" + id, null).status());
        assertEquals(403, as("READER", a, HttpMethod.POST, "", Map.of("displayName", "Nouveau Venu")).status());
        assertEquals(403, as("READER", a, HttpMethod.PATCH, "/" + id, Map.of("gender", "x")).status());
        assertEquals(403, as("READER", a, HttpMethod.DELETE, "/" + id, null).status());
        assertEquals(403, as("READER", a, HttpMethod.POST, "/" + id + "/events", Map.of("kind", "DECES")).status());
        assertEquals(403, as("READER", a, HttpMethod.DELETE, "/" + id + "/books/" + UUID.randomUUID(), null).status());
        assertEquals(201, as("AUTHOR", a, HttpMethod.POST, "", Map.of("displayName", "Par Auteur")).status());
        assertFalse(get(a, "").list().isEmpty());
    }
}
