package lum.characters;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lum.characters.Facts.CommandIn;
import lum.characters.Facts.D;
import lum.characters.Facts.EventIn;
import lum.characters.Facts.ItemIn;
import lum.characters.Facts.MembershipIn;
import lum.characters.Facts.RankIn;
import lum.characters.Facts.RescueIn;
import lum.characters.Facts.SnapshotIn;
import lum.common.ApiException;
import lum.common.Text;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Saisie des faits datés d'un personnage : rangs, relevés, appartenances, objets, événements. */
@Service
public class FactsService {
    static final Set<String> STATUSES = Set.of("CONFIRME", "PROVISOIRE", "HYPOTHESE", "SUGGESTION_IA", "A_VERIFIER", "REJETE", "INCONNU");
    /** Événements qui changent le statut narratif d'un personnage (vivant, décédé, disparu…), dans l'ordre du récit. */
    public static final List<String> LIFE_CATEGORIES = List.of(
            "DECES", "DEFECTION", "DEPART", "RETOUR", "DISPARITION", "MORT_PRESUMEE", "RESURRECTION", "RETRAIT");
    /** Même liste, prête à être insérée dans un « in (...) » SQL (valeurs fixes du code, jamais saisies). */
    public static final String LIFE_SQL = LIFE_CATEGORIES.stream().map(c -> "'" + c + "'").collect(java.util.stream.Collectors.joining(","));
    static final List<String> ITEM_TYPES = List.of("weapon", "power", "technique", "specialty");

    private final JdbcClient jdbc;
    private final Defaults defaults;
    private final Dates dates;

    public FactsService(JdbcClient jdbc, Defaults defaults, Dates dates) {
        this.jdbc = jdbc;
        this.defaults = defaults;
        this.dates = dates;
    }

    static String status(String s) {
        String v = s == null || s.isBlank() ? "CONFIRME" : s;
        if (!STATUSES.contains(v)) throw ApiException.badRequest("Statut de validation invalide : " + v);
        return v;
    }

    private UUID date(UUID ws, D d) {
        return d == null ? null : dates.findOrCreate(ws, d);
    }

    public UUID organization(UUID ws, String name, String type) {
        if (name == null || name.isBlank()) throw ApiException.badRequest("Nom d'organisation requis");
        String t = type == null || type.isBlank() ? "BUNGALOW" : type;
        String n = Text.normalize(name);
        return jdbc.sql("select id from organizations where workspace_id = :w and normalized_name = :n and org_type = :t")
                .param("w", ws).param("n", n).param("t", t).query(UUID.class).optional().orElseGet(() -> {
                    UUID id = UUID.randomUUID();
                    jdbc.sql("insert into organizations(id, workspace_id, name, normalized_name, org_type) values (:i,:w,:nm,:n,:t)")
                            .param("i", id).param("w", ws).param("nm", name.strip()).param("n", n).param("t", t).update();
                    return id;
                });
    }

    @Transactional
    public UUID addRank(UUID ws, UUID cid, RankIn r) {
        if (r.code() == null || r.code().isBlank()) throw ApiException.badRequest("Code de rang requis");
        UUID book = r.date() == null ? null : r.date().bookId();
        UUID rankId = defaults.rankId(ws, book, r.code().strip());
        if (rankId == null) rankId = defaults.addRank(ws, book, r.code().strip());
        UUID dateId = date(ws, r.date());
        if (dateId == null) throw ApiException.badRequest("Une date (année) est requise pour un rang");
        var dup = jdbc.sql("select id from character_rank_history where character_id = :c and rank_id = :r and date_id = :d")
                .param("c", cid).param("r", rankId).param("d", dateId).query(UUID.class).optional();
        if (dup.isPresent()) return dup.get();
        UUID id = UUID.randomUUID();
        jdbc.sql("insert into character_rank_history(id, workspace_id, character_id, rank_id, date_id, validation_status, comment) values (:i,:w,:c,:r,:d,:s,:cm)")
                .param("i", id).param("w", ws).param("c", cid).param("r", rankId).param("d", dateId)
                .param("s", status(r.status())).param("cm", r.comment()).update();
        return id;
    }

