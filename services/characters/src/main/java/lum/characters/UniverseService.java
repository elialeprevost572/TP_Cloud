package lum.characters;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import lum.characters.CatalogStructure.Book;
import lum.characters.CatalogStructure.Structure;
import lum.common.ApiException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Univers d'un élément (personnage, organisation, arme, pouvoir, technique, spécialité, lieu, intrigue).
 * <ul>
 *   <li>Les univers choisis par l'utilisateur l'emportent ; « n'appartient à aucun univers » (NONE) aussi.</li>
 *   <li>Sinon l'appartenance est déduite : un personnage appartient aux univers des livres où il figure ; une organisation à ceux des
 *       livres où ses membres se trouvaient pendant leur appartenance ; une arme, un pouvoir, une technique ou un lieu à ceux des livres
 *       qui recouvrent la période où un personnage les possède. Un livre sans date narrative ne peut pas être exclu.</li>
 * </ul>
 */
@Service
public class UniverseService {

    public record Info(String mode, List<UUID> explicit, List<UUID> derived, List<UUID> effective, boolean structureAvailable) {}

    private final JdbcClient jdbc;
    private final CatalogStructure catalog;

    public UniverseService(JdbcClient jdbc, CatalogStructure catalog) {
        this.jdbc = jdbc;
        this.catalog = catalog;
    }

    static String entity(String e) {
        if (e == null || !CustomFieldController.TABLES.containsKey(e)) throw ApiException.badRequest("Type d'élément inconnu : " + e);
        return e;
    }

    // ---- Déduction

    private static boolean overlaps(Book b, Integer from, Integer to) {
        if (b.minKey() == null && b.maxKey() == null) return true;
        int max = b.maxKey() == null ? Integer.MAX_VALUE : (b.maxKey() % 10000 == 0 ? b.maxKey() + 9999 : b.maxKey());
        int min = b.minKey() == null ? 0 : b.minKey();
        boolean startsBeforeEnd = from == null || from <= max;
        boolean endsAfterStart = to == null || (to % 10000 == 0 ? to + 9999 : to) >= min;
        return startsBeforeEnd && endsAfterStart;
    }

    /** Univers des livres de ce personnage qui recouvrent la période donnée. */
    private static void add(Set<UUID> out, Set<UUID> characterBooks, Structure s, Integer from, Integer to) {
        if (characterBooks == null) return;
        for (UUID id : characterBooks) {
            Book b = s.books().get(id);
            if (b != null && overlaps(b, from, to)) out.addAll(b.universes());
        }
    }

    private Map<UUID, Set<UUID>> memberBooks(UUID w) {
        Map<UUID, Set<UUID>> out = new HashMap<>();
        for (var r : jdbc.sql("select character_id, book_id from character_books where workspace_id = :w and link_type = 'MEMBER'").param("w", w).query().listOfRows())
            out.computeIfAbsent((UUID) r.get("character_id"), (k) -> new HashSet<>()).add((UUID) r.get("book_id"));
        return out;
    }

    /** Lignes (élément, personnage, début, fin) qui relient chaque type d'élément à des personnages. */
    private List<Map<String, Object>> holdings(UUID w, String entity) {
        String sql = switch (entity) {
            case "ORGANIZATION" -> """
                    select m.organization_id as entity_id, m.character_id, f.sort_key as from_key, t.sort_key as to_key from organization_memberships m
                      left join narrative_dates f on f.id = m.from_date_id left join narrative_dates t on t.id = m.to_date_id where m.workspace_id = :w
                    union all
                    select p.organization_id, p.character_id, f.sort_key, t.sort_key from command_positions p
                      left join narrative_dates f on f.id = p.from_date_id left join narrative_dates t on t.id = p.to_date_id where p.workspace_id = :w and p.organization_id is not null
                    """;
            case "WEAPON" -> """
                    select o.weapon_id as entity_id, o.character_id, f.sort_key as from_key, t.sort_key as to_key from weapon_ownership o
                      left join narrative_dates f on f.id = o.from_date_id left join narrative_dates t on t.id = o.to_date_id where o.workspace_id = :w
                    """;
            case "POWER" -> """
                    select c.power_id as entity_id, c.character_id, f.sort_key as from_key, t.sort_key as to_key from character_powers c
                      left join narrative_dates f on f.id = c.from_date_id left join narrative_dates t on t.id = c.lost_date_id where c.workspace_id = :w
                    """;
            case "TECHNIQUE" -> """
                    select u.technique_id as entity_id, u.character_id, f.sort_key as from_key, cast(null as int) as to_key from technique_users u
                      join characters ch on ch.id = u.character_id left join narrative_dates f on f.id = u.first_mastery_date_id where ch.workspace_id = :w
                    """;
            case "SPECIALTY" -> """
                    select s.specialty_id as entity_id, s.character_id, cast(null as int) as from_key, cast(null as int) as to_key from character_specialties s
                      join characters ch on ch.id = s.character_id where ch.workspace_id = :w
                    """;
            case "PLACE" -> """
                    select c.place_id as entity_id, c.character_id, f.sort_key as from_key, t.sort_key as to_key from character_places c
                      left join narrative_dates f on f.id = c.from_date_id left join narrative_dates t on t.id = c.to_date_id where c.workspace_id = :w
                    """;
            case "PLOTLINE" -> """
                    select pc.plotline_id as entity_id, pc.character_id, f.sort_key as from_key, t.sort_key as to_key from plotline_characters pc
                      join plotlines p on p.id = pc.plotline_id left join narrative_dates f on f.id = p.start_date_id left join narrative_dates t on t.id = p.end_date_id
                      where p.workspace_id = :w
                    """;
            default -> null;
        };
        return sql == null ? List.of() : jdbc.sql(sql).param("w", w).query().listOfRows();
    }

