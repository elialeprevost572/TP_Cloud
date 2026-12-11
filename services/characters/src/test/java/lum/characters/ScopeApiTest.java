package lum.characters;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Filtres facultatifs et cumulables : série, tome, organisation, chapitres. */
class ScopeApiTest extends ApiTestSupport {

    private UUID character(Account a, String name, UUID series, UUID book) {
        UUID id = post(a, "", Map.of("displayName", name)).id();
        assertEquals(201, post(a, "/" + id + "/books", Map.of("bookId", book, "seriesId", series, "linkType", "MEMBER")).status());
        return id;
    }

    @SuppressWarnings("unchecked")
    @Test
    void personnagesEtRelationsFiltresParSerieTomeEtOrganisation() {
        var a = newAccount();
        UUID s1 = UUID.randomUUID(), s2 = UUID.randomUUID(), t1 = UUID.randomUUID(), t2 = UUID.randomUUID();
        UUID connor = character(a, "Connor", s1, t1), travis = character(a, "Travis", s1, t1), luke = character(a, "Luke", s2, t2);
        post(a, "/relationships", Map.of("characterAId", connor, "characterBId", travis, "kind", "FRATERNITE"));
        post(a, "/relationships", Map.of("characterAId", connor, "characterBId", luke, "kind", "RIVALITE"));

        assertEquals(3, get(a, "").list().size(), "sans filtre : tout");
        assertEquals(2, get(a, "?seriesId=" + s1).list().size());
        assertEquals(1, get(a, "?bookId=" + t2).list().size());
        assertEquals(0, get(a, "?seriesId=" + s1 + "&bookId=" + t2).list().size(), "filtres cumulés : aucun personnage dans les deux");
        assertEquals(0, get(a, "?chapterIds=" + UUID.randomUUID()).list().size());

        assertEquals(2, get(a, "/relationships").list().size());
        List<Map<String, Object>> inSeries = get(a, "/relationships?seriesId=" + s1).list();
        assertEquals(1, inSeries.size(), "la rivalité sort de la série : Luke n'en fait pas partie");
        assertEquals("FRATERNITE", inSeries.get(0).get("kind"));
        assertEquals(1, ((List<?>) get(a, "/relationships/graph?bookId=" + t1).get("edges")).size());

        // Organisation : seuls les membres comptent
        UUID bungalow = post(a, "/organizations", Map.of("name", "Hermès", "orgType", "BUNGALOW")).id();
        assertEquals(201, post(a, "/" + connor + "/memberships", Map.of("organization", "Hermès", "orgType", "BUNGALOW", "from", Map.of("year", 2004))).status());
        assertEquals(1, get(a, "?organizationId=" + bungalow).list().size());
    }

    @Test
    void filtreParImportanceDansLHistoire() {
        var a = newAccount();
        UUID central = post(a, "", Map.of("displayName", "Connor", "importance", 5)).id();
        UUID mention = post(a, "", Map.of("displayName", "Passant", "importance", 0)).id();
        UUID major = post(a, "", Map.of("displayName", "Luke", "importance", 4)).id();
        post(a, "/relationships", Map.of("characterAId", central, "characterBId", mention, "kind", "AMITIE"));
        post(a, "/relationships", Map.of("characterAId", central, "characterBId", major, "kind", "RIVALITE"));
        assertEquals(3, get(a, "").list().size());
        assertEquals(2, get(a, "?minImportance=4").list().size(), "rôle majeur et central");
        assertEquals(1, get(a, "?minImportance=5").list().size());
        assertEquals(1, get(a, "?maxImportance=0").list().size(), "simples mentions seulement");
        assertEquals(1, get(a, "?minImportance=1&maxImportance=4").list().size());
        assertEquals(1, get(a, "/relationships?minImportance=4").list().size(), "la relation avec le simple passant sort du graphe");
    }
}
