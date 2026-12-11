package lum.characters;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Moments : noms libres, ordre réglé année par année, nettoyage des dates et événements inutilisés. */
class MomentApiTest extends ApiTestSupport {

    private UUID character(Account a) { return post(a, "", Map.of("displayName", "Connor")).id(); }

    private List<String> labels(Account a) {
        return get(a, "/moments").list().stream().map((m) -> (String) m.get("label")).toList();
    }

    private Map<String, Object> date(int year, String label, String after, boolean atStart) {
        Map<String, Object> d = new HashMap<>();
        d.put("year", year);
        d.put("label", label);
        if (after != null) d.put("placeAfter", after);
        if (atStart) d.put("atStart", true);
        return d;
    }

    private UUID snapshot(Account a, UUID c, Map<String, Object> date, String event) {
        Map<String, Object> body = new HashMap<>();
        body.put("date", date);
        body.put("values", Map.of("FOR", 50));
        if (event != null) body.put("eventName", event);
        var r = post(a, "/" + c + "/snapshots", body);
        assertEquals(201, r.status(), r.text());
        return r.id();
    }

    @SuppressWarnings("unchecked")
    private List<String> order(Account a, UUID c) {
        var snaps = (List<Map<String, Object>>) get(a, "/" + c + "/statistics").map().get("snapshots");
        return snaps.stream().map((s) -> {
            var d = (Map<String, Object>) s.get("date");
            return d.get("year") + " " + d.get("label");
        }).toList();
    }

    private List<String> yearLabels(Account a, int year) {
        return get(a, "/moments/years/" + year).list().stream().map((m) -> (String) m.get("label")).toList();
    }

    @Test
    void lePlacementSeRegleAnneeParAnnee() {
        var a = newAccount();
        UUID c = character(a);
        // 2006 : l'arrivée au camp précède la guérilla ; 2007 : elle la suit
        snapshot(a, c, date(2006, "Guérilla", null, false), null);
        snapshot(a, c, date(2006, "Arrivée au camp", null, true), null);
        snapshot(a, c, date(2007, "Guérilla", null, false), null);
        snapshot(a, c, date(2007, "Arrivée au camp", "Guérilla", false), null);
        snapshot(a, c, date(2008, "Arrivée au camp", null, false), null);
        assertEquals(List.of("2006 Arrivée au camp", "2006 Guérilla", "2007 Guérilla", "2007 Arrivée au camp", "2008 Arrivée au camp"), order(a, c));
        assertEquals(List.of("Arrivée au camp", "Guérilla"), labels(a), "deux noms seulement dans la bibliothèque");
        assertEquals(List.of("Arrivée au camp", "Guérilla"), yearLabels(a, 2006));
        assertEquals(List.of("Guérilla", "Arrivée au camp"), yearLabels(a, 2007));
        assertEquals("[2006,2007,2008]", get(a, "/moments/years").text().replace(" ", ""));
    }

    @Test
    void deplacerUnMomentDansUneAnnee() {
        var a = newAccount();
        UUID c = character(a);
        snapshot(a, c, date(2007, "A", null, false), null);
        snapshot(a, c, date(2007, "B", null, false), null);
        snapshot(a, c, date(2007, "C", null, false), null);
        snapshot(a, c, date(2008, "A", null, false), null);
        var rows = get(a, "/moments/years/2007").list();
        UUID idA = UUID.fromString((String) rows.get(0).get("id")), idC = UUID.fromString((String) rows.get(2).get("id"));
        assertEquals(200, patch(a, "/moments/dates/" + idC, Map.of("atStart", true)).status());
        assertEquals(List.of("C", "A", "B"), yearLabels(a, 2007));
        assertEquals(200, patch(a, "/moments/dates/" + idA, Map.of("afterId", rows.get(1).get("id"))).status());
        assertEquals(List.of("C", "B", "A"), yearLabels(a, 2007));
        assertEquals(List.of("2007 C", "2007 B", "2007 A", "2008 A"), order(a, c), "les relevés suivent, 2008 est inchangée");
        assertEquals(400, patch(a, "/moments/dates/" + idA, Map.of("afterId", UUID.randomUUID())).status(), "référence hors année");
    }