    /** Relevé : les valeurs absentes restent inconnues (aucune ligne), jamais remplacées par 0. */
    @Transactional
    public UUID addSnapshot(UUID ws, UUID cid, SnapshotIn s) {
        UUID dateId = date(ws, s.date());
        if (dateId == null) throw ApiException.badRequest("Une date (année) est requise pour un relevé");
        UUID book = s.date() == null ? null : s.date().bookId();
        UUID sys = defaults.effective(Defaults.STATS_KIND, ws, null, book);
        var limits = jdbc.sql("select min_value, max_value from stat_systems where id = :s").param("s", sys).query().singleRow();
        BigDecimal min = (BigDecimal) limits.get("min_value");
        BigDecimal max = (BigDecimal) limits.get("max_value");
        UUID snap = UUID.randomUUID();
        UUID rank = null;
        if (s.rankCode() != null && !s.rankCode().isBlank()) {
            rank = defaults.rankId(ws, book, s.rankCode().strip());
            if (rank == null) rank = defaults.addRank(ws, book, s.rankCode().strip());
        }
        UUID eventId = s.eventName() == null || s.eventName().isBlank() ? null : event(ws, s.eventName(), "AUTRE", s.date(), null);
        jdbc.sql("""
                insert into stat_snapshots(id, workspace_id, character_id, stat_system_id, date_id, event_id, age_stated, observed_rank_id,
                                           physical_state, role_in_event, comment, validation_status)
                values (:i,:w,:c,:sys,:d,:e,:a,:r,:st,:ro,:cm,:vs)
                """).param("i", snap).param("w", ws).param("c", cid).param("sys", sys).param("d", dateId).param("e", eventId)
                .param("a", s.ageStated()).param("r", rank).param("st", s.state()).param("ro", s.role()).param("cm", s.comment())
                .param("vs", status(s.status())).update();
        if (s.values() != null) {
            for (Map.Entry<String, Number> e : s.values().entrySet()) {
                if (e.getValue() == null) continue;
                UUID ind = jdbc.sql("select id from stat_indicators where stat_system_id = :s and code = :c").param("s", sys).param("c", e.getKey())
                        .query(UUID.class).optional().orElseThrow(() -> ApiException.badRequest("Indicateur inconnu : " + e.getKey()));
                BigDecimal v = new BigDecimal(e.getValue().toString());
                if (v.compareTo(min) < 0 || (max != null && v.compareTo(max) > 0))
                    throw ApiException.badRequest("Valeur hors des limites du système (" + e.getKey() + " = " + v + ")");
                jdbc.sql("insert into stat_values(snapshot_id, indicator_id, value) values (:s,:i,:v)")
                        .param("s", snap).param("i", ind).param("v", v).update();
            }
        }
        return snap;
    }

    /** Organisation désignée par identifiant (elle doit exister dans l'espace) ou par nom (créée au besoin). */
    public UUID resolveOrganization(UUID ws, UUID id, String name, String type, boolean required) {
        if (id != null) {
            if (jdbc.sql("select count(*) from organizations where id = :i and workspace_id = :w").param("i", id).param("w", ws).query(Long.class).single() == 0)
                throw ApiException.notFound("Organisation");
            return id;
        }
        if (name == null || name.isBlank()) {
            if (required) throw ApiException.badRequest("Une organisation est requise");
            return null;
        }
        return organization(ws, name, type);
    }

    @Transactional
    public void addMembership(UUID ws, UUID cid, MembershipIn m) {
        String kind = m.relationKind() == null ? "AFFILIATION" : m.relationKind();
        if (!kind.equals("AFFILIATION") && !kind.equals("PARENT")) throw ApiException.badRequest("relationKind invalide");
        String type = m.orgType() != null ? m.orgType() : (kind.equals("PARENT") ? "DIVINITE" : "BUNGALOW");
        UUID org = resolveOrganization(ws, m.organizationId(), m.organization(), type, true);
        jdbc.sql("""
                insert into organization_memberships(id, workspace_id, character_id, organization_id, relation_kind, role,
                                                     from_date_id, to_date_id, validation_status, comment)
                values (:i,:w,:c,:o,:k,:r,:f,:t,:s,:cm)
                """).param("i", UUID.randomUUID()).param("w", ws).param("c", cid).param("o", org).param("k", kind)
                .param("r", m.role()).param("f", date(ws, m.from())).param("t", date(ws, m.to()))
                .param("s", status(m.status())).param("cm", m.comment()).update();
    }

