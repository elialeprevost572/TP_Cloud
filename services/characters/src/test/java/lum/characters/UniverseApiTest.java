package lum.characters;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lum.characters.CatalogStructure.Book;
import org.junit.jupiter.api.Test;

/** Univers déduits des livres où un personnage figure et de la période où il possède, ou choisis par l'utilisateur. */
class UniverseApiTest extends ApiTestSupport {

    private final UUID A = UUID.randomUUID(), B = UUID.randomUUID(), C = UUID.randomUUID();
    private final UUID t1 = UUID.randomUUID(), t2 = UUID.randomUUID(), t3 = UUID.randomUUID(), t4 = UUID.randomUUID();

    private void structure() {
        // Tome 1 (univers A, 2004), tomes 2 et 3 (univers B, 2006 et 2007), tome 4 (univers C, 2008)
        TestCatalogStructure.BOOKS.put(t1, new Book(t1, null, Set.of(A), 20040000, 20040000));
        TestCatalogStructure.BOOKS.put(t2, new Book(t2, null, Set.of(B), 20060000, 20060000));
        TestCatalogStructure.BOOKS.put(t3, new Book(t3, null, Set.of(B), 20070000, 20070000));
        TestCatalogStructure.BOOKS.put(t4, new Book(t4, null, Set.of(C), 20080000, 20080000));
    }

    private UUID character(Account a, String name, UUID... books) {
        UUID id = post(a, "", Map.of("displayName", name)).id();
        for (UUID b : books) assertEquals(201, post(a, "/" + id + "/books", Map.of("bookId", b, "linkType", "MEMBER")).status());
        return id;
    }

    private Set<String> universes(Account a, String entity, UUID id) {
        var r = get(a, "/universes/of?entity=" + entity + "&entityId=" + id);
        assertEquals(200, r.status(), r.text());
        @SuppressWarnings("unchecked")
        var eff = (List<String>) r.get("effective");
        return new HashSet<>(eff);
    }

    private Map<String, Object> own(int from, Integer to) {
        Map<String, Object> m = new HashMap<>();
        m.put("from", Map.of("year", from));
        if (to != null) m.put("to", Map.of("year", to));
        return m;
    }

    @Test
    void deductionDesUniversParLesLivresEtLesPeriodes() {
        structure();
        var a = newAccount();
        UUID toto = character(a, "Toto", t1, t2, t3), titi = character(a, "Titi", t4);
        assertEquals(Set.of(A.toString(), B.toString()), universes(a, "CHARACTER", toto), "un personnage dans des tomes de deux univers");
        assertEquals(Set.of(C.toString()), universes(a, "CHARACTER", titi));

        // L'arme possédée par Toto de 2004 à 2007 appartient à A et B
        Map<String, Object> item = own(2004, 2007);
        item.put("name", "JouJou Magique");
        assertEquals(201, post(a, "/" + toto + "/holdings/weapons", item).status());
        UUID joujou = UUID.fromString((String) get(a, "/registry/weapons").list().get(0).get("id"));
        assertEquals(Set.of(A.toString(), B.toString()), universes(a, "WEAPON", joujou));

        // Une arme possédée à partir de 2008 par un personnage du tome 4 n'est pas dans l'univers de Toto
        Map<String, Object> epee = own(2008, null);
        epee.put("name", "Épée");
        assertEquals(201, post(a, "/" + titi + "/holdings/weapons", epee).status());
        UUID epeeId = get(a, "/registry/weapons").list().stream().filter(w -> "Épée".equals(w.get("name"))).map(w -> UUID.fromString((String) w.get("id"))).findFirst().orElseThrow();
        assertEquals(Set.of(C.toString()), universes(a, "WEAPON", epeeId));

        // JouJou passe ensuite à Titi : elle appartient aussi à l'univers C, sans perdre A et B
        Map<String, Object> passed = own(2008, null);
        passed.put("itemId", joujou);
        assertEquals(201, post(a, "/" + titi + "/holdings/weapons", passed).status());
        assertEquals(Set.of(A.toString(), B.toString(), C.toString()), universes(a, "WEAPON", joujou));

        // Organisation A pendant le tome 1, organisation B pendant le tome 2 (même personnage dans trois tomes)
        Map<String, Object> m1 = own(2004, 2004);
        m1.put("organization", "Org A");
        m1.put("orgType", "FACTION");
        Map<String, Object> m2 = own(2006, 2006);
        m2.put("organization", "Org B");
        m2.put("orgType", "FACTION");
        assertEquals(201, post(a, "/" + toto + "/memberships", m1).status());
        assertEquals(201, post(a, "/" + toto + "/memberships", m2).status());
        var orgs = get(a, "/organizations").list();
        UUID orgA = UUID.fromString((String) orgs.stream().filter(o -> "Org A".equals(o.get("name"))).findFirst().orElseThrow().get("id"));
        UUID orgB = UUID.fromString((String) orgs.stream().filter(o -> "Org B".equals(o.get("name"))).findFirst().orElseThrow().get("id"));
        assertEquals(Set.of(A.toString()), universes(a, "ORGANIZATION", orgA));
        assertEquals(Set.of(B.toString()), universes(a, "ORGANIZATION", orgB));
    }

