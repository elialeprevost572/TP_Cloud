package lum.characters;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Champs personnalisés, suggestions de valeurs déjà saisies, indicateurs renommables. */
class CustomFieldsApiTest extends ApiTestSupport {

    @SuppressWarnings("unchecked")
    @Test
    void champPersonnaliseParUniversEtValeurs() {
        var a = newAccount();
        UUID universe = UUID.randomUUID();
        UUID sword = post(a, "/registry/weapons", Map.of("name", "Anaklusmos")).id();

        var common = post(a, "/custom-fields", Map.of("entity", "WEAPON", "label", "Poids (kg)", "fieldType", "NUMBER"));
        assertEquals(201, common.status(), common.text());
        UUID inUniverse = post(a, "/custom-fields", Map.of("entity", "WEAPON", "universeId", universe, "label", "Lame", "fieldType", "CHOICE", "options", List.of("Bronze céleste"))).id();
        assertEquals(409, post(a, "/custom-fields", Map.of("entity", "WEAPON", "label", "poids (KG)", "fieldType", "NUMBER")).status(), "même nom, même périmètre");
        assertEquals(400, post(a, "/custom-fields", Map.of("entity", "ARME", "label", "x")).status());

        assertEquals(1, get(a, "/custom-fields?entity=WEAPON").list().size(), "sans univers : champs communs seulement");
        assertEquals(2, get(a, "/custom-fields?entity=WEAPON&universeId=" + universe).list().size());
        assertEquals(2, get(a, "/custom-fields?all=true").list().size());

        UUID weight = common.id();
        assertEquals(400, put(a, "/custom-fields/values", Map.of("entity", "WEAPON", "entityId", sword, "values", Map.of(weight.toString(), "lourd"))).status());
        Map<String, Object> values = new HashMap<>();
        values.put(weight.toString(), "2,5");
        values.put(inUniverse.toString(), "Fer Stygien");   // nouvelle valeur d'un champ à choix : rejoint la liste
        assertEquals(200, put(a, "/custom-fields/values", Map.of("entity", "WEAPON", "entityId", sword, "values", values)).status());
        var saved = get(a, "/custom-fields/values?entity=WEAPON&entityId=" + sword).map();
        assertEquals("2.5", saved.get(weight.toString()));
        assertEquals("Fer Stygien", saved.get(inUniverse.toString()));
        var field = get(a, "/custom-fields?entity=WEAPON&universeId=" + universe).list().stream().filter(f -> f.get("id").equals(inUniverse.toString())).findFirst().orElseThrow();
        assertEquals(List.of("Bronze céleste", "Fer Stygien"), field.get("options"));
        assertEquals("[\"Bronze céleste\",\"Fer Stygien\"]", get(a, "/suggestions?key=custom:" + inUniverse).text());

        // Un champ d'arme ne s'applique pas à un pouvoir
        UUID power = post(a, "/registry/powers", Map.of("name", "Hydromancie")).id();
        assertEquals(400, put(a, "/custom-fields/values", Map.of("entity", "POWER", "entityId", power, "values", Map.of(weight.toString(), "1"))).status());
        // Une valeur vide efface
        Map<String, Object> clear = new HashMap<>();
        clear.put(weight.toString(), "");
        put(a, "/custom-fields/values", Map.of("entity", "WEAPON", "entityId", sword, "values", clear));
        assertTrue(!get(a, "/custom-fields/values?entity=WEAPON&entityId=" + sword).map().containsKey(weight.toString()));
        assertEquals(204, delete(a, "/custom-fields/" + inUniverse).status());
    }

    @Test
    void suggestionsDesValeursDejaSaisies() {
        var a = newAccount();
        post(a, "/registry/weapons", Map.of("name", "Épée A", "material", "Fer Stygien"));
        post(a, "/registry/weapons", Map.of("name", "Épée B", "material", "Fer Stygien"));
        post(a, "/registry/weapons", Map.of("name", "Dague", "material", "Bronze céleste"));
        var reply = get(a, "/suggestions?key=weapons.material");
        assertEquals(200, reply.status(), reply.text());
        assertEquals("[\"Fer Stygien\",\"Bronze céleste\"]", reply.text());
        assertEquals(404, get(a, "/suggestions?key=weapons.inconnu").status());
    }

    @SuppressWarnings("unchecked")
    @Test
    void indicateursRenommablesSansPerdreLesValeurs() {
        var a = newAccount();
        UUID c = post(a, "", Map.of("displayName", "Connor")).id();
        assertEquals(201, post(a, "/" + c + "/snapshots", Map.of("date", Map.of("year", 2007), "values", Map.of("FOR", 80, "VIT", 70, "TEC", 60, "POU", 50, "END", 90))).status());
        assertEquals(200, patch(a, "/stats/system/indicators/FOR", Map.of("code", "STR", "label", "Puissance")).status());
        assertEquals(409, patch(a, "/stats/system/indicators/VIT", Map.of("code", "STR")).status());
        assertEquals(400, patch(a, "/stats/system/indicators/VIT", Map.of("code", "x")).status());
        var stats = get(a, "/" + c + "/statistics").map();
        var snaps = (List<Map<String, Object>>) stats.get("snapshots");
        var values = (Map<String, Object>) snaps.get(0).get("values");
        assertEquals(80, values.get("STR"), "la valeur suit l'indicateur renommé");
        assertTrue(!values.containsKey("FOR"));
        UUID ind = UUID.fromString((String) get(a, "/psych/indicators").list().get(0).get("id"));
        assertEquals(200, patch(a, "/psych/indicators/" + ind, Map.of("label", "Stabilité (humeur)")).status());
    }
}
