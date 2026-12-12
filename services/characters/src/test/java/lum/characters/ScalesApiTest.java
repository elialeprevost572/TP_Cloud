package lum.characters;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lum.characters.CatalogStructure.Book;
import org.junit.jupiter.api.Test;

/** Échelles de rangs, statistiques et moments propres à un tome ou à une série ; héritage de l'échelle globale. */
class ScalesApiTest extends ApiTestSupport {

    private final UUID series = UUID.randomUUID(), t1 = UUID.randomUUID(), t2 = UUID.randomUUID(), other = UUID.randomUUID();

    private void structure() {
        TestCatalogStructure.BOOKS.put(t1, new Book(t1, series, Set.of(), null, null));
        TestCatalogStructure.BOOKS.put(t2, new Book(t2, series, Set.of(), null, null));
        TestCatalogStructure.BOOKS.put(other, new Book(other, null, Set.of(), null, null));
    }

    private List<String> codes(Account a, String query) {
        return get(a, "/ranking/ranks" + query).list().stream().map(r -> (String) r.get("code")).toList();
    }

    @SuppressWarnings("unchecked")
    private List<String> indicators(Account a, String query) {
        return ((List<Map<String, Object>>) get(a, "/stats/system" + query).get("indicators")).stream().map(i -> (String) i.get("code")).toList();
    }

    private Map<String, Object> date(UUID book, int year, String label) {
        Map<String, Object> d = new HashMap<>();
        d.put("year", year);
        if (label != null) d.put("label", label);
        if (book != null) d.put("bookId", book);
        return d;
    }

    @Test
    void echelleDeRangsDUnTomeHeriteDeLaGlobaleEtSePersonnalise() {
        structure();
        var a = newAccount();
        var global = codes(a, "");
        assertEquals(global, codes(a, "?bookId=" + t1), "un tome neuf prend l'échelle actuelle");
        assertEquals("GLOBAL", get(a, "/scales/ranking/scope?bookId=" + t1).get("source"));
        // Modifier avant de personnaliser est refusé
        assertEquals(409, post(a, "/ranking/ranks?bookId=" + t1, Map.of("code", "Z")).status());
        assertEquals(200, post(a, "/scales/ranking/override?bookId=" + t1, Map.of()).status());
        assertEquals(201, post(a, "/ranking/ranks?bookId=" + t1, Map.of("code", "Z")).status());
        assertEquals("BOOK", get(a, "/scales/ranking/scope?bookId=" + t1).get("source"));
        assertTrue(codes(a, "?bookId=" + t1).contains("Z"));
        assertTrue(!codes(a, "").contains("Z"), "l'échelle globale n'est pas touchée");
        assertTrue(!codes(a, "?bookId=" + t2).contains("Z"), "un autre tome non plus");
        // L'échelle de la série s'applique à ses tomes qui n'ont pas la leur
        assertEquals(200, post(a, "/scales/ranking/override?seriesId=" + series, Map.of()).status());
        assertEquals(201, post(a, "/ranking/ranks?seriesId=" + series, Map.of("code", "Y")).status());
        assertTrue(codes(a, "?bookId=" + t2).contains("Y"), "t2 hérite de sa série");
        assertTrue(!codes(a, "?bookId=" + t1).contains("Y"), "t1 garde la sienne");
        assertEquals("SERIES", get(a, "/scales/ranking/scope?bookId=" + t2).get("source"));
        // Retour à l'héritage
        assertEquals(200, delete(a, "/scales/ranking/override?bookId=" + t1).status());
        assertTrue(codes(a, "?bookId=" + t1).contains("Y"), "t1 retombe sur la série");
    }

