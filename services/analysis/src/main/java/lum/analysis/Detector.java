package lum.analysis;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lum.common.Text;

/**
 * Détection des personnages dans un texte, sans état ni base de données.
 *
 * Règles :
 * - recherche des alias normalisés (sans accents, minuscules) avec frontières de mot ;
 * - l'alias le plus long gagne (« Connor Alatir » couvre « Connor » et « Alatir ») ;
 * - un alias porté par un seul personnage donne une suggestion ;
 * - un alias partagé donne une occurrence AMBIGU avec les options classées par contexte,
 *   jamais attribuée automatiquement.
 */
public final class Detector {

    public record Entry(UUID characterId, String normalizedValue, String category) {}
    public record Block(UUID id, String text) {}
    public record Option(UUID characterId, double score) {}
    public record Candidate(UUID blockId, int blockIndex, int start, int end, String quote, String prefix, String suffix,
                            String matchedAlias, double confidence, String status, UUID suggested, List<Option> options) {}

    static final int CONTEXT = 40;
    /** Écart minimal entre les deux meilleures options pour proposer un personnage par défaut. */
    static final double MARGIN = 0.35;

    private Detector() {}

    public static List<Candidate> detect(List<Block> blocks, List<Entry> entries, UUID povCharacterId) {
        // alias normalisé → personnages qui le portent
        Map<String, Set<UUID>> owners = new HashMap<>();
        Map<String, String> category = new HashMap<>();
        for (Entry e : entries) {
            if (e.normalizedValue() == null || e.normalizedValue().length() < 2) continue;
            owners.computeIfAbsent(e.normalizedValue(), k -> new LinkedHashSet<>()).add(e.characterId());
            category.putIfAbsent(e.normalizedValue(), e.category());
        }
        List<String> aliases = new ArrayList<>(owners.keySet());
        aliases.sort(Comparator.comparingInt(String::length).reversed());

        List<Candidate> out = new ArrayList<>();
        // Historique des personnages identifiés sans ambiguïté : index de bloc de la dernière mention
        Map<UUID, Integer> lastSeenBlock = new HashMap<>();
        Map<UUID, Integer> lastSeenOrder = new HashMap<>();
        int order = 0;

        for (int bi = 0; bi < blocks.size(); bi++) {
            Block b = blocks.get(bi);
            Text.Normalized n = new Text.Normalized(b.text());
            String t = n.text();
            boolean[] covered = new boolean[t.length()];
            List<int[]> matches = new ArrayList<>(); // start, end, aliasIndex
            for (int ai = 0; ai < aliases.size(); ai++) {
                String a = aliases.get(ai);
                int from = 0;
                while (true) {
                    int i = t.indexOf(a, from);
                    if (i < 0) break;
                    int j = i + a.length();
                    from = i + 1;
                    if (!boundary(t, i - 1) || !boundary(t, j)) continue;
                    if (any(covered, i, j)) continue;
                    for (int x = i; x < j; x++) covered[x] = true;
                    matches.add(new int[]{i, j, ai});
                }
            }
            matches.sort(Comparator.comparingInt(m -> m[0]));

            // Deux passes : les mentions sans ambiguïté du bloc éclairent les ambiguës du même bloc.
            Set<UUID> inBlock = new HashSet<>();
            for (int[] m : matches) {
                Set<UUID> who = owners.get(aliases.get(m[2]));
                if (who.size() == 1) inBlock.add(who.iterator().next());
            }
            for (int[] m : matches) {
                String alias = aliases.get(m[2]);
                Set<UUID> who = owners.get(alias);
                int os = n.originalStart(m[0]);
                int oe = n.originalEnd(m[1]);
                String quote = b.text().substring(os, oe);
                String prefix = b.text().substring(Math.max(0, os - CONTEXT), os);
                String suffix = b.text().substring(oe, Math.min(b.text().length(), oe + CONTEXT));
                if (who.size() == 1) {
                    UUID c = who.iterator().next();
                    double conf = "NOM_COMPLET".equals(category.get(alias)) ? 0.97 : 0.9;
                    out.add(new Candidate(b.id(), bi, os, oe, quote, prefix, suffix, alias, conf, "SUGGERE", c,
                            List.of(new Option(c, conf))));
                    lastSeenBlock.put(c, bi);
                    lastSeenOrder.put(c, ++order);
                } else {
                    List<Option> opts = score(who, bi, inBlock, lastSeenBlock, lastSeenOrder, povCharacterId);
                    UUID suggested = opts.size() > 1 && opts.get(0).score() - opts.get(1).score() >= MARGIN ? opts.get(0).characterId() : null;
                    double conf = suggested == null ? 0.3 : Math.min(0.85, opts.get(0).score());
                    out.add(new Candidate(b.id(), bi, os, oe, quote, prefix, suffix, alias, conf, "AMBIGU", suggested, opts));
                }
            }
        }
        return out;
    }

    /** Score de contexte de chaque option, normalisé pour que la somme fasse 1. */
    static List<Option> score(Set<UUID> who, int bi, Set<UUID> inBlock, Map<UUID, Integer> lastSeenBlock,
                              Map<UUID, Integer> lastSeenOrder, UUID pov) {
        Map<UUID, Double> raw = new LinkedHashMap<>();
        UUID mostRecent = who.stream().filter(lastSeenOrder::containsKey)
                .max(Comparator.comparingInt(lastSeenOrder::get)).orElse(null);
        for (UUID c : who) {
            double s = 0.1;
            if (inBlock.contains(c)) s += 0.6;
            Integer last = lastSeenBlock.get(c);
            if (last != null && bi - last <= 3) s += 0.3;
            if (c.equals(mostRecent)) s += 0.2;
            if (c.equals(pov)) s += 0.2;
            raw.put(c, s);
        }
        double total = raw.values().stream().mapToDouble(Double::doubleValue).sum();
        List<Option> out = new ArrayList<>();
        for (var e : raw.entrySet()) out.add(new Option(e.getKey(), Math.round(e.getValue() / total * 1000) / 1000.0));
        out.sort(Comparator.comparingDouble(Option::score).reversed());
        return out;
    }

    private static boolean boundary(String t, int i) {
        if (i < 0 || i >= t.length()) return true;
        char c = t.charAt(i);
        return !Character.isLetterOrDigit(c) && c != '-';
    }

    private static boolean any(boolean[] covered, int i, int j) {
        for (int x = i; x < j; x++) if (covered[x]) return true;
        return false;
    }
}