    @Transactional
    public void addCommand(UUID ws, UUID cid, CommandIn c) {
        UUID org = resolveOrganization(ws, c.organizationId(), c.organization(), c.orgType() == null ? "BUNGALOW" : c.orgType(), false);
        jdbc.sql("""
                insert into command_positions(id, workspace_id, character_id, organization_id, function, from_date_id, to_date_id,
                                              validation_status, comment)
                values (:i,:w,:c,:o,:f,:fd,:td,:s,:cm)
                """).param("i", UUID.randomUUID()).param("w", ws).param("c", cid).param("o", org)
                .param("f", c.function() == null ? "Commandement" : c.function())
                .param("fd", date(ws, c.from())).param("td", date(ws, c.to())).param("s", status(c.status())).param("cm", c.comment()).update();
    }

    /** Événement nommé (bataille, décès…), créé une fois par nom et par date. */
    public UUID event(UUID ws, String name, String category, D d, String description) {
        UUID dateId = date(ws, d);
        var existing = jdbc.sql("select id, category from events where workspace_id = :w and name = :n and date_id is not distinct from :d")
                .param("w", ws).param("n", name).param("d", dateId).query().listOfRows();
        if (!existing.isEmpty()) {
            UUID found = (UUID) existing.get(0).get("id");
            // Un événement créé comme simple « événement associé » (catégorie AUTRE) qui devient un décès, une défection… prend cette catégorie :
            // sinon le changement de statut ne serait jamais pris en compte ni supprimable
            if ("AUTRE".equals(existing.get(0).get("category")) && category != null && !"AUTRE".equals(category))
                jdbc.sql("update events set category = :c where id = :i").param("c", category).param("i", found).update();
            return found;
        }
        UUID id = UUID.randomUUID();
        jdbc.sql("insert into events(id, workspace_id, name, description, category, date_id) values (:i,:w,:n,:de,:c,:d)")
                .param("i", id).param("w", ws).param("n", name).param("de", description).param("c", category).param("d", dateId).update();
        return id;
    }

    /** Décès, défection, départ, retour : événement daté auquel le personnage participe. */
    @Transactional
    public void addCharacterEvent(UUID ws, UUID cid, EventIn e, String displayName) {
        String kind = e.kind() == null ? "AUTRE" : e.kind();
        if (!LIFE_CATEGORIES.contains(kind) && !kind.equals("AUTRE"))
            throw ApiException.badRequest("Catégorie d'événement invalide : " + kind);
        String label = switch (kind) {
            case "DECES" -> "Décès";
            case "DEFECTION" -> "Défection";
            case "DEPART" -> "Départ";
            case "RETOUR" -> "Retour";
            case "DISPARITION" -> "Disparition";
            case "MORT_PRESUMEE" -> "Mort présumée";
            case "RESURRECTION" -> "Résurrection";
            case "RETRAIT" -> "Retrait";
            default -> "Événement";
        };
        String name = e.name() != null && !e.name().isBlank() ? e.name() : label + " — " + displayName;
        UUID ev = event(ws, name, kind, e.date(), e.comment());
        jdbc.sql("update events set validation_status = :s where id = :e").param("s", status(e.status())).param("e", ev).update();
        jdbc.sql("insert into event_participants(event_id, character_id, role, comment) values (:e,:c,:r,:cm) on conflict do nothing")
                .param("e", ev).param("c", cid).param("r", kind).param("cm", e.comment()).update();
    }

