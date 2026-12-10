package lum.characters;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lum.common.Text;

/** Déduit les alias de recherche et de détection à partir des noms (plusieurs prénoms possibles). */
public final class AliasGenerator {
    private AliasGenerator() {}

    public record Name(String kind, String value) {}
    public record Alias(String value, String category) {}

    public static String displayName(List<Name> names) {
        StringBuilder sb = new StringBuilder();
        String first = names.stream().filter(n -> n.kind().equals("PRENOM")).map(Name::value).findFirst().orElse(null);
        String middle = names.stream().filter(n -> n.kind().equals("DEUXIEME_PRENOM")).map(Name::value).findFirst().orElse(null);
        String last = names.stream().filter(n -> n.kind().equals("NOM")).map(Name::value).findFirst().orElse(null);
        for (String s : new String[]{first, middle, last}) {
            if (s != null) sb.append(sb.length() > 0 ? " " : "").append(s);
        }
        return sb.toString();
    }

    public static List<Alias> generate(List<Name> names, String displayName) {
        Map<String, Alias> out = new LinkedHashMap<>();
        List<String> firsts = names.stream().filter(n -> n.kind().equals("PRENOM")).map(Name::value).toList();
        List<String> lasts = names.stream().filter(n -> n.kind().equals("NOM")).map(Name::value).toList();
        if (displayName != null && !displayName.isBlank()) put(out, displayName, "NOM_COMPLET");
        for (String f : firsts) put(out, f, "PRENOM");
        for (String l : lasts) put(out, l, "NOM");
        for (String f : firsts) for (String l : lasts) put(out, f + " " + l, "NOM_COMPLET");
        return new ArrayList<>(out.values());
    }

    private static void put(Map<String, Alias> out, String value, String category) {
        String n = Text.normalize(value);
        if (n.length() >= 2) out.putIfAbsent(n, new Alias(value.strip(), category));
    }
}
