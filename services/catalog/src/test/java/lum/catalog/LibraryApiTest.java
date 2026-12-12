package lum.catalog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

class LibraryApiTest extends ApiTestSupport {

    private UUID universe(Account a, String name) { return post(a, "/universes", Map.of("name", name)).id(); }
    private UUID series(Account a, String title, UUID universe) {
        var body = new java.util.HashMap<String, Object>(Map.of("title", title));
        if (universe != null) body.put("universeIds", java.util.List.of(universe.toString()));
        return post(a, "/series", body).id();
    }
    private UUID book(Account a, String title, UUID series, Integer volume) {
        var body = new java.util.HashMap<String, Object>(Map.of("title", title));
        if (series != null) body.put("seriesId", series.toString());
        if (volume != null) body.put("volumeNumber", volume);
        return post(a, "/books", body).id();
    }
    private UUID chapter(Account a, UUID book, String title, String text, UUID part) {
        var body = new java.util.HashMap<String, Object>(Map.of("bookId", book.toString(), "title", title, "text", text));
        if (part != null) body.put("partId", part.toString());
        var r = post(a, "/chapters/import", body);
        assertEquals(202, r.status());
        return UUID.fromString((String) r.get("chapterId"));
    }

    // Scénario 1 du cahier des charges : univers, série, tome, partie, chapitre → structure visible, compteurs calculés
    @Test
    void creationDeLaStructureEtCompteursCalcules() {
        var a = newAccount();
        UUID u = universe(a, "Mon univers");
        UUID s = series(a, "Ma série", u);
        UUID b = book(a, "Tome 1", s, 1);
        UUID part = post(a, "/books/" + b + "/parts", Map.of("title", "Partie 1")).id();
        chapter(a, b, "Chapitre 1", "Un deux trois.\n\nQuatre cinq.", part);

        var book = get(a, "/books/" + b);
        assertEquals(java.util.List.of(u.toString()), book.get("effectiveUniverseIds"), "le livre reprend l'univers choisi pour sa série");
        assertEquals(1, book.get("partCount"));
        assertEquals(1, book.get("chapterCount"));
        assertEquals(5, book.get("wordCount"));
        assertEquals(1, get(a, "/series/" + s + "/books").list().size());
    }

    // Scénario 11 : un utilisateur ne voit jamais l'espace d'un autre
    @Test
    void isolationEntreEspaces() {
        var a = newAccount();
        var b = newAccount();
        UUID u = universe(a, "Secret de A");

        assertEquals(0, get(b, "/universes").list().size());
        assertEquals(404, get(b, "/universes/" + u).status(), "ressource de A demandée depuis l'espace de B");
        assertEquals(404, call(HttpMethod.GET, "/universes", token(b.userId(), b.workspaceId(), "OWNER"), a.workspaceId(), null).status(),
                "espace de A demandé avec le jeton de B");
        assertEquals(404, patch(b, "/universes/" + u, Map.of("name", "piraté")).status());
        assertEquals(404, delete(b, "/universes/" + u).status());
        assertEquals("Secret de A", get(a, "/universes/" + u).get("name"));
    }

    @Test
    void droitsLecteurEtAuteur() {
        var a = newAccount();
        UUID u = universe(a, "Univers");
        var other = newAccount().userId(); // un autre utilisateur réel, membre fictif via jeton
        String reader = token(other, a.workspaceId(), "READER");
        String author = token(other, a.workspaceId(), "AUTHOR");
        UUID ws = a.workspaceId();

        assertEquals(200, call(HttpMethod.GET, "/universes", reader, ws, null).status());
        assertEquals(403, call(HttpMethod.POST, "/universes", reader, ws, Map.of("name", "x")).status());
        assertEquals(403, call(HttpMethod.PATCH, "/universes/" + u, reader, ws, Map.of("name", "x")).status());
        assertEquals(403, call(HttpMethod.DELETE, "/universes/" + u, reader, ws, null).status());
        assertEquals(201, call(HttpMethod.POST, "/universes", author, ws, Map.of("name", "par un auteur")).status());
        assertEquals(200, call(HttpMethod.PATCH, "/universes/" + u, author, ws, Map.of("name", "renommé")).status());
    }

