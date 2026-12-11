package lum.common;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Mise à jour partielle d'une ligne à partir d'un corps JSON : seuls les champs présents sont modifiés,
 * et un champ présent avec la valeur null remet la colonne à NULL (ce que « coalesce » ne permet pas, par exemple
 * pour sortir un livre de sa série). Les noms de table et de colonne viennent uniquement du code appelant.
 */
public final class Patches {

    public enum Type { TEXT, INT, UUID, BOOL }

    public record Col(String column, Type type, boolean required) {
        public static Col text(String c) { return new Col(c, Type.TEXT, false); }
        public static Col requiredText(String c) { return new Col(c, Type.TEXT, true); }
        public static Col integer(String c) { return new Col(c, Type.INT, false); }
        public static Col requiredInteger(String c) { return new Col(c, Type.INT, true); }
        public static Col uuid(String c) { return new Col(c, Type.UUID, false); }
        public static Col requiredBool(String c) { return new Col(c, Type.BOOL, true); }
    }

    private Patches() {}

    /** Valeurs converties, dans l'ordre du corps. Lève 400 pour un champ inconnu, un type invalide ou une valeur vide obligatoire. */
    public static Map<String, Object> parse(Map<String, Object> body, Map<String, Col> allowed) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (var e : body.entrySet()) {
            Col c = allowed.get(e.getKey());
            if (c == null) throw ApiException.badRequest("Champ non modifiable : " + e.getKey());
            Object v = e.getValue();
            if (v instanceof String s && s.isBlank() && c.type() != Type.TEXT) v = null;
            if (v == null) {
                if (c.required()) throw ApiException.badRequest("Le champ « " + e.getKey() + " » est obligatoire");
                out.put(e.getKey(), null);
                continue;
            }
            out.put(e.getKey(), switch (c.type()) {
                case TEXT -> {
                    if (!(v instanceof String s)) throw ApiException.badRequest("« " + e.getKey() + " » doit être un texte");
                    String t = s.strip();
                    if (t.isEmpty() && c.required()) throw ApiException.badRequest("Le champ « " + e.getKey() + " » est obligatoire");
                    yield t.isEmpty() ? null : t;
                }
                case INT -> {
                    if (!(v instanceof Number n) || n.doubleValue() != Math.rint(n.doubleValue()))
                        throw ApiException.badRequest("« " + e.getKey() + " » doit être un nombre entier");
                    yield n.intValue();
                }
                case BOOL -> {
                    if (!(v instanceof Boolean b)) throw ApiException.badRequest("« " + e.getKey() + " » doit être vrai ou faux");
                    yield b;
                }
                case UUID -> {
                    try {
                        yield java.util.UUID.fromString(v.toString());
                    } catch (IllegalArgumentException ex) {
                        throw ApiException.badRequest("« " + e.getKey() + " » n'est pas un identifiant valide");
                    }
                }
            });
        }
        return out;
    }

    /**
     * Applique la mise à jour sur la ligne (id, espace, non supprimée). Renvoie false si la ligne n'existe pas.
     * Sans champ à modifier, vérifie seulement l'existence.
     */
    public static boolean apply(JdbcClient jdbc, String table, boolean hasUpdatedAt, UUID id, UUID workspace,
                         Map<String, Object> values, Map<String, Col> allowed) {
        if (values.isEmpty()) {
            return jdbc.sql("select count(*) from " + table + " where id = :id and workspace_id = :w and deleted_at is null")
                    .param("id", id).param("w", workspace).query(Long.class).single() > 0;
        }
        List<String> sets = new ArrayList<>();
        int i = 0;
        for (String key : values.keySet()) sets.add(allowed.get(key).column() + " = :p" + i++);
        if (hasUpdatedAt) sets.add("updated_at = now()");
        var spec = jdbc.sql("update " + table + " set " + String.join(", ", sets)
                + " where id = :id and workspace_id = :w and deleted_at is null");
        i = 0;
        for (Object value : values.values()) spec.param("p" + i++, value);
        return spec.param("id", id).param("w", workspace).update() > 0;
    }

    /** Statuts de rédaction acceptés pour séries et livres. */
    public static final Set<String> WRITING_STATUSES = Set.of("BROUILLON", "EN_COURS", "EN_RELECTURE", "TERMINE");

    public static void checkWritingStatus(Map<String, Object> values) {
        Object s = values.get("writingStatus");
        if (s != null && !WRITING_STATUSES.contains(s))
            throw ApiException.badRequest("Statut de rédaction inconnu : " + s + " (attendu : " + String.join(", ", WRITING_STATUSES) + ")");
    }

    /**
     * Même chose pour une table sans suppression logique (registres, organisations). {@code extra} ajoute des colonnes
     * calculées par le code appelant (par exemple le nom normalisé) ; leurs noms ne viennent jamais de la requête.
     */
    public static boolean applyPlain(JdbcClient jdbc, String table, UUID id, UUID workspace, Map<String, Object> values,
                                     Map<String, Col> allowed, Map<String, Object> extra) {
        if (values.isEmpty() && extra.isEmpty()) {
            return jdbc.sql("select count(*) from " + table + " where id = :id and workspace_id = :w")
                    .param("id", id).param("w", workspace).query(Long.class).single() > 0;
        }
        List<String> sets = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        for (var e : values.entrySet()) { sets.add(allowed.get(e.getKey()).column() + " = :p" + params.size()); params.add(e.getValue()); }
        for (var e : extra.entrySet()) { sets.add(e.getKey() + " = :p" + params.size()); params.add(e.getValue()); }
        var spec = jdbc.sql("update " + table + " set " + String.join(", ", sets) + " where id = :id and workspace_id = :w");
        for (int i = 0; i < params.size(); i++) spec.param("p" + i, params.get(i));
        return spec.param("id", id).param("w", workspace).update() > 0;
    }
}