    @Transactional
    public void addItem(UUID ws, UUID cid, String type, ItemIn it) {
        if (!ITEM_TYPES.contains(type)) throw ApiException.badRequest("Type inconnu : " + type);
        if (it.name() == null || it.name().isBlank()) throw ApiException.badRequest("Nom requis");
        String n = Text.normalize(it.name());
        UUID dateId = date(ws, it.date());
        String st = status(it.status());
        switch (type) {
            case "weapon" -> {
                UUID id = findOrInsert("weapons", ws, n, () -> {
                    UUID x = UUID.randomUUID();
                    jdbc.sql("insert into weapons(id, workspace_id, name, normalized_name, weapon_type, description) values (:i,:w,:nm,:n,:t,:d)")
                            .param("i", x).param("w", ws).param("nm", it.name().strip()).param("n", n).param("t", it.category())
                            .param("d", it.description()).update();
                    return x;
                });
                jdbc.sql("insert into weapon_ownership(id, workspace_id, weapon_id, character_id, from_date_id, validation_status) values (:i,:w,:wp,:c,:d,:s)")
                        .param("i", UUID.randomUUID()).param("w", ws).param("wp", id).param("c", cid).param("d", dateId).param("s", st).update();
            }
            case "power" -> {
                UUID id = findOrInsert("powers", ws, n, () -> {
                    UUID x = UUID.randomUUID();
                    jdbc.sql("insert into powers(id, workspace_id, name, normalized_name, description) values (:i,:w,:nm,:n,:d)")
                            .param("i", x).param("w", ws).param("nm", it.name().strip()).param("n", n).param("d", it.description()).update();
                    return x;
                });
                jdbc.sql("insert into character_powers(id, workspace_id, character_id, power_id, from_date_id, validation_status) values (:i,:w,:c,:p,:d,:s) on conflict do nothing")
                        .param("i", UUID.randomUUID()).param("w", ws).param("c", cid).param("p", id).param("d", dateId).param("s", st).update();
            }
            case "technique" -> {
                UUID id = findOrInsert("techniques", ws, n, () -> {
                    UUID x = UUID.randomUUID();
                    jdbc.sql("insert into techniques(id, workspace_id, name, normalized_name, description, category, is_ultimate) values (:i,:w,:nm,:n,:d,:c,:u)")
                            .param("i", x).param("w", ws).param("nm", it.name().strip()).param("n", n).param("d", it.description())
                            .param("c", it.category()).param("u", Boolean.TRUE.equals(it.ultimate())).update();
                    return x;
                });
                jdbc.sql("insert into technique_users(technique_id, character_id, first_mastery_date_id, validation_status) values (:t,:c,:d,:s) on conflict do nothing")
                        .param("t", id).param("c", cid).param("d", dateId).param("s", st).update();
            }
            default -> {
                UUID id = findOrInsert("specialties", ws, n, () -> {
                    UUID x = UUID.randomUUID();
                    jdbc.sql("insert into specialties(id, workspace_id, name, normalized_name) values (:i,:w,:nm,:n)")
                            .param("i", x).param("w", ws).param("nm", it.name().strip()).param("n", n).update();
                    return x;
                });
                jdbc.sql("insert into character_specialties(character_id, specialty_id) values (:c,:s) on conflict do nothing")
                        .param("c", cid).param("s", id).update();
            }
        }
    }

    private UUID findOrInsert(String table, UUID ws, String normalized, java.util.function.Supplier<UUID> insert) {
        // table vient d'une liste fermée (ITEM_TYPES) : pas d'injection possible
        return jdbc.sql("select id from " + table + " where workspace_id = :w and normalized_name = :n")
                .param("w", ws).param("n", normalized).query(UUID.class).optional().orElseGet(insert);
    }

    @Transactional
    public void addRescue(UUID ws, UUID rescued, RescueIn r) {
        if (r.rescuerId() == null) throw ApiException.badRequest("rescuerId requis");
        if (r.rescuerId().equals(rescued)) throw ApiException.badRequest("Un personnage ne peut pas se sauver lui-même");
        UUID id = UUID.randomUUID();
        jdbc.sql("insert into rescues(id, workspace_id, rescued_id, rescuer_id, date_id, danger, consequences, validation_status) values (:i,:w,:a,:b,:d,:g,:cq,:s)")
                .param("i", id).param("w", ws).param("a", rescued).param("b", r.rescuerId())
                .param("d", date(ws, r.date())).param("g", r.danger()).param("cq", r.consequences()).param("s", status(r.status())).update();
        setRescueParticipants(ws, id, rescued, r.rescuerId(), r.participantIds());
    }

