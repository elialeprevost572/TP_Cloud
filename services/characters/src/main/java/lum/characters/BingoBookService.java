package lum.characters;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;
import lum.common.ApiException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Fiche Bingo Book : 14 rubriques dans un ordre fixe, toutes calculées à partir des données structurées.
 * Avec une date (mode chronologique), seuls les faits dont la date est connue et antérieure ou égale sont montrés.
 */
@Service
public class BingoBookService {

    /** Ordre obligatoire des rubriques (cahier des charges §7.1). */
    public static final List<String[]> SECTIONS = List.of(
            new String[]{"name", "Nom du personnage"},
            new String[]{"organization", "Organisation"},
            new String[]{"parent", "Parent divin"},
            new String[]{"command", "Commandement et responsabilités"},
            new String[]{"ranks", "Évolution des rangs"},
            new String[]{"weapons", "Armes et équipements"},
            new String[]{"specialties", "Spécialités"},
            new String[]{"powers", "Pouvoirs spéciaux"},
            new String[]{"techniques", "Techniques secrètes"},
            new String[]{"timeline", "Évolution chronologique et statistiques"},
            new String[]{"injuries", "Blessures et états physiques"},
            new String[]{"events", "Participation aux événements militaires"},
            new String[]{"rescues", "Sauvetages"},
            new String[]{"departure", "Défection, départ ou décès éventuel"});

    /** Fenêtre temporelle : null = mode auteur (tout). */
    public record AsOf(Integer year, Integer ordinal, boolean reader, Integer fromKey) {
        public AsOf(Integer year, Integer ordinal) { this(year, ordinal, false, null); }
        public AsOf(Integer year, Integer ordinal, boolean reader) { this(year, ordinal, reader, null); }
        Integer key() {
            return year == null ? null : year * 10000 + (ordinal == null ? 9999 : ordinal);
        }
    }

    private final JdbcClient jdbc;
    private final Defaults defaults;

    public BingoBookService(JdbcClient jdbc, Defaults defaults) {
        this.jdbc = jdbc;
        this.defaults = defaults;
    }

    private static Map<String, Object> date(Map<String, Object> r, String prefix) {
        if (r.get(prefix + "year") == null) return null;
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("year", r.get(prefix + "year"));
        d.put("label", r.get(prefix + "label"));
        d.put("sortKey", r.get(prefix + "sort_key"));
        d.put("bookId", r.get(prefix + "book_id"));
        return d;
    }

    /** Début de la période étudiée (un tome, une partie, un chapitre) : les faits antérieurs sont écartés. Propre au thread de la requête. */
    private static final ThreadLocal<Integer> FROM = new ThreadLocal<>();

    /** Fait daté ponctuel dans la période ? Sans date, il ne peut pas être situé : écarté quand une période est demandée. */
    private static boolean pointOk(Object sortKey) {
        Integer from = FROM.get();
        return from == null || (sortKey != null && ((Number) sortKey).intValue() >= from);
    }

    /** Fait durable (appartenance, possession…) : il compte s'il n'a pas pris fin avant le début de la période. */
    private static boolean intervalOk(Object endKey) {
        Integer from = FROM.get();
        return from == null || endKey == null || ((Number) endKey).intValue() >= from;
    }

    /** Vrai si le fait est visible à la date demandée. Un fait sans date reste visible (marqué « date inconnue »). */
    private static boolean visible(Object sortKey, Integer k) {
        return k == null || sortKey == null || ((Number) sortKey).intValue() <= k;
    }

    public Map<String, Object> sheet(UUID ws, UUID cid, AsOf asOf, boolean excludeRejected) {
        Integer previous = FROM.get();
        if (asOf != null && asOf.fromKey() != null) FROM.set(asOf.fromKey());
        try {
            return sheetInPeriod(ws, cid, asOf, excludeRejected);
        } finally {
            if (previous == null) FROM.remove(); else FROM.set(previous);
        }
    }