    @Test
    void modificationChampsPartielsEtValidation() {
        var a = newAccount();
        UUID u = universe(a, "Avant");
        var r = patch(a, "/universes/" + u, Map.of("name", "Après", "genre", "Fantasy"));
        assertEquals("Après", r.get("name"));
        assertEquals("Fantasy", r.get("genre"));
        // un champ absent n'est pas touché ; un champ à null est vidé
        var cleared = new java.util.HashMap<String, Object>();
        cleared.put("genre", null);
        r = patch(a, "/universes/" + u, cleared);
        assertEquals("Après", r.get("name"));
        assertNull(r.get("genre"));

        assertEquals(400, patch(a, "/universes/" + u, Map.of("name", "  ")).status(), "nom obligatoire");
        assertEquals(400, patch(a, "/universes/" + u, Map.of("id", UUID.randomUUID().toString())).status(), "champ non modifiable");
        UUID s = series(a, "S", u);
        assertEquals(400, patch(a, "/series/" + s, Map.of("writingStatus", "N'IMPORTE QUOI")).status());
        assertEquals(200, patch(a, "/series/" + s, Map.of("writingStatus", "EN_COURS")).status());
    }

    @Test
    void deplacerUnLivreVersUneSerieOuLeRendreIndependant() {
        var a = newAccount();
        UUID u1 = universe(a, "U1");
        UUID u2 = universe(a, "U2");
        UUID s1 = series(a, "S1", u1);
        UUID s2 = series(a, "S2", u2);
        UUID b = book(a, "Livre", s1, 1);
        assertEquals(List.of(u1.toString()), get(a, "/books/" + b).get("effectiveUniverseIds"));

        var r = patch(a, "/books/" + b, Map.of("seriesId", s2.toString()));
        assertEquals(s2.toString(), r.get("seriesId"));
        assertEquals(List.of(u2.toString()), r.get("effectiveUniverseIds"), "suit l'univers de la nouvelle série");

        var out = new java.util.HashMap<String, Object>();
        out.put("seriesId", null);
        r = patch(a, "/books/" + b, out);
        assertNull(r.get("seriesId"));
        assertEquals(1, ((List<?>) get(a, "/books").list()).size());

        // une série qui change d'univers entraîne ses livres
        UUID b2 = book(a, "Tome", s1, 2);
        patch(a, "/series/" + s1, Map.of("universeIds", List.of(u2.toString())));
        assertEquals(List.of(u2.toString()), get(a, "/books/" + b2).get("effectiveUniverseIds"));
    }

    @Test
    void suppressionLogiqueAvecGardeFous() {
        var a = newAccount();
        UUID u = universe(a, "U");
        UUID s = series(a, "S", u);
        UUID b = book(a, "B", s, 1);
        UUID c = chapter(a, b, "C1", "Du texte.", null);

        assertEquals(409, delete(a, "/universes/" + u).status(), "contient une série");
        assertEquals(409, delete(a, "/series/" + s).status(), "contient un livre");
        assertEquals(409, delete(a, "/books/" + b).status(), "contient un chapitre");
        assertEquals(204, delete(a, "/chapters/" + c).status());
        assertEquals(404, get(a, "/chapters/" + c).status());
        // la version du chapitre reste en base
        assertEquals(1L, jdbc.sql("select count(*) from chapter_versions where chapter_id = :c").param("c", c).query(Long.class).single());
        assertEquals(1L, jdbc.sql("select count(*) from chapters where id = :c and deleted_at is not null").param("c", c).query(Long.class).single());

        assertEquals(204, delete(a, "/books/" + b).status());
        assertEquals(204, delete(a, "/series/" + s).status());
        assertEquals(204, delete(a, "/universes/" + u).status());
        assertEquals(0, get(a, "/universes").list().size());
        assertEquals(404, delete(a, "/universes/" + u).status(), "déjà supprimé");
    }

