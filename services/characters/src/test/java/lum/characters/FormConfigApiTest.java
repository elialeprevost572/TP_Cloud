package lum.characters;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Personnalisation des formulaires par univers, série ou tome : champs masqués, renommés, à choix, et champs supplémentaires. */
class FormConfigApiTest extends ApiTestSupport {

    private final UUID universe = UUID.randomUUID(), other = UUID.randomUUID(), series = UUID.randomUUID(), book = UUID.randomUUID();

    private Map<String, Object> body(String kind, UUID id, Boolean hidden, String label, List<String> options) {
        Map<String, Object> m = new HashMap<>();
        m.put("scopeKind", kind);
        m.put("scopeId", id);
        m.put("hidden", hidden);
        m.put("label", label);
        m.put("options", options);
        return m;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> field(Account a, String entity, String query, String key) {
        var fields = (Map<String, Object>) get(a, "/forms/" + entity + query).get("fields");
        return (Map<String, Object>) fields.get(key);
    }

    @SuppressWarnings("unchecked")
    @Test
    void listeDePropositionsPropreAUnUniversEtPlusPreciseQueLeGlobal() {
        var a = newAccount();
        // Aucun réglage : rien
        assertEquals(0, ((Map<String, Object>) get(a, "/forms/WEAPON").get("fields")).size());
        assertEquals(200, put(a, "/forms/WEAPON/fields/material", body("UNIVERSE", universe, null, null, List.of("Bronze céleste", "Or impérial", "Fer Stygien"))).status());
        assertEquals(List.of("Bronze céleste", "Or impérial", "Fer Stygien"), field(a, "WEAPON", "?universeId=" + universe, "material").get("options"));
        assertEquals(null, field(a, "WEAPON", "?universeId=" + other, "material"), "autre univers : rien");
        assertEquals(null, field(a, "WEAPON", "", "material"), "sans contexte : rien");

        // Le tome précise : liste plus précise (remplace), et son univers est reconnu
        assertEquals(200, put(a, "/forms/WEAPON/fields/material", body("BOOK", book, null, "Matière", List.of("Acier"))).status());
        var inBook = field(a, "WEAPON", "?universeId=" + universe + "&bookId=" + book, "material");
        assertEquals(List.of("Acier"), inBook.get("options"));
        assertEquals("Matière", inBook.get("label"));
        // Réglage global : vaut pour tous, le tome l'emporte
        assertEquals(200, put(a, "/forms/WEAPON/fields/origin", body("GLOBAL", null, true, null, null)).status());
        assertEquals(true, field(a, "WEAPON", "?universeId=" + other, "origin").get("hidden"));
        // Retour au comportement d'origine
        assertEquals(204, delete(a, "/forms/WEAPON/fields/origin?scopeKind=GLOBAL").status());
        assertEquals(null, field(a, "WEAPON", "?universeId=" + other, "origin"));
        // Périmètres incohérents
        assertEquals(400, put(a, "/forms/WEAPON/fields/origin", body("GLOBAL", universe, true, null, null)).status());
        assertEquals(400, put(a, "/forms/WEAPON/fields/origin", body("TOME", book, true, null, null)).status());
        assertEquals(400, put(a, "/forms/weapon/fields/origin", body("GLOBAL", null, true, null, null)).status());
    }

    @SuppressWarnings("unchecked")
    @Test
    void ajouterUnePropositionPendantLaSaisieVaAuBonPerimetre() {
        var a = newAccount();
        assertEquals(200, put(a, "/forms/WEAPON/fields/material", body("UNIVERSE", universe, null, null, List.of("Bronze céleste"))).status());
        assertEquals(200, post(a, "/forms/WEAPON/options", Map.of("fieldKey", "material", "value", "Fer Stygien", "universeId", universe)).status());
        assertEquals(List.of("Bronze céleste", "Fer Stygien"), field(a, "WEAPON", "?universeId=" + universe, "material").get("options"));
        assertEquals(null, field(a, "WEAPON", "?universeId=" + other, "material"), "l'autre univers n'est pas touché");
        // Sans réglage existant, la proposition va au tome choisi
        assertEquals(200, post(a, "/forms/POWER/options", Map.of("fieldKey", "domain", "value", "Eau", "bookId", book)).status());
        assertEquals(List.of("Eau"), field(a, "POWER", "?bookId=" + book, "domain").get("options"));
        assertEquals(null, field(a, "POWER", "", "domain"));
        // Sans aucun contexte : global
        assertEquals(200, post(a, "/forms/POWER/options", Map.of("fieldKey", "nature", "value", "Passif")).status());
        assertEquals(List.of("Passif"), field(a, "POWER", "?universeId=" + other, "nature").get("options"));
    }

    @SuppressWarnings("unchecked")
    @Test
    void champsSupplementairesParSerieOuTomeEtValeursALaCreation() {
        var a = newAccount();
        var created = post(a, "/custom-fields", Map.of("entity", "WEAPON", "seriesId", series, "label", "Poids (kg)", "fieldType", "NUMBER"));
        assertEquals(201, created.status(), created.text());
        assertEquals(201, post(a, "/custom-fields", Map.of("entity", "WEAPON", "bookId", book, "label", "Forge", "fieldType", "TEXT")).status());
        assertEquals(201, post(a, "/custom-fields", Map.of("entity", "WEAPON", "label", "Notes", "fieldType", "LONG_TEXT")).status());
        List<String> none = ((List<Map<String, Object>>) get(a, "/forms/WEAPON").get("extras")).stream().map(f -> (String) f.get("label")).toList();
        assertEquals(List.of("Notes"), none);
        List<String> inSeries = ((List<Map<String, Object>>) get(a, "/forms/WEAPON?seriesId=" + series).get("extras")).stream().map(f -> (String) f.get("label")).toList();
        assertTrue(inSeries.containsAll(List.of("Poids (kg)", "Notes")) && !inSeries.contains("Forge"));
        List<String> inBook = ((List<Map<String, Object>>) get(a, "/forms/WEAPON?bookId=" + book).get("extras")).stream().map(f -> (String) f.get("label")).toList();
        assertTrue(inBook.contains("Forge") && inBook.contains("Notes") && !inBook.contains("Poids (kg)"));

        // Valeur saisie à la création d'une arme
        UUID sword = post(a, "/registry/weapons", Map.of("name", "Anaklusmos")).id();
        UUID weight = created.id();
        assertEquals(200, put(a, "/custom-fields/values", Map.of("entity", "WEAPON", "entityId", sword, "values", Map.of(weight.toString(), "2,5"))).status());
        assertEquals("2.5", get(a, "/custom-fields/values?entity=WEAPON&entityId=" + sword).get(weight.toString()));
        // Les réglages d'un périmètre se lisent à ce périmètre
        var scope = get(a, "/forms/WEAPON/scope?scopeKind=SERIES&scopeId=" + series).map();
        assertEquals(1, ((List<?>) scope.get("extras")).size());
        assertFalse(((Map<String, Object>) scope.get("own")).containsKey("material"));
    }
}