    /** Autres participants d'un sauvetage (le sauveteur et le sauvé n'en font pas partie). Remplace la liste existante. */
    void setRescueParticipants(UUID ws, UUID rescueId, UUID rescued, UUID rescuer, List<UUID> ids) {
        if (ids == null) return;
        jdbc.sql("delete from rescue_participants where rescue_id = :r").param("r", rescueId).update();
        for (UUID c : new java.util.LinkedHashSet<>(ids)) {
            if (c.equals(rescued) || c.equals(rescuer)) continue;
            if (jdbc.sql("select count(*) from characters where id = :i and workspace_id = :w and deleted_at is null").param("i", c).param("w", ws).query(Long.class).single() == 0)
                throw ApiException.notFound("Participant");
            jdbc.sql("insert into rescue_participants(rescue_id, character_id) values (:r,:c)").param("r", rescueId).param("c", c).update();
        }
    }

    // ---- Lecture et correction des rangs et des relevés

    /** Date narrative reçue en JSON : {year, label?, ordinal?}. */
    @SuppressWarnings("unchecked")
    static D dateFromJson(Object raw) {
        if (!(raw instanceof Map<?, ?> m) || !(m.get("year") instanceof Number y)) throw ApiException.badRequest("Une date doit contenir une année");
        Object label = m.get("label");
        Object ord = m.get("ordinal");
        Object after = m.get("placeAfter");
        Object book = m.get("bookId");
        UUID bookId = null;
        if (book != null && !book.toString().isBlank()) {
            try { bookId = UUID.fromString(book.toString()); } catch (IllegalArgumentException e) { throw ApiException.badRequest("Identifiant de tome invalide"); }
        }
        return new D(y.intValue(), label == null ? null : label.toString(), ord instanceof Number n ? n.intValue() : null,
                after == null ? null : after.toString(), Boolean.TRUE.equals(m.get("atStart")), bookId);
    }

    public List<Map<String, Object>> rankEntries(UUID ws, UUID cid) {
        List<Map<String, Object>> out = new java.util.ArrayList<>();
        for (var r : jdbc.sql("""
                select h.id, r.code, h.validation_status, h.comment, d.year, d.label, d.sort_key, d.book_id
                from character_rank_history h join ranks r on r.id = h.rank_id join narrative_dates d on d.id = h.date_id
                where h.character_id = :c and h.workspace_id = :w order by d.sort_key, r.position
                """).param("c", cid).param("w", ws).query().listOfRows()) {
            Map<String, Object> v = new java.util.LinkedHashMap<>();
            v.put("id", r.get("id"));
            v.put("code", r.get("code"));
            Map<String, Object> dt = new java.util.LinkedHashMap<>();
            dt.put("year", r.get("year"));
            dt.put("label", r.get("label") == null ? "" : r.get("label"));
            dt.put("sortKey", r.get("sort_key"));
            dt.put("bookId", r.get("book_id"));
            v.put("date", dt);
            v.put("validationStatus", r.get("validation_status"));
            v.put("comment", r.get("comment"));
            out.add(v);
        }
        return out;
    }

    /** Corrige une entrée de l'historique de rangs : seuls les champs présents changent ; le commentaire à null est vidé. */
    @Transactional
    public void updateRank(UUID ws, UUID cid, UUID entryId, Map<String, Object> body) {
        var row = jdbc.sql("select rank_id, date_id from character_rank_history where id = :i and character_id = :c and workspace_id = :w")
                .param("i", entryId).param("c", cid).param("w", ws).query().listOfRows();
        if (row.isEmpty()) throw ApiException.notFound("Rang du personnage");
        UUID rankId = (UUID) row.get(0).get("rank_id");
        UUID dateId = (UUID) row.get(0).get("date_id");
        for (String k : body.keySet())
            if (!List.of("code", "date", "status", "comment").contains(k)) throw ApiException.badRequest("Champ non modifiable : " + k);
        UUID book = jdbc.sql("select book_id from narrative_dates where id = :d").param("d", dateId).query(UUID.class).optional().orElse(null);
        if (body.containsKey("date")) {
            D when = dateFromJson(body.get("date"));
            book = when.bookId();
            dateId = date(ws, when);
        }
        if (body.containsKey("code")) {
            String code = body.get("code") == null ? "" : body.get("code").toString().strip();
            if (code.isEmpty()) throw ApiException.badRequest("Code de rang requis");
            rankId = defaults.rankId(ws, book, code);
            if (rankId == null) rankId = defaults.addRank(ws, book, code);
        }
        var clash = jdbc.sql("select count(*) from character_rank_history where character_id = :c and rank_id = :r and date_id = :d and id <> :i")
                .param("c", cid).param("r", rankId).param("d", dateId).param("i", entryId).query(Long.class).single();
        if (clash > 0) throw new ApiException(org.springframework.http.HttpStatus.CONFLICT, "Ce rang existe déjà à cette date");
        jdbc.sql("update character_rank_history set rank_id = :r, date_id = :d where id = :i").param("r", rankId).param("d", dateId).param("i", entryId).update();
        if (body.containsKey("status")) jdbc.sql("update character_rank_history set validation_status = :s where id = :i")
                .param("s", status(body.get("status") == null ? null : body.get("status").toString())).param("i", entryId).update();
        if (body.containsKey("comment")) jdbc.sql("update character_rank_history set comment = :c where id = :i")
                .param("c", body.get("comment") == null || body.get("comment").toString().isBlank() ? null : body.get("comment").toString().strip()).param("i", entryId).update();
    }

