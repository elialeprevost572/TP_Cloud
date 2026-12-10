package lum.characters;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lum.characters.Facts.CommandIn;
import lum.characters.Facts.EventIn;
import lum.characters.Facts.ItemIn;
import lum.characters.Facts.MembershipIn;
import lum.characters.Facts.RankIn;
import lum.characters.Facts.SnapshotIn;
import lum.common.ApiException;
import lum.common.Text;
import lum.common.WorkspaceContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Import en lot de fiches déjà structurées (produites par tools/bingo-importer à partir du PDF).
 * dryRun=true exécute tout dans une transaction annulée : on obtient l'aperçu exact sans rien écrire.
 * Les valeurs d'origine ne sont jamais modifiées. Un personnage déjà présent (même nom) est ignoré.
 */
@RestController
@RequestMapping("/api/characters/import")
public class BundleImportController {

    public record CharacterIn(String displayName, List<AliasGenerator.Name> names, List<AliasGenerator.Alias> aliases,
                              String description, List<RankIn> ranks, List<SnapshotIn> snapshots,
                              List<MembershipIn> memberships, List<CommandIn> commands, List<ItemIn> weapons,
                              List<ItemIn> powers, List<ItemIn> techniques, List<ItemIn> specialties,
                              List<EventIn> events, List<RescueRef> rescues) {}
    /** Sauvetage par nom (le sauveteur peut être importé dans le même lot). */
    public record RescueRef(String rescuerName, Facts.D date, String danger, String status) {}
    public record Bundle(UUID seriesId, List<UUID> bookIds, List<CharacterIn> characters) {}

    private final JdbcClient jdbc;
    private final CharacterService characters;
    private final FactsService facts;
    private final DictionaryPublisher dictionary;
    private final TransactionTemplate tx;

    public BundleImportController(JdbcClient jdbc, CharacterService characters, FactsService facts,
                                  DictionaryPublisher dictionary, TransactionTemplate tx) {
        this.jdbc = jdbc;
        this.characters = characters;
        this.facts = facts;
        this.dictionary = dictionary;
        this.tx = tx;
    }

    @PostMapping("/bundle")
    public Map<String, Object> importBundle(@RequestBody Bundle b, @RequestParam(defaultValue = "false") boolean dryRun) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        if (b.characters() == null || b.characters().isEmpty()) throw ApiException.badRequest("Aucun personnage");
        return tx.execute(status -> {
            Map<String, Object> report = run(w, b);
            if (dryRun) status.setRollbackOnly();
            report.put("dryRun", dryRun);
            return report;
        });
    }

    private Map<String, Object> run(UUID w, Bundle b) {
        List<String> created = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        List<Map<String, Object>> errors = new ArrayList<>();
        int snapshots = 0, ranks = 0, above100 = 0;
        Map<String, UUID> byName = new LinkedHashMap<>();
        List<Object[]> pendingRescues = new ArrayList<>();

        for (var c : b.characters()) {
            String name = c.displayName();
            if (name == null || name.isBlank()) {
                errors.add(Map.of("character", "?", "error", "displayName manquant"));
                continue;
            }
            var existing = jdbc.sql("select id from characters where workspace_id = :w and normalized_name = :n and deleted_at is null")
                    .param("w", w).param("n", Text.normalize(name)).query(UUID.class).optional();
            if (existing.isPresent()) {
                skipped.add(name);
                byName.put(Text.normalize(name), existing.get());
                continue;
            }
            UUID id = characters.create(w, new CharacterService.CreateRequest(name, c.names(), c.aliases(), null, null, null,
                    null, c.description(), null), false);
            byName.put(Text.normalize(name), id);
            created.add(name);
            try {
                for (var r : nn(c.ranks())) { facts.addRank(w, id, r); ranks++; }
                for (var s : nn(c.snapshots())) {
                    facts.addSnapshot(w, id, s);
                    snapshots++;
                    if (s.values() != null && s.values().values().stream().anyMatch(v -> v != null && v.doubleValue() > 100)) above100++;
                }
                for (var m : nn(c.memberships())) facts.addMembership(w, id, m);
                for (var m : nn(c.commands())) facts.addCommand(w, id, m);
                for (var i : nn(c.weapons())) facts.addItem(w, id, "weapon", i);
                for (var i : nn(c.powers())) facts.addItem(w, id, "power", i);
                for (var i : nn(c.techniques())) facts.addItem(w, id, "technique", i);
                for (var i : nn(c.specialties())) facts.addItem(w, id, "specialty", i);
                for (var e : nn(c.events())) facts.addCharacterEvent(w, id, e, name);
                for (var r : nn(c.rescues())) pendingRescues.add(new Object[]{id, name, r});
                if (b.bookIds() != null) {
                    for (UUID book : b.bookIds()) {
                        jdbc.sql("insert into character_books(character_id, workspace_id, book_id, series_id, link_type) values (:c,:w,:b,:s,'MEMBER') on conflict do nothing")
                                .param("c", id).param("w", w).param("b", book).param("s", b.seriesId()).update();
                    }
                }
            } catch (ApiException e) {
                throw ApiException.badRequest(name + " : " + e.getMessage());
            }
        }
        // Sauvetages en second : le sauveteur peut apparaître plus loin dans le lot.
        List<Map<String, Object>> unresolved = new ArrayList<>();
        int rescues = 0;
        for (Object[] p : pendingRescues) {
            RescueRef r = (RescueRef) p[2];
            UUID rescuer = r.rescuerName() == null ? null : byName.get(Text.normalize(r.rescuerName()));
            if (rescuer == null && r.rescuerName() != null) {
                // Résolution par alias seulement si elle est unique : un nom ambigu n'est jamais attribué d'office.
                List<UUID> found = jdbc.sql("select distinct id from characters where workspace_id = :w and deleted_at is null and (normalized_name = :n or id in (select character_id from character_aliases where normalized_value = :n and workspace_id = :w)) limit 2")
                        .param("w", w).param("n", Text.normalize(r.rescuerName())).query(UUID.class).list();
                rescuer = found.size() == 1 ? found.get(0) : null;
            }
            if (rescuer == null) {
                unresolved.add(Map.of("character", p[1], "rescuer", String.valueOf(r.rescuerName())));
                continue;
            }
            facts.addRescue(w, (UUID) p[0], new Facts.RescueIn(rescuer, r.rescuerName(), r.date(), r.danger(), r.status()));
            rescues++;
        }
        for (UUID id : byName.values()) dictionary.publish(w, id);

        Map<String, Object> report = new LinkedHashMap<>();
        report.put("created", created);
        report.put("skippedExisting", skipped);
        report.put("errors", errors);
        report.put("ranks", ranks);
        report.put("snapshots", snapshots);
        report.put("snapshotsAbove100", above100);
        report.put("rescues", rescues);
        report.put("unresolvedRescues", unresolved);
        return report;
    }

    private static <T> List<T> nn(List<T> l) { return l == null ? List.of() : l; }
}