    @Test
    void suppressionEnCascadeDUnLivre() {
        var a = newAccount();
        UUID b = book(a, "B", null, null);
        UUID part = post(a, "/books/" + b + "/parts", Map.of("title", "P")).id();
        UUID c = chapter(a, b, "C", "Texte.", part);
        assertEquals(204, call(HttpMethod.DELETE, "/books/" + b + "?cascade=true", token(a.userId(), a.workspaceId(), "OWNER"), a.workspaceId(), null).status());
        assertEquals(404, get(a, "/books/" + b).status());
        assertEquals(404, get(a, "/chapters/" + c).status());
    }

    @Test
    void parties_reordonnerRenommerSupprimer() {
        var a = newAccount();
        UUID b = book(a, "B", null, null);
        UUID p1 = post(a, "/books/" + b + "/parts", Map.of("title", "Un")).id();
        UUID p2 = post(a, "/books/" + b + "/parts", Map.of("title", "Deux")).id();
        UUID p3 = post(a, "/books/" + b + "/parts", Map.of("title", "Trois")).id();
        UUID c = chapter(a, b, "Chap", "Texte.", p2);

        var ordered = put(a, "/books/" + b + "/parts/order", Map.of("ids", List.of(p3.toString(), p1.toString(), p2.toString())));
        assertEquals(List.of(p3.toString(), p1.toString(), p2.toString()), ordered.list().stream().map(m -> m.get("id")).toList());
        assertEquals(400, put(a, "/books/" + b + "/parts/order", Map.of("ids", List.of(p1.toString()))).status(), "liste incomplète");
        assertEquals(400, put(a, "/books/" + b + "/parts/order", Map.of("ids", List.of(p1.toString(), p1.toString(), p2.toString()))).status(), "doublon");

        assertEquals("Premier", patch(a, "/books/" + b + "/parts/" + p1, Map.of("title", "Premier")).get("title"));
        assertEquals(400, patch(a, "/books/" + b + "/parts/" + p1, Map.of("parentPartId", p1.toString())).status(), "sa propre sous-partie");

        // p3 devient sous-partie de p2 ; supprimer p2 fait remonter p3 et libère le chapitre
        patch(a, "/books/" + b + "/parts/" + p3, Map.of("parentPartId", p2.toString()));
        assertEquals(400, patch(a, "/books/" + b + "/parts/" + p2, Map.of("parentPartId", p3.toString())).status(), "cycle");
        assertEquals(204, delete(a, "/books/" + b + "/parts/" + p2).status());
        assertNull(get(a, "/chapters/" + c).get("partId"));
        var remaining = get(a, "/books/" + b + "/parts").list();
        assertEquals(2, remaining.size());
        assertTrue(remaining.stream().allMatch(m -> m.get("parentPartId") == null));
    }