    @Test
    void renommerEtSupprimerLesNoms() {
        var a = newAccount();
        UUID c = character(a);
        UUID snap = snapshot(a, c, date(2007, "Avant la bataille", null, false), null);
        UUID id = UUID.fromString((String) get(a, "/moments").list().get(0).get("id"));
        assertEquals(409, post(a, "/moments", Map.of("label", "avant LA bataille")).status());
        assertEquals(200, patch(a, "/moments/" + id, Map.of("label", "Veille de la bataille")).status());
        assertEquals(List.of("2007 Veille de la bataille"), order(a, c));
        assertEquals(409, delete(a, "/moments/" + id).status(), "encore utilisé");
        assertEquals(204, delete(a, "/snapshots/" + snap).status());
    }

    @SuppressWarnings("unchecked")
    @Test
    void lesDatesEtEvenementsSupprimesNeResteMarquesNulPart() {
        var a = newAccount();
        UUID c = character(a);
        UUID snap = snapshot(a, c, date(2007, "Arrivée au camp", null, false), "Arrivée des nouveaux");
        assertEquals(1, get(a, "/events").list().size());
        assertEquals(1, ((Number) get(a, "/moments").list().get(0).get("usage")).intValue());
        assertEquals(204, delete(a, "/snapshots/" + snap).status());
        assertEquals(0, get(a, "/events").list().size(), "l'événement du relevé supprimé disparaît");
        assertEquals(0, ((Number) get(a, "/moments").list().get(0).get("usage")).intValue(), "plus aucune date ne marque ce moment");
        assertEquals("[]", get(a, "/moments/years").text().replace(" ", ""));
        UUID id = UUID.fromString((String) get(a, "/moments").list().get(0).get("id"));
        assertEquals(204, delete(a, "/moments/" + id).status());
        assertTrue(get(a, "/moments").list().isEmpty());
    }

    @Test
    void renumerotationQuandLEspaceDUneAnneeEstEpuise() {
        var a = newAccount();
        UUID c = character(a);
        snapshot(a, c, date(2007, "Ancre", null, false), null);
        snapshot(a, c, date(2007, "Fin", null, false), null);
        List<String> expected = new ArrayList<>(List.of("Ancre"));
        for (int i = 1; i <= 25; i++) {
            snapshot(a, c, date(2007, "m" + i, "Ancre", false), null);   // toujours juste après l'ancre : l'espace s'épuise
            expected.add(1, "m" + i);
        }
        expected.add("Fin");
        assertEquals(expected, yearLabels(a, 2007));
        var ordinals = get(a, "/moments/years/2007").list().stream().map((m) -> ((Number) m.get("ordinal")).intValue()).toList();
        assertEquals(ordinals.size(), ordinals.stream().distinct().count(), "ordinaux uniques");
    }

    @Test
    void dateDeChapitreEpingleeEtCle() {
        var a = newAccount();
        var r = post(a, "/moments/resolve", Map.of("year", 2007, "label", "Début d'été"));
        assertEquals(200, r.status(), r.text());
        int first = ((Number) r.get("sortKey")).intValue();
        var r2 = post(a, "/moments/resolve", Map.of("year", 2007, "label", "Fin d'été"));
        assertTrue(((Number) r2.get("sortKey")).intValue() > first, "ajouté à la fin de l'année");
        assertEquals(20070000, ((Number) post(a, "/moments/resolve", Map.of("year", 2007)).get("sortKey")).intValue(), "sans moment : début d'année");
        assertEquals(List.of("Début d'été", "Fin d'été"), yearLabels(a, 2007), "épinglées : le nettoyage ne les retire pas");
    }
}