    /**
     * Corrige un relevé : seuls les champs présents changent. Dans « values », un nombre remplace la valeur
     * et null la retire (elle redevient inconnue, jamais 0). Les limites du système de statistiques s'appliquent.
     */
    @Transactional
    @SuppressWarnings("unchecked")
    public void updateSnapshot(UUID ws, UUID snapshotId, Map<String, Object> body) {
        var row = jdbc.sql("select stat_system_id from stat_snapshots where id = :i and workspace_id = :w").param("i", snapshotId).param("w", ws)
                .query().listOfRows();
        if (row.isEmpty()) throw ApiException.notFound("Relevé");
        UUID sys = (UUID) row.get(0).get("stat_system_id");
        var known = List.of("date", "ageStated", "values", "rankCode", "state", "role", "comment", "status", "eventName");
        for (String k : body.keySet()) if (!known.contains(k)) throw ApiException.badRequest("Champ non modifiable : " + k);

        D date = null;
        UUID book = jdbc.sql("select d.book_id from stat_snapshots s join narrative_dates d on d.id = s.date_id where s.id = :i").param("i", snapshotId).query(UUID.class).optional().orElse(null);
        if (body.containsKey("date")) {
            date = dateFromJson(body.get("date"));
            // Changer de tome change l'échelle : un relevé garde les indicateurs de son tome d'origine
            if (!java.util.Objects.equals(book, date.bookId()) && !defaults.effective(Defaults.STATS_KIND, ws, null, date.bookId()).equals(sys))
                throw ApiException.badRequest("Ce tome n'utilise pas les mêmes statistiques : recréez le relevé dans ce tome.");
            book = date.bookId();
            jdbc.sql("update stat_snapshots set date_id = :d where id = :i").param("d", date(ws, date)).param("i", snapshotId).update();
        }
        if (body.containsKey("ageStated")) {
            Object a = body.get("ageStated");
            if (a != null && (!(a instanceof Number n) || n.intValue() < 0)) throw ApiException.badRequest("L'âge doit être un entier positif");
            jdbc.sql("update stat_snapshots set age_stated = :a where id = :i").param("a", a == null ? null : ((Number) a).intValue()).param("i", snapshotId).update();
        }
        if (body.containsKey("rankCode")) {
            Object c = body.get("rankCode");
            UUID rank = null;
            if (c != null && !c.toString().isBlank()) {
                rank = defaults.rankId(ws, book, c.toString().strip());
                if (rank == null) rank = defaults.addRank(ws, book, c.toString().strip());
            }
            jdbc.sql("update stat_snapshots set observed_rank_id = :r where id = :i").param("r", rank).param("i", snapshotId).update();
        }
        for (var e : Map.of("state", "physical_state", "role", "role_in_event", "comment", "comment").entrySet()) {
            if (!body.containsKey(e.getKey())) continue;
            Object v = body.get(e.getKey());
            // les noms de colonnes viennent de cette table fixe, jamais de la requête
            jdbc.sql("update stat_snapshots set " + e.getValue() + " = :v where id = :i")
                    .param("v", v == null || v.toString().isBlank() ? null : v.toString().strip()).param("i", snapshotId).update();
        }
        if (body.containsKey("status")) jdbc.sql("update stat_snapshots set validation_status = :s where id = :i")
                .param("s", status(body.get("status") == null ? null : body.get("status").toString())).param("i", snapshotId).update();
        if (body.containsKey("eventName")) {
            Object n = body.get("eventName");
            UUID ev = null;
            if (n != null && !n.toString().isBlank()) {
                D when = date != null ? date : jdbc.sql("select d.year, d.label, d.ordinal, d.book_id from stat_snapshots s join narrative_dates d on d.id = s.date_id where s.id = :i")
                        .param("i", snapshotId).query((rs, i) -> new D(rs.getInt("year"), rs.getString("label"), rs.getInt("ordinal"), null, null, rs.getObject("book_id", UUID.class))).single();
                ev = event(ws, n.toString().strip(), "AUTRE", when, null);
            }
            jdbc.sql("update stat_snapshots set event_id = :e where id = :i").param("e", ev).param("i", snapshotId).update();
        }
        if (body.containsKey("values")) {
            if (!(body.get("values") instanceof Map<?, ?> values)) throw ApiException.badRequest("« values » doit être un objet code → valeur");
            var limits = jdbc.sql("select min_value, max_value from stat_systems where id = :s").param("s", sys).query().singleRow();
            BigDecimal min = (BigDecimal) limits.get("min_value");
            BigDecimal max = (BigDecimal) limits.get("max_value");
            for (var e : ((Map<String, Object>) values).entrySet()) {
                UUID ind = jdbc.sql("select id from stat_indicators where stat_system_id = :s and code = :c").param("s", sys).param("c", e.getKey())
                        .query(UUID.class).optional().orElseThrow(() -> ApiException.badRequest("Indicateur inconnu : " + e.getKey()));
                if (e.getValue() == null) {
                    jdbc.sql("delete from stat_values where snapshot_id = :s and indicator_id = :i").param("s", snapshotId).param("i", ind).update();
                    continue;
                }
                if (!(e.getValue() instanceof Number num)) throw ApiException.badRequest("« " + e.getKey() + " » doit être un nombre");
                BigDecimal v = new BigDecimal(num.toString());
                if (v.compareTo(min) < 0 || (max != null && v.compareTo(max) > 0))
                    throw ApiException.badRequest("Valeur hors des limites du système (" + e.getKey() + " = " + v + ")");
                jdbc.sql("""
                        insert into stat_values(snapshot_id, indicator_id, value) values (:s,:i,:v)
                        on conflict (snapshot_id, indicator_id) do update set value = excluded.value
                        """).param("s", snapshotId).param("i", ind).param("v", v).update();
            }
        }
    }