    // Un chapitre garde son identifiant quand il est renommé, renuméroté, déplacé ou réordonné
    @Test
    void chapitre_identifiantStableEtVersions() {
        var a = newAccount();
        UUID b = book(a, "B", null, null);
        UUID part = post(a, "/books/" + b + "/parts", Map.of("title", "P")).id();
        UUID c1 = chapter(a, b, "Premier", "Texte un.", null);
        UUID c2 = chapter(a, b, "Second", "Texte deux.", null);

        var r = patch(a, "/chapters/" + c1, Map.of("title", "Renommé", "displayNumber", "17", "partId", part.toString()));
        assertEquals(c1.toString(), r.get("id"));
        assertEquals("Renommé", r.get("title"));
        assertEquals("17", r.get("displayNumber"));
        assertEquals(part.toString(), r.get("partId"));

        UUID otherBook = book(a, "Autre", null, null);
        UUID foreignPart = post(a, "/books/" + otherBook + "/parts", Map.of("title", "P")).id();
        assertEquals(404, patch(a, "/chapters/" + c1, Map.of("partId", foreignPart.toString())).status(), "partie d'un autre livre");

        var order = put(a, "/books/" + b + "/chapters/order", Map.of("ids", List.of(c2.toString(), c1.toString())));
        assertEquals(List.of(c2.toString(), c1.toString()), order.list().stream().map(m -> m.get("id")).toList());

        // Réécrire le texte crée une version ; l'ancienne reste disponible
        var v2 = post(a, "/chapters/import", Map.of("bookId", b.toString(), "chapterId", c1.toString(), "title", "Renommé", "text", "Texte un, corrigé."));
        assertEquals(202, v2.status());
        assertEquals(2, v2.get("versionNumber"));
        assertEquals(c1.toString(), v2.get("chapterId"));
        assertEquals(2, get(a, "/chapters/" + c1 + "/versions").list().size());
        assertNotEquals(null, get(a, "/chapters/" + c1).get("currentVersionId"));
    }

    @org.junit.jupiter.api.Test
    @SuppressWarnings("unchecked")
    void plusieursUniversParLivreEtParSerie() {
        var a = newAccount();
        UUID ua = universe(a, "A"), ub = universe(a, "B"), uc = universe(a, "C");
        UUID s = series(a, "Saga", null);
        UUID t1 = post(a, "/books", Map.of("title", "Tome 1", "seriesId", s.toString(), "universeIds", java.util.List.of(ua.toString()))).id();
        UUID t2 = post(a, "/books", Map.of("title", "Tome 2", "seriesId", s.toString(), "universeIds", java.util.List.of(ub.toString()))).id();
        UUID t3 = post(a, "/books", Map.of("title", "Tome 3", "seriesId", s.toString())).id();
        // Série sans choix : elle appartient aux univers de ses livres (A et B)
        var effective = (java.util.List<String>) get(a, "/series/" + s).get("effectiveUniverseIds");
        assertEquals(java.util.Set.of(ua.toString(), ub.toString()), new java.util.HashSet<>(effective));
        assertEquals(java.util.List.of(), get(a, "/books/" + t3).get("effectiveUniverseIds"), "ni série choisie ni univers : aucun");
        // Univers choisis pour la série : les livres sans choix les reprennent
        assertEquals(200, patch(a, "/series/" + s, Map.of("universeIds", java.util.List.of(uc.toString()))).status());
        assertEquals(java.util.List.of(uc.toString()), get(a, "/books/" + t3).get("effectiveUniverseIds"));
        assertEquals(java.util.List.of(ua.toString()), get(a, "/books/" + t1).get("effectiveUniverseIds"), "le choix du livre l'emporte");
        // « N'appartient à rien » est respecté
        assertEquals(200, patch(a, "/books/" + t3, Map.of("universeIds", java.util.List.of(), "universeMode", "NONE")).status());
        assertEquals(java.util.List.of(), get(a, "/books/" + t3).get("effectiveUniverseIds"));
        assertEquals(200, patch(a, "/books/" + t3, Map.of("universeMode", "AUTO")).status());
        assertEquals(java.util.List.of(uc.toString()), get(a, "/books/" + t3).get("effectiveUniverseIds"));
        // Filtre par univers
        assertEquals(1, get(a, "/books?universeId=" + ub).list().size());
        assertEquals(1, get(a, "/books?universeId=" + uc).list().size(), "seul le tome 3 reprend C : les tomes 1 et 2 ont leur propre univers");
        assertEquals(400, patch(a, "/books/" + t1, Map.of("universeMode", "PEUT-ETRE")).status());
        assertEquals(409, delete(a, "/universes/" + ua).status(), "univers encore utilisé");
        var structure = get(a, "/structure").map();
        assertEquals(3, ((java.util.List<?>) structure.get("books")).size());
        assertEquals(t2.toString().length(), 36);
    }
}