    @Test
    void choixExplicitEtAucunUnivers() {
        structure();
        var a = newAccount();
        UUID toto = character(a, "Toto", t1);
        assertEquals(Set.of(A.toString()), universes(a, "CHARACTER", toto));
        // Univers choisis : ils remplacent la déduction
        assertEquals(200, put(a, "/universes/of", Map.of("entity", "CHARACTER", "entityId", toto, "universeIds", List.of(B, C), "mode", "AUTO")).status());
        assertEquals(Set.of(B.toString(), C.toString()), universes(a, "CHARACTER", toto));
        // N'appartient à rien : respecté même si la déduction trouverait A
        assertEquals(200, put(a, "/universes/of", Map.of("entity", "CHARACTER", "entityId", toto, "universeIds", List.of(), "mode", "NONE")).status());
        assertEquals(Set.of(), universes(a, "CHARACTER", toto));
        // Retour à la déduction automatique
        assertEquals(200, put(a, "/universes/of", Map.of("entity", "CHARACTER", "entityId", toto, "universeIds", List.of(), "mode", "AUTO")).status());
        assertEquals(Set.of(A.toString()), universes(a, "CHARACTER", toto));
        assertEquals(404, put(a, "/universes/of", Map.of("entity", "CHARACTER", "entityId", UUID.randomUUID(), "universeIds", List.of(), "mode", "AUTO")).status());
        assertEquals(400, put(a, "/universes/of", Map.of("entity", "SORCIER", "entityId", toto, "universeIds", List.of(), "mode", "AUTO")).status());
    }

    @Test
    void filtreParUniversSurLesListes() {
        structure();
        var a = newAccount();
        UUID toto = character(a, "Toto", t1, t2), titi = character(a, "Titi", t4), rien = character(a, "Sans livre");
        assertEquals(3, get(a, "").list().size());
        assertEquals(List.of("Toto"), get(a, "?universeId=" + A).list().stream().map(c -> c.get("displayName")).toList());
        assertEquals(List.of("Toto"), get(a, "?universeId=" + B).list().stream().map(c -> c.get("displayName")).toList());
        assertEquals(List.of("Titi"), get(a, "?universeId=" + C).list().stream().map(c -> c.get("displayName")).toList());
        post(a, "/relationships", Map.of("characterAId", toto, "characterBId", titi, "kind", "AMITIE"));
        post(a, "/relationships", Map.of("characterAId", toto, "characterBId", rien, "kind", "AMITIE"));
        assertEquals(0, get(a, "/relationships?universeId=" + A).list().size(), "les deux personnages d'un lien doivent être dans l'univers");
        assertEquals(Set.of(), universes(a, "CHARACTER", rien));
    }
}
