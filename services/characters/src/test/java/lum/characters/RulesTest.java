package lum.characters;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RulesTest {
    static final List<String> CODES = List.of("FOR", "VIT", "TEC", "POU", "END");

    @Test
    void echelleParDefautDeDMoinsAX() {
        var codes = Defaults.defaultRankCodes();
        assertEquals("D-", codes.get(0));
        assertEquals("X", codes.get(codes.size() - 1));
        assertTrue(codes.indexOf("A+") < codes.indexOf("S-"));
        assertEquals(16, codes.size());
    }

    @Test
    void moyenneAvecValeursAuDelaDe100() {
        Map<String, BigDecimal> v = Map.of("FOR", bd(155), "VIT", bd(160), "TEC", bd(150), "POU", bd(190), "END", bd(175));
        assertEquals(new BigDecimal("166.0"), BingoBookService.average(v, CODES));
    }

    @Test
    void uneValeurInconnueNEstJamaisZero() {
        Map<String, BigDecimal> v = Map.of("FOR", bd(48), "VIT", bd(76));
        assertNull(BingoBookService.average(v, CODES));
    }

    @Test
    void aliasDePlusieursPrenoms() {
        var names = List.of(new AliasGenerator.Name("PRENOM", "Christopher"), new AliasGenerator.Name("PRENOM", "Chris"),
                new AliasGenerator.Name("NOM", "Rodriguez"));
        var values = AliasGenerator.generate(names, "Chris Rodriguez").stream().map(AliasGenerator.Alias::value).toList();
        assertTrue(values.containsAll(List.of("Chris Rodriguez", "Christopher", "Chris", "Rodriguez", "Christopher Rodriguez")));
        assertEquals("Christopher Rodriguez", AliasGenerator.displayName(names));
    }

    static BigDecimal bd(int i) { return BigDecimal.valueOf(i); }
}
