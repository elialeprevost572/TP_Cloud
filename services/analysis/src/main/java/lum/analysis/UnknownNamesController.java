package lum.analysis;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lum.common.ApiException;
import lum.common.Text;
import lum.common.WorkspaceContext;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Noms propres probables qui ne figurent pas dans le dictionnaire des personnages. Ce ne sont que des suggestions :
 * l'utilisateur crée la fiche, ajoute un alias, ignore le nom ou reporte la décision. Rien n'est créé automatiquement.
 */
@RestController
@RequestMapping("/api/analysis")
public class UnknownNamesController {

    record IgnoreBody(String name) {}

    private static final Pattern NAME = Pattern.compile("\\p{Lu}[\\p{L}'’-]*(?:[ \\u00a0]+(?:(?:de|du|des|d'|la|le|von|van)[ \\u00a0]+)?\\p{Lu}[\\p{L}'’-]*)*");
    /** Mots courants qui prennent une majuscule en début de phrase : jamais des noms à eux seuls. */
    private static final Set<String> STOP = Set.copyOf(List.of(
            "le", "la", "les", "l", "un", "une", "des", "du", "de", "il", "elle", "ils", "elles", "je", "tu", "nous", "vous", "on", "ce", "cet", "cette", "ces",
            "son", "sa", "ses", "mon", "ma", "mes", "ton", "ta", "tes", "notre", "votre", "leur", "leurs", "mais", "et", "ou", "donc", "or", "ni", "car", "quand",
            "comme", "puis", "alors", "dans", "sur", "sous", "avec", "sans", "pour", "par", "chez", "si", "que", "qui", "quoi", "où", "apres", "après", "avant",
            "pendant", "depuis", "aujourd", "demain", "hier", "oui", "non", "rien", "tout", "tous", "toute", "toutes", "cependant", "pourtant", "ensuite", "enfin",
            "soudain", "bientôt", "bientot", "maintenant", "encore", "toujours", "jamais", "déjà", "deja", "lorsque", "tandis", "malgré", "malgre", "selon", "vers",
            "entre", "contre", "là", "la", "ici", "cela", "ceci", "ça", "ca", "voici", "voilà", "voila", "peut", "même", "meme", "chaque", "plusieurs", "quelques",
            "aucun", "aucune", "autre", "autres", "dès", "des", "lorsqu", "parce", "ainsi", "aussi", "alors", "bien", "mieux", "très", "tres", "trop", "peu", "plus",
            "moins", "lui", "moi", "toi", "eux", "leur", "y", "en", "à", "a", "au", "aux", "dit", "fit", "madame", "monsieur", "mademoiselle", "dieu", "dieux"));
    private static final Pattern SENTENCE_START = Pattern.compile("(?:^|[.!?…»:\\n]|[«\"—–-])[ \\u00a0]*$");

    private final JdbcClient jdbc;

    public UnknownNamesController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/chapters/{chapterId}/unknown-names")
    public List<Map<String, Object>> unknownNames(@PathVariable UUID chapterId) {
        UUID w = WorkspaceContext.require().workspaceId();
        var version = jdbc.sql("select version_id from chapter_versions where chapter_id = :c and workspace_id = :w order by received_at desc limit 1")
                .param("c", chapterId).param("w", w).query(UUID.class).optional();
        if (version.isEmpty()) return List.of();
        var blocks = jdbc.sql("select block_id, text from chapter_blocks where version_id = :v order by position").param("v", version.get()).query().listOfRows();

        Set<String> known = new HashSet<>(jdbc.sql("select normalized_value from dictionary_entries where workspace_id = :w").param("w", w).query(String.class).list());
        Set<String> ignored = new HashSet<>(jdbc.sql("select normalized_name from ignored_names where workspace_id = :w").param("w", w).query(String.class).list());

        return extract(blocks, known, ignored);
    }

    /** Noms propres probables des blocs (block_id, text) qui ne sont ni connus ni ignorés ; known et ignored sont des valeurs normalisées. */
    static List<Map<String, Object>> extract(List<Map<String, Object>> blocks, Set<String> known, Set<String> ignored) {
        Set<String> knownTokens = new HashSet<>();
        for (String k : known) for (String t : k.split("\\s+")) knownTokens.add(t);
        record Acc(String name, int[] count, int[] midSentence, String blockId, String sample) {}
        Map<String, Acc> found = new LinkedHashMap<>();
        for (var b : blocks) {
            String text = (String) b.get("text");
            Matcher m = NAME.matcher(text);
            while (m.find()) {
                String raw = m.group().strip();
                int from = m.start();
                // « Ensuite Marcus Dane » : le mot courant de début de phrase n'appartient pas au nom
                while (raw.contains(" ") || raw.contains("\u00a0")) {
                    String first = raw.split("[ \\u00a0]+", 2)[0];
                    if (!STOP.contains(Text.normalize(first))) break;
                    raw = raw.substring(first.length()).strip();
                    from = m.end() - raw.length();
                }
                String key = Text.normalize(raw);
                String[] tokens = key.split("\\s+");
                // Chaque mot connu du dictionnaire (prénom ou nom) rend le nom suspect d'être déjà un personnage connu
                if (known.contains(key) || ignored.contains(key)) continue;
                boolean allKnown = true;
                for (String t : tokens) if (!knownTokens.contains(t)) { allKnown = false; break; }
                if (allKnown) continue;
                boolean atStart = SENTENCE_START.matcher(text.substring(Math.max(0, from - 4), from)).find() || from == 0;
                boolean single = tokens.length == 1;
                if (single && (STOP.contains(key) || key.length() < 3)) continue;
                // Un seul mot, en début de phrase : probablement un mot courant (« Soudain », « Hier »…)
                final String display = raw;
                Acc a = found.computeIfAbsent(key, k -> new Acc(display, new int[1], new int[1], b.get("block_id").toString(),
                        text.substring(Math.max(0, m.start() - 40), Math.min(text.length(), m.end() + 40)).replace('\n', ' ')));
                a.count()[0]++;
                if (!atStart) a.midSentence()[0]++;
            }
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (var e : found.entrySet()) {
            Acc a = e.getValue();
            boolean single = !a.name().contains(" ");
            if (single && a.midSentence()[0] == 0) continue;   // jamais vu qu'en début de phrase
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("name", a.name());
            v.put("count", a.count()[0]);
            v.put("blockId", a.blockId());
            v.put("sample", a.sample());
            out.add(v);
        }
        out.sort((x, y) -> Integer.compare((Integer) y.get("count"), (Integer) x.get("count")));
        return out.size() > 50 ? out.subList(0, 50) : out;
    }

    @PostMapping("/unknown-names/ignore")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void ignore(@RequestBody IgnoreBody b) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        if (b.name() == null || b.name().isBlank()) throw ApiException.badRequest("Nom requis");
        jdbc.sql("insert into ignored_names(workspace_id, normalized_name, name) values (:w,:n,:name) on conflict do nothing")
                .param("w", w).param("n", Text.normalize(b.name())).param("name", b.name().strip()).update();
    }

    @DeleteMapping("/unknown-names/ignore")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void restoreAll() {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        jdbc.sql("delete from ignored_names where workspace_id = :w").param("w", w).update();
    }
}
