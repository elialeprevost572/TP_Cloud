package lum.characters;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lum.characters.Facts.D;
import lum.common.ApiException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Lignes datées rattachées à un personnage (traits, apparence, évolution, citations…) : lecture, création, correction
 * et suppression pilotées par une description des champs. Les noms de tables et de colonnes viennent uniquement de
 * ces descriptions (code), jamais de la requête.
 */
@Component
public class ChildCrud {

    enum Type { TEXT, INT, DATE, STATUS, REF }

    /** key : clé JSON ; column : colonne ; allowed : valeurs permises (texte) ; min/max : bornes (entiers). */
    record Field(String key, String column, Type type, boolean required, Set<String> allowed, Integer min, Integer max, String refTable) {
        static Field text(String key, String column) { return new Field(key, column, Type.TEXT, false, null, null, null, null); }
        static Field required(String key, String column) { return new Field(key, column, Type.TEXT, true, null, null, null, null); }
        static Field choice(String key, String column, boolean required, Set<String> allowed) { return new Field(key, column, Type.TEXT, required, allowed, null, null, null); }
        static Field integer(String key, String column, int min, int max) { return new Field(key, column, Type.INT, false, null, min, max, null); }
        static Field date(String key, String column) { return new Field(key, column, Type.DATE, false, null, null, null, null); }
        /** Référence vers une ligne d'une table du même service (vérifiée dans l'espace de travail). */
        static Field ref(String key, String column, String refTable, boolean required) { return new Field(key, column, Type.REF, required, null, null, null, refTable); }
        static Field status() { return new Field("status", "validation_status", Type.STATUS, false, null, null, null, null); }
    }

    /** orderDate : clé du champ date servant au tri (peut être null). */
    record Spec(String label, String table, List<Field> fields, String orderDate) {}

    private final JdbcClient jdbc;
    private final Dates dates;

    public ChildCrud(JdbcClient jdbc, Dates dates) {
        this.jdbc = jdbc;
        this.dates = dates;
    }

    private static String alias(Field f) { return "d_" + f.key().toLowerCase(); }

    public List<Map<String, Object>> list(Spec s, UUID ws, UUID cid) {
        StringBuilder sql = new StringBuilder("select l.id");
        StringBuilder joins = new StringBuilder();
        for (Field f : s.fields()) {
            if (f.type() == Type.DATE) {
                String a = alias(f);
                sql.append(", ").append(a).append(".year as ").append(a).append("_year, ").append(a).append(".label as ").append(a).append("_label, ")
                        .append(a).append(".sort_key as ").append(a).append("_sort_key, ").append(a).append(".book_id as ").append(a).append("_book_id");
                joins.append(" left join narrative_dates ").append(a).append(" on ").append(a).append(".id = l.").append(f.column());
            } else {
                sql.append(", l.").append(f.column()).append(" as \"").append(f.key()).append('"');
            }
        }
        sql.append(" from ").append(s.table()).append(" l").append(joins).append(" where l.character_id = :c and l.workspace_id = :w order by ");
        sql.append(s.orderDate() == null ? "" : alias(field(s, s.orderDate())) + ".sort_key nulls first, ").append("l.created_at");
        List<Map<String, Object>> out = new ArrayList<>();
        for (var r : jdbc.sql(sql.toString()).param("c", cid).param("w", ws).query().listOfRows()) {
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("id", r.get("id"));
            for (Field f : s.fields()) {
                if (f.type() == Type.DATE) v.put(f.key(), DateJson.of(r, alias(f) + "_"));
                else if (f.type() == Type.STATUS) v.put("validationStatus", r.get(f.key()));
                else v.put(f.key(), r.get(f.key()));
            }
            out.add(v);
        }
        return out;
    }

    private static Field field(Spec s, String key) {
        return s.fields().stream().filter(f -> f.key().equals(key)).findFirst().orElseThrow();
    }

