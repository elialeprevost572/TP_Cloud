package lum.characters;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Décès rattaché à un événement déjà créé comme simple « événement associé », et suppression forcée d'un moment encore référencé. */
class LifeAndMomentsRepairTest extends ApiTestSupport {

    @SuppressWarnings("unchecked")
    @Test
    void unDecesSurUnEvenementDejaExistantChangeBienLeStatutEtSeSupprime() {
        var a = newAccount();
        UUID c = post(a, "", Map.of("displayName", "Aidan")).id();
        Map<String, Object> snap = new HashMap<>();
        snap.put("date", Map.of("year", 2007, "label", "Bataille"));
        snap.put("values", Map.of("FOR", 50));
        snap.put("eventName", "Décès — Aidan");   // créé d'abord comme événement associé (catégorie AUTRE)
        assertEquals(201, post(a, "/" + c + "/snapshots", snap).status());
        assertEquals(201, post(a, "/" + c + "/events", Map.of("kind", "DECES", "name", "Décès — Aidan", "date", Map.of("year", 2007, "label", "Bataille"))).status());

        var sheet = get(a, "/" + c + "/bingo-book").map();
        assertEquals("DECEDE", sheet.get("narrativeStatus"));
        var life = get(a, "/" + c + "/life-events").list();
        assertEquals(1, life.size());
        assertEquals("DECES", life.get(0).get("category"));
        assertEquals(204, delete(a, "/" + c + "/life-events/" + life.get(0).get("id")).status());
        assertEquals("VIVANT", get(a, "/" + c + "/bingo-book").map().get("narrativeStatus"));
        assertEquals(0, get(a, "/" + c + "/life-events").list().size());
    }

    @Test
    void unDecesDejaMalCategorieEstQuandMemeLuEtSupprimable() {
        var a = newAccount();
        UUID c = post(a, "", Map.of("displayName", "Aidan")).id();
        UUID date = null;
        Map<String, Object> snap = new HashMap<>();
        snap.put("date", Map.of("year", 2007));
        snap.put("values", Map.of("FOR", 50));
        snap.put("eventName", "Décès — Aidan");
        assertEquals(201, post(a, "/" + c + "/snapshots", snap).status());
        // Anciennes données : participant de rôle DECES sur un événement de catégorie AUTRE
        UUID ev = UUID.fromString((String) get(a, "/events").list().get(0).get("id"));
        jdbc.sql("insert into event_participants(event_id, character_id, role) values (:e,:c,'DECES')").param("e", ev).param("c", c).update();
        assertEquals("DECEDE", get(a, "/" + c + "/bingo-book").map().get("narrativeStatus"));
        var life = get(a, "/" + c + "/life-events").list();
        assertEquals(1, life.size());
        assertEquals(204, delete(a, "/" + c + "/life-events/" + life.get(0).get("id")).status());
        assertEquals("VIVANT", get(a, "/" + c + "/bingo-book").map().get("narrativeStatus"));
        assertEquals(date, null);
    }

    @Test
    void suppressionForceeDUnMomentEncoreReference() {
        var a = newAccount();
        UUID c = post(a, "", Map.of("displayName", "Aaron")).id();
        UUID other = post(a, "", Map.of("displayName", "Luke")).id();
        Map<String, Object> rel = new HashMap<>();
        rel.put("characterAId", c);
        rel.put("characterBId", other);
        rel.put("kind", "ALLIANCE");
        rel.put("from", Map.of("year", 2004, "label", "Fin de l'été"));
        UUID relationship = post(a, "/relationships", rel).id();
        assertEquals(201, post(a, "/" + c + "/bio/development", Map.of("description", "Sauvetage", "date", Map.of("year", 2004, "label", "Fin de l'été"))).status());
        UUID moment = UUID.fromString((String) get(a, "/moments").list().get(0).get("id"));

        var refused = delete(a, "/moments/" + moment);
        assertEquals(409, refused.status());
        assertTrue(refused.text().contains("relation") && refused.text().contains("évolution"), refused.text());

        assertEquals(204, delete(a, "/moments/" + moment + "?force=true").status());
        assertEquals(0, get(a, "/moments").list().size());
        // La relation reste, sans date de début ; l'évolution qui ne peut pas exister sans date est retirée
        var kept = get(a, "/relationships/" + relationship);
        assertEquals(200, kept.status());
        assertEquals(null, kept.get("from"));
        assertEquals(0, ((List<?>) get(a, "/" + c + "/bio/development").list()).size());
    }

    @Test
    void uneRelationSupprimeeNeRetientPlusSonMoment() {
        var a = newAccount();
        UUID c = post(a, "", Map.of("displayName", "Aaron")).id();
        UUID other = post(a, "", Map.of("displayName", "Luke")).id();
        Map<String, Object> rel = new HashMap<>();
        rel.put("characterAId", c);
        rel.put("characterBId", other);
        rel.put("kind", "ALLIANCE");
        rel.put("from", Map.of("year", 2004, "label", "Fin de l'été"));
        UUID relationship = post(a, "/relationships", rel).id();
        assertEquals(204, delete(a, "/relationships/" + relationship).status());
        UUID moment = UUID.fromString((String) get(a, "/moments").list().get(0).get("id"));
        assertEquals(204, delete(a, "/moments/" + moment).status(), "plus rien de visible n'utilise ce moment");
    }
}