    @SuppressWarnings("unchecked")
    @Test
    void statistiquesDUnTomeEtRelevesSelonLeTome() {
        structure();
        var a = newAccount();
        UUID c = post(a, "", Map.of("displayName", "Connor")).id();
        assertEquals(List.of("FOR", "VIT", "TEC", "POU", "END"), indicators(a, "?bookId=" + t1));
        assertEquals(200, post(a, "/scales/stats/override?bookId=" + t1, Map.of()).status());
        assertEquals(201, post(a, "/stats/system/indicators?bookId=" + t1, Map.of("code", "MAG", "label", "Magie")).status());
        assertEquals(200, patch(a, "/stats/system/indicators/FOR?bookId=" + t1, Map.of("label", "Puissance")).status());
        assertEquals(List.of("FOR", "VIT", "TEC", "POU", "END", "MAG"), indicators(a, "?bookId=" + t1));
        assertEquals(List.of("FOR", "VIT", "TEC", "POU", "END"), indicators(a, ""), "global inchangé");

        // Un relevé daté dans le tome 1 accepte MAG ; dans le tome 2 (échelle globale) non
        Map<String, Object> inT1 = new HashMap<>();
        inT1.put("date", date(t1, 2007, null));
        inT1.put("values", Map.of("FOR", 60, "VIT", 60, "TEC", 60, "POU", 60, "END", 60, "MAG", 90));
        assertEquals(201, post(a, "/" + c + "/snapshots", inT1).status());
        Map<String, Object> inT2 = new HashMap<>(inT1);
        inT2.put("date", date(t2, 2007, null));
        assertEquals(400, post(a, "/" + c + "/snapshots", inT2).status(), "MAG n'existe pas dans l'échelle du tome 2");
        inT2.put("values", Map.of("FOR", 10));
        assertEquals(201, post(a, "/" + c + "/snapshots", inT2).status());

        var stats = get(a, "/" + c + "/statistics").map();
        assertEquals(List.of("FOR", "VIT", "TEC", "POU", "END", "MAG"), stats.get("indicators"));
        var snaps = (List<Map<String, Object>>) stats.get("snapshots");
        assertEquals(2, snaps.size());
        var withMag = snaps.stream().filter(s -> ((Map<String, Object>) s.get("values")).get("MAG") != null).findFirst().orElseThrow();
        assertEquals(65.0, ((Number) withMag.get("average")).doubleValue(), 0.001, "moyenne sur les 6 indicateurs du tome 1");
        // L'échelle personnalisée d'un tome utilisé ne se retire pas
        assertEquals(409, delete(a, "/scales/stats/override?bookId=" + t1).status());
        assertEquals(409, delete(a, "/stats/system/indicators/MAG?bookId=" + t1).status(), "valeur saisie");
    }

    @SuppressWarnings("unchecked")
    @Test
    void rangsEtMomentsSontPropresAuTome() {
        structure();
        var a = newAccount();
        UUID c = post(a, "", Map.of("displayName", "Connor")).id();
        assertEquals(200, post(a, "/scales/ranking/override?bookId=" + t1, Map.of()).status());
        assertEquals(201, post(a, "/ranking/ranks?bookId=" + t1, Map.of("code", "Z")).status());
        assertEquals(201, post(a, "/" + c + "/ranks", Map.of("code", "Z", "date", date(t1, 2007, null))).status());
        // Le code Z n'est pas dans l'échelle du tome 2 : il y est ajouté, sans toucher à celle du tome 1
        assertEquals(201, post(a, "/" + c + "/ranks", Map.of("code", "C", "date", date(t2, 2007, null))).status());

        // Même année, même moment, deux tomes : deux dates distinctes avec chacune sa place
        for (UUID book : List.of(t1, t2)) {
            Map<String, Object> body = new HashMap<>();
            body.put("date", date(book, 2007, "Bataille de Manhattan"));
            body.put("values", Map.of("FOR", 50));
            if (book == t2) body.put("eventName", "Autre chose");
            assertEquals(201, post(a, "/" + c + "/snapshots", body).status());
        }
        assertEquals(1, get(a, "/moments?bookId=" + t1).list().size());
        assertEquals(1, get(a, "/moments?bookId=" + t2).list().size());
        assertEquals(0, get(a, "/moments").list().size(), "bibliothèque globale vide");
        // Un moment créé dans le tome 2 ne se retrouve pas dans le tome 1
        assertEquals(201, post(a, "/moments", Map.of("label", "Après la bataille", "bookId", t2)).status());
        assertEquals(2, get(a, "/moments?bookId=" + t2).list().size());
        assertEquals(1, get(a, "/moments?bookId=" + t1).list().size());
        assertEquals(409, post(a, "/moments", Map.of("label", "après la bataille", "bookId", t2)).status());
        assertEquals(201, post(a, "/moments", Map.of("label", "Après la bataille", "bookId", t1)).status(), "le même nom peut exister dans un autre tome");

        // L'ordre dans l'année est propre à chaque tome
        Map<String, Object> before = new HashMap<>();
        before.put("year", 2007);
        before.put("label", "Veille");
        before.put("atStart", true);
        before.put("bookId", t1);
        Map<String, Object> snap = new HashMap<>();
        snap.put("date", before);
        snap.put("values", Map.of("FOR", 1));
        assertEquals(201, post(a, "/" + c + "/snapshots", snap).status());
        List<String> year1 = get(a, "/moments/years/2007?bookId=" + t1).list().stream().map(m -> (String) m.get("label")).toList();
        List<String> year2 = get(a, "/moments/years/2007?bookId=" + t2).list().stream().map(m -> (String) m.get("label")).toList();
        assertEquals(List.of("Veille", "Bataille de Manhattan"), year1);
        assertEquals(List.of("Bataille de Manhattan"), year2);
        // Les dates renvoyées indiquent leur tome
        var rank = get(a, "/" + c + "/ranks").list().stream().filter(r -> "Z".equals(r.get("code"))).findFirst().orElseThrow();
        assertEquals(t1.toString(), ((Map<String, Object>) rank.get("date")).get("bookId"));
    }
}