    // ---- Correction des appartenances et des commandements

    private static String text(Object o) { return o == null || o.toString().isBlank() ? null : o.toString().strip(); }

    private UUID orgFromBody(UUID ws, Map<String, Object> body, String defaultType, boolean required) {
        UUID id = null;
        if (body.get("organizationId") != null) {
            try { id = UUID.fromString(body.get("organizationId").toString()); } catch (IllegalArgumentException e) { throw ApiException.badRequest("« organizationId » invalide"); }
        }
        return resolveOrganization(ws, id, text(body.get("organization")), text(body.get("orgType")) == null ? defaultType : text(body.get("orgType")), required);
    }

    @Transactional
    public void updateMembership(UUID ws, UUID cid, UUID mid, Map<String, Object> body) {
        if (jdbc.sql("select count(*) from organization_memberships where id = :m and character_id = :c and workspace_id = :w")
                .param("m", mid).param("c", cid).param("w", ws).query(Long.class).single() == 0) throw ApiException.notFound("Appartenance");
        for (String k : body.keySet())
            if (!List.of("organizationId", "organization", "orgType", "role", "from", "to", "status", "comment").contains(k)) throw ApiException.badRequest("Champ non modifiable : " + k);
        if (body.containsKey("organizationId") || body.containsKey("organization")) {
            UUID org = orgFromBody(ws, body, "BUNGALOW", true);
            jdbc.sql("update organization_memberships set organization_id = :o where id = :m").param("o", org).param("m", mid).update();
        }
        if (body.containsKey("role")) jdbc.sql("update organization_memberships set role = :v where id = :m").param("v", text(body.get("role"))).param("m", mid).update();
        if (body.containsKey("comment")) jdbc.sql("update organization_memberships set comment = :v where id = :m").param("v", text(body.get("comment"))).param("m", mid).update();
        if (body.containsKey("status")) jdbc.sql("update organization_memberships set validation_status = :v where id = :m").param("v", status(text(body.get("status")))).param("m", mid).update();
        if (body.containsKey("from")) jdbc.sql("update organization_memberships set from_date_id = :v where id = :m").param("v", date(ws, DateJson.parse(body.get("from")))).param("m", mid).update();
        if (body.containsKey("to")) jdbc.sql("update organization_memberships set to_date_id = :v where id = :m").param("v", date(ws, DateJson.parse(body.get("to")))).param("m", mid).update();
    }

