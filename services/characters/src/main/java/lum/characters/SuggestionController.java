package lum.characters;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import lum.common.ApiException;
import lum.common.WorkspaceContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Valeurs déjà saisies pour un champ de texte libre (matériau d'une arme, couleur des yeux, type de lieu…), les plus fréquentes d'abord :
 * l'interface les propose à la saisie suivante. Les noms de tables et de colonnes viennent d'une liste fixe, jamais de la requête.
 */
@RestController
@RequestMapping("/api/characters/suggestions")
public class SuggestionController {

    /** clé « entité.champ » → table et colonne. */
    private static final Map<String, String[]> SOURCES = new java.util.HashMap<>();
    static {
        for (var kind : RegistryController.KINDS.entrySet())
            for (var col : kind.getValue().cols().entrySet())
                if (!col.getKey().equals("name") && col.getValue().type() == lum.common.Patches.Type.TEXT)
                    SOURCES.put(kind.getKey() + "." + col.getKey(), new String[]{kind.getValue().table(), col.getValue().column()});
        put("characters.gender", "characters", "gender"); put("characters.species", "characters", "species"); put("characters.origin", "characters", "origin");
        put("places.type", "places", "place_type");
        put("traits.label", "character_traits", "label");
        for (String[] p : new String[][]{{"eyeColor", "eye_color"}, {"hairColor", "hair_color"}, {"build", "build"}, {"distinguishingMarks", "distinguishing_marks"},
                {"scars", "scars"}, {"clothingStyle", "clothing_style"}, {"accessories", "accessories"}}) put("physical." + p[0], "character_physical", p[1]);
        put("holdings-weapons.acquisitionMode", "weapon_ownership", "acquisition_mode");
        put("holdings-weapons.masteryLevel", "weapon_ownership", "mastery_level");
        put("holdings-powers.masteryLevel", "character_powers", "mastery_level");
        put("holdings-powers.restrictions", "character_powers", "restrictions");
        put("relationships.kind", "relationships", "kind");
        put("events.name", "events", "name");
        put("snapshots.physicalState", "stat_snapshots", "physical_state");
        put("snapshots.role", "stat_snapshots", "role_in_event");
        put("injuries.injuryType", "injuries", "injury_type"); put("injuries.location", "injuries", "location");
    }

    private static void put(String key, String table, String column) { SOURCES.put(key, new String[]{table, column}); }

    private final JdbcClient jdbc;

    public SuggestionController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping
    public List<String> suggestions(@RequestParam String key) {
        UUID w = WorkspaceContext.require().workspaceId();
        if (key.startsWith("custom:")) {
            // Champ personnalisé : ses choix d'abord, puis les valeurs déjà saisies
            UUID field;
            try { field = UUID.fromString(key.substring(7)); } catch (IllegalArgumentException e) { throw ApiException.badRequest("Champ invalide"); }
            return jdbc.sql("""
                    select value from (
                      select o.value, 0 as rank, o.position as n from custom_field_options o join custom_fields f on f.id = o.field_id where f.id = :f and f.workspace_id = :w
                      union all
                      select v.value, 1, 1000000 - count(*)::int from custom_field_values v where v.field_id = :f and v.workspace_id = :w group by v.value
                    ) t group by value order by min(rank), min(n), value limit 100
                    """).param("f", field).param("w", w).query(String.class).list();
        }
        String[] src = SOURCES.get(key);
        if (src == null) throw ApiException.notFound("Source de suggestions");
        return jdbc.sql("select " + src[1] + " from " + src[0] + " where workspace_id = :w and " + src[1] + " is not null and " + src[1] + " <> '' group by " + src[1]
                + " order by count(*) desc, " + src[1] + " limit 100").param("w", w).query(String.class).list();
    }
}