    private Map<String, Object> sheetInPeriod(UUID ws, UUID cid, AsOf asOf, boolean excludeRejected) {
        Integer k = asOf == null ? null : asOf.key();
        var rows = jdbc.sql("select display_name, birth_year, description, importance from characters where id = :i and workspace_id = :w and deleted_at is null")
                .param("i", cid).param("w", ws).query().listOfRows();
        if (rows.isEmpty()) throw ApiException.notFound("Personnage");
        var c = rows.get(0);
        // Mode lecteur : seuls les faits confirmés sont montrés (ni hypothèses, ni propositions, ni suggestions)
        boolean reader = asOf != null && asOf.reader();
        String statusFilter = reader ? " and %s = 'CONFIRME'" : excludeRejected ? " and %s not in ('REJETE','SUGGESTION_IA')" : "";

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", cid);
        out.put("displayName", c.get("display_name"));
        out.put("description", c.get("description"));
        out.put("asOf", asOf == null || asOf.year() == null ? null : Map.of("year", asOf.year(), "ordinal", asOf.ordinal() == null ? 9999 : asOf.ordinal()));
        out.put("names", jdbc.sql("select kind, value from character_names where character_id = :c order by kind, position").param("c", cid).query().listOfRows());
        out.put("aliases", jdbc.sql("select value, category from character_aliases where character_id = :c and is_active order by value").param("c", cid).query().listOfRows());

        // 2 et 3 : appartenances et filiation
        var memberships = jdbc.sql(("""
                select m.relation_kind, m.role, m.validation_status, m.comment, o.name as organization, o.org_type,
                       f.year as f_year, f.label as f_label, f.sort_key as f_sort_key, f.book_id as f_book_id,
                       t.year as t_year, t.label as t_label, t.sort_key as t_sort_key, t.book_id as t_book_id
                from organization_memberships m join organizations o on o.id = m.organization_id
                left join narrative_dates f on f.id = m.from_date_id left join narrative_dates t on t.id = m.to_date_id
                where m.character_id = :c""" + statusFilter.formatted("m.validation_status") + " order by f.sort_key nulls first"))
                .param("c", cid).query().listOfRows();
        List<Map<String, Object>> orgs = new ArrayList<>();
        List<Map<String, Object>> parents = new ArrayList<>();
        for (var m : memberships) {
            if (!visible(m.get("f_sort_key"), k) || !intervalOk(m.get("t_sort_key"))) continue;
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("organization", m.get("organization"));
            v.put("type", m.get("org_type"));
            v.put("role", m.get("role"));
            v.put("from", date(m, "f_"));
            // Une fin postérieure à la date consultée n'est pas encore connue à cette date.
            v.put("to", visible(m.get("t_sort_key"), k) ? date(m, "t_") : null);
            v.put("validationStatus", m.get("validation_status"));
            v.put("comment", m.get("comment"));
            ("PARENT".equals(m.get("relation_kind")) ? parents : orgs).add(v);
        }

        var commands = filterDated(jdbc.sql(("""
                select p.function, p.validation_status, p.comment, o.name as organization,
                       f.year as f_year, f.label as f_label, f.sort_key as f_sort_key, f.book_id as f_book_id,
                       t.year as t_year, t.label as t_label, t.sort_key as t_sort_key, t.book_id as t_book_id
                from command_positions p left join organizations o on o.id = p.organization_id
                left join narrative_dates f on f.id = p.from_date_id left join narrative_dates t on t.id = p.to_date_id
                where p.character_id = :c""" + statusFilter.formatted("p.validation_status") + " order by f.sort_key nulls first"))
                .param("c", cid).query().listOfRows(), k, true);

        // 5 : chaîne de rangs
        var rankRows = jdbc.sql(("""
                select r.code, r.position, h.validation_status, h.comment, d.year as d_year, d.label as d_label, d.sort_key as d_sort_key, d.book_id as d_book_id
                from character_rank_history h join ranks r on r.id = h.rank_id join narrative_dates d on d.id = h.date_id
                where h.character_id = :c""" + statusFilter.formatted("h.validation_status") + " order by d.sort_key, r.position"))
                .param("c", cid).query().listOfRows();
        List<Map<String, Object>> rankHistory = new ArrayList<>();
        Map<String, Object> beforePeriod = null;   // dernier rang connu avant la période : c'est le rang de départ
        for (var r : rankRows) {
            if (!visible(r.get("d_sort_key"), k)) continue;
            if (!pointOk(r.get("d_sort_key"))) { beforePeriod = r; continue; }
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("code", r.get("code"));
            v.put("date", date(r, "d_"));
            v.put("validationStatus", r.get("validation_status"));
            v.put("comment", r.get("comment"));
            rankHistory.add(v);
        }
        if (beforePeriod != null) {
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("code", beforePeriod.get("code"));
            v.put("date", date(beforePeriod, "d_"));
            v.put("validationStatus", beforePeriod.get("validation_status"));
            v.put("comment", beforePeriod.get("comment"));
            v.put("carriedOver", true);   // rang atteint avant la période étudiée
            rankHistory.add(0, v);
        }
        String rankChain = String.join(" → ", rankHistory.stream().map(r -> {
            var d = (Map<?, ?>) r.get("date");
            String when = d.get("label") != null ? d.get("label") + " " + d.get("year") : "en " + d.get("year");
            return r.get("code") + " " + when;
        }).toList());
        String currentRank = rankHistory.isEmpty() ? null : (String) rankHistory.get(rankHistory.size() - 1).get("code");

        // 6 à 9 : objets, spécialités, pouvoirs, techniques
        var weapons = filterDated(jdbc.sql(("""
                select wp.name, wp.weapon_type as category, wp.description, o.validation_status, o.acquisition_mode, o.mastery_level,
                       f.year as f_year, f.label as f_label, f.sort_key as f_sort_key, f.book_id as f_book_id,
                       t.year as t_year, t.label as t_label, t.sort_key as t_sort_key, t.book_id as t_book_id
                from weapon_ownership o join weapons wp on wp.id = o.weapon_id
                left join narrative_dates f on f.id = o.from_date_id left join narrative_dates t on t.id = o.to_date_id
                where o.character_id = :c""" + statusFilter.formatted("o.validation_status") + " order by f.sort_key nulls first, wp.name"))
                .param("c", cid).query().listOfRows(), k, true);
        var specialties = jdbc.sql("select s.name from character_specialties cs join specialties s on s.id = cs.specialty_id where cs.character_id = :c order by s.name")
                .param("c", cid).query(String.class).list();
        var powers = filterDated(jdbc.sql(("""
                select p.name, p.description, cp.validation_status, cp.mastery_level, cp.restrictions,
                       f.year as f_year, f.label as f_label, f.sort_key as f_sort_key, f.book_id as f_book_id,
                       t.year as t_year, t.label as t_label, t.sort_key as t_sort_key, t.book_id as t_book_id
                from character_powers cp join powers p on p.id = cp.power_id left join narrative_dates f on f.id = cp.from_date_id
                left join narrative_dates t on t.id = cp.lost_date_id
                where cp.character_id = :c""" + statusFilter.formatted("cp.validation_status") + " order by f.sort_key nulls first, p.name"))
                .param("c", cid).query().listOfRows(), k, true);
        var techniques = filterDated(jdbc.sql(("""
                select t.name, t.description, t.category, t.is_ultimate, u.validation_status,
                       f.year as f_year, f.label as f_label, f.sort_key as f_sort_key, f.book_id as f_book_id
                from technique_users u join techniques t on t.id = u.technique_id left join narrative_dates f on f.id = u.first_mastery_date_id
                where u.character_id = :c""" + statusFilter.formatted("u.validation_status") + " order by t.category nulls first, f.sort_key nulls first, t.name"))
                .param("c", cid).query().listOfRows(), k, false);

        // 10 et 11 : relevés et états physiques
        Map<String, Object> stats = statistics(ws, cid, k, excludeRejected, reader);
        @SuppressWarnings("unchecked")
        var snapshots = (List<Map<String, Object>>) stats.get("snapshots");
        List<Map<String, Object>> injuries = new ArrayList<>();
        for (var s : snapshots) {
            if (s.get("physicalState") == null) continue;
            Map<String, Object> st = new LinkedHashMap<>();
            st.put("kind", "ETAT");
            st.put("date", s.get("date"));
            st.put("state", s.get("physicalState"));
            injuries.add(st);
        }
        // Blessures saisies dans leur propre registre
        for (var r : jdbc.sql(("""
                select i.injury_type, i.location, i.severity, i.consequences, i.treatment, i.permanent_effects, i.validation_status,
                       h.id as healer_id, h.display_name as healer,
                       d.year as d_year, d.label as d_label, d.sort_key as d_sort_key, d.book_id as d_book_id,
                       x.year as x_year, x.label as x_label, x.sort_key as x_sort_key, x.book_id as x_book_id
                from injuries i left join narrative_dates d on d.id = i.date_id left join narrative_dates x on x.id = i.healed_date_id
                left join characters h on h.id = i.healer_id and h.deleted_at is null
                where i.character_id = :c""" + statusFilter.formatted("i.validation_status") + " order by d.sort_key nulls first"))
                .param("c", cid).query().listOfRows()) {
            if (!visible(r.get("d_sort_key"), k) || !pointOk(r.get("d_sort_key"))) continue;
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("kind", "BLESSURE");
            v.put("date", date(r, "d_"));
            StringBuilder state = new StringBuilder((String) r.get("injury_type"));
            if (r.get("location") != null) state.append(" — ").append(r.get("location"));
            v.put("state", state.toString());
            v.put("severity", r.get("severity"));
            // La guérison n'est connue qu'à partir de sa date
            v.put("healedDate", visible(r.get("x_sort_key"), k) ? date(r, "x_") : null);
            v.put("healer", r.get("healer"));
            v.put("healerId", r.get("healer_id"));
            v.put("consequences", r.get("consequences"));
            v.put("treatment", r.get("treatment"));
            v.put("permanentEffects", r.get("permanent_effects"));
            v.put("validationStatus", r.get("validation_status"));
            injuries.add(v);
        }
        injuries.sort(Comparator.comparing((Map<String, Object> m) -> m.get("date") == null ? Integer.MIN_VALUE
                : ((Number) ((Map<?, ?>) m.get("date")).get("sortKey")).intValue()));

        // 12 : événements (participations directes + événements des relevés)
        var events = new ArrayList<Map<String, Object>>();
        for (var e : jdbc.sql("""
                select e.name, e.category, p.role, e.validation_status, d.year as d_year, d.label as d_label, d.sort_key as d_sort_key, d.book_id as d_book_id
                from event_participants p join events e on e.id = p.event_id left join narrative_dates d on d.id = e.date_id
                where p.character_id = :c and e.category not in (@LIFE@) and (p.role is null or p.role not in (@LIFE@))
                union
                select distinct e.name, e.category, s.role_in_event as role, e.validation_status, d.year, d.label, d.sort_key, d.book_id
                from stat_snapshots s join events e on e.id = s.event_id left join narrative_dates d on d.id = e.date_id
                where s.character_id = :c
                order by d_sort_key nulls first
                """.replace("@LIFE@", FactsService.LIFE_SQL)).param("c", cid).query().listOfRows()) {
            if (!visible(e.get("d_sort_key"), k) || !pointOk(e.get("d_sort_key"))) continue;
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("name", e.get("name"));
            v.put("category", e.get("category"));
            v.put("role", e.get("role"));
            v.put("date", date(e, "d_"));
            events.add(v);
        }

        // 13 : sauvetages, dans les deux sens
        var rescues = new ArrayList<Map<String, Object>>();
        for (var r : jdbc.sql(("""
                select case when r.rescued_id = :c then 'SAUVE_PAR' else 'A_SAUVE' end as direction,
                       o.id as other_id, o.display_name as other_name, r.danger, r.validation_status,
                       d.year as d_year, d.label as d_label, d.sort_key as d_sort_key, d.book_id as d_book_id
                from rescues r join characters o on o.id = case when r.rescued_id = :c then r.rescuer_id else r.rescued_id end
                left join narrative_dates d on d.id = r.date_id
                where (r.rescued_id = :c or r.rescuer_id = :c)""" + statusFilter.formatted("r.validation_status") + " order by d.sort_key nulls first, o.display_name"))
                .param("c", cid).query().listOfRows()) {
            if (!visible(r.get("d_sort_key"), k) || !pointOk(r.get("d_sort_key"))) continue;
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("direction", r.get("direction"));
            v.put("otherId", r.get("other_id"));
            v.put("otherName", r.get("other_name"));
            v.put("danger", r.get("danger"));
            v.put("date", date(r, "d_"));
            v.put("validationStatus", r.get("validation_status"));
            rescues.add(v);
        }

        // 14 : défection, départ, décès, retour
        var departures = new ArrayList<Map<String, Object>>();
        String narrativeStatus = "VIVANT";
        for (var e : jdbc.sql("""
                select e.name, case when e.category in (@LIFE@) then e.category else p.role end as category, e.description, e.validation_status, d.year as d_year, d.label as d_label, d.sort_key as d_sort_key, d.book_id as d_book_id
                from event_participants p join events e on e.id = p.event_id left join narrative_dates d on d.id = e.date_id
                where p.character_id = :c and (e.category in (@LIFE@) or p.role in (@LIFE@)) order by d.sort_key nulls first
                """.replace("@LIFE@", FactsService.LIFE_SQL)).param("c", cid).query().listOfRows()) {
            if (!visible(e.get("d_sort_key"), k) || !pointOk(e.get("d_sort_key"))) continue;
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("category", e.get("category"));
            v.put("name", e.get("name"));
            v.put("description", e.get("description"));
            v.put("date", date(e, "d_"));
            v.put("validationStatus", e.get("validation_status"));
            departures.add(v);
            narrativeStatus = switch ((String) e.get("category")) {
                case "DECES" -> "DECEDE";
                case "DEFECTION" -> "DESERTEUR";
                case "DEPART" -> "PARTI";
                case "DISPARITION" -> "DISPARU";
                case "MORT_PRESUMEE" -> "PRESUME_MORT";
                case "RESURRECTION" -> "RESSUSCITE";
                case "RETRAIT" -> "RETIRE";
                default -> "VIVANT";
            };
        }

        out.put("currentRank", currentRank);
        out.put("narrativeStatus", narrativeStatus);
        out.put("age", age(c, snapshots, asOf));

        Map<String, Object> sections = new LinkedHashMap<>();
        sections.put("name", c.get("display_name"));
        sections.put("organization", orgs);
        sections.put("parent", parents);
        sections.put("command", commands);
        sections.put("ranks", Map.of("chain", rankChain, "history", rankHistory));
        sections.put("weapons", weapons);
        sections.put("specialties", specialties);
        sections.put("powers", powers);
        sections.put("techniques", techniques);
        sections.put("timeline", stats);
        sections.put("injuries", injuries);
        sections.put("events", events);
        sections.put("rescues", rescues);
        sections.put("departure", departures);
        out.put("sectionOrder", SECTIONS.stream().map(s -> Map.of("key", s[0], "title", s[1])).toList());
        out.put("sections", sections);
        return out;
    }