    public List<Map<String, Object>> commands(UUID ws, UUID cid) {
        List<Map<String, Object>> out = new java.util.ArrayList<>();
        for (var r : jdbc.sql("""
                select p.id, p.function, p.validation_status, p.comment, o.id as org_id, o.name as organization,
                       f.year as f_year, f.label as f_label, f.sort_key as f_sort_key, f.book_id as f_book_id, t.year as t_year, t.label as t_label, t.sort_key as t_sort_key, t.book_id as t_book_id
                from command_positions p left join organizations o on o.id = p.organization_id
                left join narrative_dates f on f.id = p.from_date_id left join narrative_dates t on t.id = p.to_date_id
                where p.character_id = :c and p.workspace_id = :w order by f.sort_key nulls first, p.function
                """).param("c", cid).param("w", ws).query().listOfRows()) {
            Map<String, Object> v = new java.util.LinkedHashMap<>();
            v.put("id", r.get("id"));
            v.put("function", r.get("function"));
            v.put("organizationId", r.get("org_id"));
            v.put("organization", r.get("organization"));
            v.put("from", DateJson.of(r, "f_"));
            v.put("to", DateJson.of(r, "t_"));
            v.put("validationStatus", r.get("validation_status"));
            v.put("comment", r.get("comment"));
            out.add(v);
        }
        return out;
    }

    @Transactional
    public void updateCommand(UUID ws, UUID cid, UUID id, Map<String, Object> body) {
        if (jdbc.sql("select count(*) from command_positions where id = :m and character_id = :c and workspace_id = :w")
                .param("m", id).param("c", cid).param("w", ws).query(Long.class).single() == 0) throw ApiException.notFound("Commandement");
        for (String k : body.keySet())
            if (!List.of("organizationId", "organization", "orgType", "function", "from", "to", "status", "comment").contains(k)) throw ApiException.badRequest("Champ non modifiable : " + k);
        if (body.containsKey("organizationId") || body.containsKey("organization")) {
            UUID org = orgFromBody(ws, body, "BUNGALOW", false);
            jdbc.sql("update command_positions set organization_id = :o where id = :m").param("o", org).param("m", id).update();
        }
        if (body.containsKey("function")) {
            String f = text(body.get("function"));
            if (f == null) throw ApiException.badRequest("La fonction est obligatoire");
            jdbc.sql("update command_positions set function = :v where id = :m").param("v", f).param("m", id).update();
        }
        if (body.containsKey("comment")) jdbc.sql("update command_positions set comment = :v where id = :m").param("v", text(body.get("comment"))).param("m", id).update();
        if (body.containsKey("status")) jdbc.sql("update command_positions set validation_status = :v where id = :m").param("v", status(text(body.get("status")))).param("m", id).update();
        if (body.containsKey("from")) jdbc.sql("update command_positions set from_date_id = :v where id = :m").param("v", date(ws, DateJson.parse(body.get("from")))).param("m", id).update();
        if (body.containsKey("to")) jdbc.sql("update command_positions set to_date_id = :v where id = :m").param("v", date(ws, DateJson.parse(body.get("to")))).param("m", id).update();
    }
}
