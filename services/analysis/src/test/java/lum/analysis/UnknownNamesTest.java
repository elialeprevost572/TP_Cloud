package lum.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class UnknownNamesTest {

    private static List<String> names(String text, Set<String> known, Set<String> ignored) {
        return UnknownNamesController.extract(List.of(Map.of("block_id", "b1", "text", text)), known, ignored).stream().map(m -> (String) m.get("name")).toList();
    }

    @Test
    void nomsInconnusSeulementPasLesMotsDeDebutDePhraseNiLesPersonnagesConnus() {
        String text = "Soudain, Connor vit Marcus Dane près du lac. Ensuite Marcus Dane partit. Hier, il parla à Nina.";
        var found = names(text, Set.of("connor", "connor alatir"), Set.of());
        assertEquals(List.of("Marcus Dane", "Nina"), found);
    }

    @Test
    void nomIgnoreEtNomDejaAliasNeSontPasProposes() {
        String text = "Il croisa Marcus Dane puis Nina Rey.";
        assertEquals(List.of("Nina Rey"), names(text, Set.of(), Set.of("marcus dane")));
        assertEquals(List.of(), names(text, Set.of("marcus dane", "nina rey"), Set.of()));
    }
}