    private static List<Map<String, Object>> filterDated(List<Map<String, Object>> rows, Integer k, boolean hasEnd) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (var r : rows) {
            if (!visible(r.get("f_sort_key"), k)) continue;
            if (hasEnd ? !intervalOk(r.get("t_sort_key")) : !pointOk(r.get("f_sort_key"))) continue;
            Map<String, Object> v = new LinkedHashMap<>();
            for (var e : r.entrySet()) {
                if (e.getKey().startsWith("f_") || e.getKey().startsWith("t_")) continue;
                v.put(toCamel(e.getKey()), e.getValue());
            }
            v.put("from", date(r, "f_"));
            if (hasEnd) v.put("to", visible(r.get("t_sort_key"), k) ? date(r, "t_") : null);
            out.add(v);
        }
        return out;
    }

    private static String toCamel(String s) {
        StringBuilder sb = new StringBuilder();
        boolean up = false;
        for (char ch : s.toCharArray()) {
            if (ch == '_') { up = true; continue; }
            sb.append(up ? Character.toUpperCase(ch) : ch);
            up = false;
        }
        return sb.toString();
    }

    /** Âge à la date : calculé si l'année de naissance est connue, sinon déduit du dernier âge déclaré (approximatif). */
    private static Map<String, Object> age(Map<String, Object> c, List<Map<String, Object>> snapshots, AsOf asOf) {
        Integer birth = (Integer) c.get("birth_year");
        Integer refYear = asOf != null && asOf.year() != null ? asOf.year() : null;
        if (birth != null) {
            if (refYear == null) return Map.of("kind", "NAISSANCE", "birthYear", birth);
            return Map.of("kind", "CALCULE", "value", refYear - birth);
        }
        Map<String, Object> last = null;
        for (var s : snapshots) if (s.get("ageStated") != null) last = s;
        if (last == null) return null;
        int lastYear = ((Number) ((Map<?, ?>) last.get("date")).get("year")).intValue();
        int age = (Integer) last.get("ageStated");
        if (refYear == null || refYear == lastYear) return Map.of("kind", "DECLARE", "value", age, "year", lastYear);
        return Map.of("kind", "APPROXIMATIF", "value", age + (refYear - lastYear), "basedOnYear", lastYear);
    }

    /** Relevés triés, moyennes, dernier relevé, meilleur relevé annuel, maximums et moyennes annuelles. */
    public Map<String, Object> statistics(UUID ws, UUID cid, Integer k, boolean excludeRejected) {
        return statistics(ws, cid, k, excludeRejected, false);
    }

    /** Relevés d'une période : seuls ceux dont la date est comprise entre fromKey et k (bornes facultatives). */
    public Map<String, Object> statistics(UUID ws, UUID cid, Integer k, boolean excludeRejected, boolean confirmedOnly, Integer fromKey) {
        Integer previous = FROM.get();
        if (fromKey != null) FROM.set(fromKey);
        try {
            return statistics(ws, cid, k, excludeRejected, confirmedOnly);
        } finally {
            if (previous == null) FROM.remove(); else FROM.set(previous);
        }
    }

    public Map<String, Object> statistics(UUID ws, UUID cid, Integer k, boolean excludeRejected, boolean confirmedOnly) {
        var snaps = jdbc.sql("""
                select s.id, s.stat_system_id, s.age_stated, s.physical_state, s.role_in_event, s.comment, s.validation_status,
                       r.code as rank_code, e.name as event_name,
                       d.year as d_year, d.label as d_label, d.sort_key as d_sort_key, d.book_id as d_book_id
                from stat_snapshots s join narrative_dates d on d.id = s.date_id
                left join ranks r on r.id = s.observed_rank_id left join events e on e.id = s.event_id
                where s.character_id = :c
                order by d.sort_key, s.created_at
                """).param("c", cid).query().listOfRows();
        var values = jdbc.sql("""
                select v.snapshot_id, i.code, v.value from stat_values v join stat_indicators i on i.id = v.indicator_id
                join stat_snapshots s on s.id = v.snapshot_id where s.character_id = :c
                """).param("c", cid).query().listOfRows();
        Map<Object, Map<String, BigDecimal>> bySnap = new LinkedHashMap<>();
        for (var v : values) bySnap.computeIfAbsent(v.get("snapshot_id"), x -> new LinkedHashMap<>()).put((String) v.get("code"), (BigDecimal) v.get("value"));

        // Chaque relevé suit les indicateurs de l'échelle de son tome ; la liste affichée réunit ceux des relevés montrés
        Map<Object, List<String>> codesOf = new HashMap<>();
        java.util.function.Function<Object, List<String>> systemCodes = id -> codesOf.computeIfAbsent(id, x ->
                jdbc.sql("select code from stat_indicators where stat_system_id = :s order by position").param("s", x).query(String.class).list());
        List<Map<String, Object>> kept = new ArrayList<>();
        java.util.LinkedHashSet<String> union = new java.util.LinkedHashSet<>();
        for (var s : snaps) {
            if (!visible(s.get("d_sort_key"), k) || !pointOk(s.get("d_sort_key"))) continue;
            String st = (String) s.get("validation_status");
            if (excludeRejected && ("REJETE".equals(st) || "SUGGESTION_IA".equals(st))) continue;
            if (confirmedOnly && !"CONFIRME".equals(st)) continue;
            kept.add(s);
            union.addAll(systemCodes.apply(s.get("stat_system_id")));
        }
        if (union.isEmpty()) union.addAll(systemCodes.apply(defaults.effective(Defaults.STATS_KIND, ws, null, null)));
        List<String> codes = new ArrayList<>(union);
        List<Map<String, Object>> list = new ArrayList<>();
        for (var s : kept) {
            String st = (String) s.get("validation_status");
            List<String> own = systemCodes.apply(s.get("stat_system_id"));
            Map<String, BigDecimal> vals = bySnap.getOrDefault(s.get("id"), Map.of());
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("id", s.get("id"));
            v.put("date", date(s, "d_"));
            v.put("ageStated", s.get("age_stated"));
            Map<String, Object> ordered = new LinkedHashMap<>();
            for (String code : codes) ordered.put(code, vals.get(code)); // null = inconnu, jamais 0
            v.put("values", ordered);
            v.put("average", average(vals, own));
            v.put("rank", s.get("rank_code"));
            v.put("event", s.get("event_name"));
            v.put("physicalState", s.get("physical_state"));
            v.put("role", s.get("role_in_event"));
            v.put("comment", s.get("comment"));
            v.put("validationStatus", st);
            list.add(v);
        }

        Map<Integer, List<Map<String, Object>>> byYear = new TreeMap<>();
        for (var s : list) byYear.computeIfAbsent(((Number) ((Map<?, ?>) s.get("date")).get("year")).intValue(), y -> new ArrayList<>()).add(s);
        List<Map<String, Object>> annual = new ArrayList<>();
        for (var e : byYear.entrySet()) {
            Map<String, Object> y = new LinkedHashMap<>();
            y.put("year", e.getKey());
            Map<String, Object> means = new LinkedHashMap<>();
            for (String code : codes) {
                var vs = e.getValue().stream().map(s -> (BigDecimal) ((Map<?, ?>) s.get("values")).get(code)).filter(Objects::nonNull).toList();
                means.put(code, vs.isEmpty() ? null : vs.stream().reduce(BigDecimal.ZERO, BigDecimal::add).divide(BigDecimal.valueOf(vs.size()), 1, RoundingMode.HALF_UP));
            }
            y.put("annualAverages", means);
            // Meilleur relevé annuel : celui dont la moyenne (complète) est la plus haute
            var best = e.getValue().stream().filter(s -> s.get("average") != null)
                    .max(Comparator.comparing(s -> (BigDecimal) s.get("average"))).orElse(null);
            y.put("bestSnapshot", best == null ? null : Map.of("id", best.get("id"), "date", best.get("date"), "average", best.get("average"), "values", best.get("values")));
            y.put("count", e.getValue().size());
            annual.add(y);
        }
        // Maximums individuels par caractéristique (distincts du meilleur relevé)
        Map<String, Object> maxima = new LinkedHashMap<>();
        for (String code : codes) {
            Map<String, Object> best = null;
            BigDecimal bv = null;
            for (var s : list) {
                BigDecimal v = (BigDecimal) ((Map<?, ?>) s.get("values")).get(code);
                if (v != null && (bv == null || v.compareTo(bv) > 0)) { bv = v; best = s; }
            }
            maxima.put(code, best == null ? null : Map.of("value", bv, "date", best.get("date")));
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("indicators", codes);
        out.put("snapshots", list);
        out.put("latest", list.isEmpty() ? null : list.get(list.size() - 1));
        out.put("annual", annual);
        out.put("maxima", maxima);
        return out;
    }

    /** Moyenne des indicateurs, seulement si toutes les valeurs sont connues. */
    public static BigDecimal average(Map<String, BigDecimal> vals, List<String> codes) {
        if (codes.isEmpty()) return null;
        BigDecimal sum = BigDecimal.ZERO;
        for (String c : codes) {
            BigDecimal v = vals.get(c);
            if (v == null) return null;
            sum = sum.add(v);
        }
        return sum.divide(BigDecimal.valueOf(codes.size()), 1, RoundingMode.HALF_UP);
    }
}