    /** Univers déduits de chaque élément du type demandé (seuls les éléments qui en ont un figurent dans le résultat). */
    private Map<UUID, Set<UUID>> derive(UUID w, String entity, Structure s) {
        Map<UUID, Set<UUID>> out = new HashMap<>();
        Map<UUID, Set<UUID>> books = memberBooks(w);
        if (entity.equals("CHARACTER")) {
            for (var e : books.entrySet()) {
                Set<UUID> u = new HashSet<>();
                add(u, e.getValue(), s, null, null);
                if (!u.isEmpty()) out.put(e.getKey(), u);
            }
            return out;
        }
        for (var r : holdings(w, entity)) {
            UUID item = (UUID) r.get("entity_id"), character = (UUID) r.get("character_id");
            Set<UUID> u = out.computeIfAbsent(item, (k) -> new HashSet<>());
            add(u, books.get(character), s, (Integer) r.get("from_key"), (Integer) r.get("to_key"));
        }
        out.values().removeIf(Set::isEmpty);
        return out;
    }

    private Map<UUID, Set<UUID>> explicit(UUID w, String entity) {
        Map<UUID, Set<UUID>> out = new HashMap<>();
        for (var r : jdbc.sql("select entity_id, universe_id from universe_links where workspace_id = :w and entity = :e").param("w", w).param("e", entity).query().listOfRows())
            out.computeIfAbsent((UUID) r.get("entity_id"), (k) -> new HashSet<>()).add((UUID) r.get("universe_id"));
        return out;
    }

    private Map<UUID, String> modes(UUID w, String entity) {
        Map<UUID, String> out = new HashMap<>();
        for (var r : jdbc.sql("select entity_id, mode from universe_modes where workspace_id = :w and entity = :e").param("w", w).param("e", entity).query().listOfRows())
            out.put((UUID) r.get("entity_id"), (String) r.get("mode"));
        return out;
    }

    private static List<UUID> sorted(Set<UUID> ids) {
        return ids == null ? List.of() : new TreeSet<>(ids).stream().toList();
    }

    // ---- Lecture

    /** Univers effectifs de tous les éléments d'un type : seuls ceux qui appartiennent à au moins un univers figurent dans la table. */
    public Map<UUID, List<UUID>> effective(UUID w, String entity) {
        entity(entity);
        Map<UUID, Set<UUID>> explicit = explicit(w, entity);
        Map<UUID, String> modes = modes(w, entity);
        Map<UUID, Set<UUID>> derived = derive(w, entity, catalog.load(w));
        Map<UUID, List<UUID>> out = new LinkedHashMap<>();
        Set<UUID> ids = new HashSet<>(derived.keySet());
        ids.addAll(explicit.keySet());
        for (UUID id : ids) {
            Set<UUID> own = explicit.get(id);
            List<UUID> eff = own != null && !own.isEmpty() ? sorted(own) : "NONE".equals(modes.get(id)) ? List.of() : sorted(derived.get(id));
            if (!eff.isEmpty()) out.put(id, eff);
        }
        return out;
    }

    public Info info(UUID w, String entity, UUID id) {
        entity(entity);
        Structure s = catalog.load(w);
        Set<UUID> own = explicit(w, entity).get(id);
        String mode = modes(w, entity).getOrDefault(id, "AUTO");
        List<UUID> derived = sorted(derive(w, entity, s).get(id));
        List<UUID> chosen = sorted(own);
        List<UUID> effective = !chosen.isEmpty() ? chosen : "NONE".equals(mode) ? List.of() : derived;
        return new Info(mode, chosen, derived, effective, s.available());
    }

    /** Éléments d'un type qui appartiennent à l'univers donné. */
    public Set<UUID> inUniverse(UUID w, String entity, UUID universeId) {
        Set<UUID> out = new HashSet<>();
        for (var e : effective(w, entity).entrySet()) if (e.getValue().contains(universeId)) out.add(e.getKey());
        return out;
    }

    // ---- Écriture

    /** Univers choisis (liste vide + NONE = aucun ; liste vide + AUTO = déduction). */
    public void set(UUID w, String entity, UUID id, List<UUID> universes, String mode) {
        entity(entity);
        if (!"AUTO".equals(mode) && !"NONE".equals(mode)) throw ApiException.badRequest("mode : AUTO ou NONE");
        if (jdbc.sql("select count(*) from " + CustomFieldController.TABLES.get(entity) + " where id = :i and workspace_id = :w").param("i", id).param("w", w).query(Long.class).single() == 0)
            throw ApiException.notFound("Élément");
        jdbc.sql("delete from universe_links where entity = :e and entity_id = :i").param("e", entity).param("i", id).update();
        for (UUID u : universes.stream().distinct().toList())
            jdbc.sql("insert into universe_links(workspace_id, entity, entity_id, universe_id) values (:w,:e,:i,:u)").param("w", w).param("e", entity).param("i", id).param("u", u).update();
        jdbc.sql("delete from universe_modes where entity = :e and entity_id = :i").param("e", entity).param("i", id).update();
        if (universes.isEmpty() && "NONE".equals(mode))
            jdbc.sql("insert into universe_modes(workspace_id, entity, entity_id, mode) values (:w,:e,:i,'NONE')").param("w", w).param("e", entity).param("i", id).update();
    }
}