    /** Valeurs converties pour les champs présents dans le corps ; refuse un champ inconnu ou une valeur invalide. */
    private Map<String, Object> parse(Spec s, UUID ws, Map<String, Object> body, boolean creating) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (var e : body.entrySet()) {
            Field f = s.fields().stream().filter(x -> x.key().equals(e.getKey())).findFirst()
                    .orElseThrow(() -> ApiException.badRequest("Champ inconnu : " + e.getKey()));
            Object v = e.getValue();
            Object value = switch (f.type()) {
                case DATE -> {
                    D d = DateJson.parse(v);
                    yield d == null ? null : dates.findOrCreate(ws, d);
                }
                case INT -> {
                    if (v == null || (v instanceof String str && str.isBlank())) yield null;
                    if (!(v instanceof Number n) || n.doubleValue() != Math.rint(n.doubleValue())) throw ApiException.badRequest("« " + f.key() + " » doit être un nombre entier");
                    int i = n.intValue();
                    if (i < f.min() || i > f.max()) throw ApiException.badRequest("« " + f.key() + " » doit être compris entre " + f.min() + " et " + f.max());
                    yield i;
                }
                case STATUS -> FactsService.status(v == null ? null : v.toString());
                case REF -> {
                    if (v == null || v.toString().isBlank()) yield null;
                    UUID ref;
                    try { ref = UUID.fromString(v.toString()); } catch (IllegalArgumentException ex) { throw ApiException.badRequest("« " + f.key() + " » doit être un identifiant"); }
                    if (jdbc.sql("select count(*) from " + f.refTable() + " where id = :i and workspace_id = :w").param("i", ref).param("w", ws).query(Long.class).single() == 0)
                        throw ApiException.badRequest("« " + f.key() + " » : élément introuvable");
                    yield ref;
                }
                case TEXT -> {
                    String t = v == null || v.toString().isBlank() ? null : v.toString().strip();
                    if (t != null && f.allowed() != null && !f.allowed().contains(t))
                        throw ApiException.badRequest("Valeur inconnue pour « " + f.key() + " » : " + t + " (attendu : " + String.join(", ", f.allowed()) + ")");
                    yield t;
                }
            };
            if (value == null && f.required()) throw ApiException.badRequest("Le champ « " + f.key() + " » est obligatoire");
            out.put(f.key(), value);
        }
        if (creating) for (Field f : s.fields()) if (f.required() && !out.containsKey(f.key())) throw ApiException.badRequest("Le champ « " + f.key() + " » est obligatoire");
        return out;
    }

    public UUID create(Spec s, UUID ws, UUID cid, Map<String, Object> body) {
        var values = parse(s, ws, body, true);
        UUID id = UUID.randomUUID();
        List<String> columns = new ArrayList<>(List.of("id", "workspace_id", "character_id"));
        List<Object> params = new ArrayList<>(List.of(id, ws, cid));
        for (var e : values.entrySet()) {
            if (e.getValue() == null) continue;
            columns.add(field(s, e.getKey()).column());
            params.add(e.getValue());
        }
        StringBuilder holders = new StringBuilder();
        for (int i = 0; i < columns.size(); i++) holders.append(i == 0 ? "" : ",").append(":p").append(i);
        var q = jdbc.sql("insert into " + s.table() + "(" + String.join(",", columns) + ") values (" + holders + ")");
        for (int i = 0; i < params.size(); i++) q.param("p" + i, params.get(i));
        q.update();
        return id;
    }

    public void patch(Spec s, UUID ws, UUID cid, UUID id, Map<String, Object> body) {
        if (jdbc.sql("select count(*) from " + s.table() + " where id = :i and character_id = :c and workspace_id = :w")
                .param("i", id).param("c", cid).param("w", ws).query(Long.class).single() == 0) throw ApiException.notFound(s.label());
        var values = parse(s, ws, body, false);
        if (values.isEmpty()) return;
        List<String> sets = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        for (var e : values.entrySet()) { sets.add(field(s, e.getKey()).column() + " = :p" + params.size()); params.add(e.getValue()); }
        var q = jdbc.sql("update " + s.table() + " set " + String.join(", ", sets) + " where id = :id and character_id = :c");
        for (int i = 0; i < params.size(); i++) q.param("p" + i, params.get(i));
        q.param("id", id).param("c", cid).update();
    }

    public void delete(Spec s, UUID ws, UUID cid, UUID id) {
        if (jdbc.sql("delete from " + s.table() + " where id = :i and character_id = :c and workspace_id = :w")
                .param("i", id).param("c", cid).param("w", ws).update() == 0) throw ApiException.notFound(s.label());
    }
}
