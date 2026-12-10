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
        return d == null ? null : dates.findOrCreate(ws, d.year(), d.label(), d.ordinal());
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
        UUID rankId = defaults.rankId(ws, r.code().strip());
        if (rankId == null) rankId = defaults.addRank(ws, r.code().strip());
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
        UUID sys = defaults.statSystem(ws);
        var limits = jdbc.sql("select min_value, max_value from stat_systems where id = :s").param("s", sys).query().singleRow();
        BigDecimal min = (BigDecimal) limits.get("min_value");
        BigDecimal max = (BigDecimal) limits.get("max_value");
        UUID snap = UUID.randomUUID();
        UUID rank = null;
        if (s.rankCode() != null && !s.rankCode().isBlank()) {
            rank = defaults.rankId(ws, s.rankCode().strip());
            if (rank == null) rank = defaults.addRank(ws, s.rankCode().strip());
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

    @Transactional
    public void addMembership(UUID ws, UUID cid, MembershipIn m) {
        String kind = m.relationKind() == null ? "AFFILIATION" : m.relationKind();
        if (!kind.equals("AFFILIATION") && !kind.equals("PARENT")) throw ApiException.badRequest("relationKind invalide");
        String type = m.orgType() != null ? m.orgType() : (kind.equals("PARENT") ? "DIVINITE" : "BUNGALOW");
        UUID org = organization(ws, m.organization(), type);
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
        UUID org = c.organization() == null || c.organization().isBlank() ? null : organization(ws, c.organization(), "BUNGALOW");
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
        var existing = jdbc.sql("select id from events where workspace_id = :w and name = :n and date_id is not distinct from :d")
                .param("w", ws).param("n", name).param("d", dateId).query(UUID.class).optional();
        if (existing.isPresent()) return existing.get();
        UUID id = UUID.randomUUID();
        jdbc.sql("insert into events(id, workspace_id, name, description, category, date_id) values (:i,:w,:n,:de,:c,:d)")
                .param("i", id).param("w", ws).param("n", name).param("de", description).param("c", category).param("d", dateId).update();
        return id;
    }

    /** Décès, défection, départ, retour : événement daté auquel le personnage participe. */
    @Transactional
    public void addCharacterEvent(UUID ws, UUID cid, EventIn e, String displayName) {
        String kind = e.kind() == null ? "AUTRE" : e.kind();
        if (!List.of("DECES", "DEFECTION", "DEPART", "RETOUR", "AUTRE").contains(kind))
            throw ApiException.badRequest("Catégorie d'événement invalide : " + kind);
        String label = switch (kind) {
            case "DECES" -> "Décès";
            case "DEFECTION" -> "Défection";
            case "DEPART" -> "Départ";
            case "RETOUR" -> "Retour";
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
        jdbc.sql("insert into rescues(id, workspace_id, rescued_id, rescuer_id, date_id, danger, validation_status) values (:i,:w,:a,:b,:d,:g,:s)")
                .param("i", UUID.randomUUID()).param("w", ws).param("a", rescued).param("b", r.rescuerId())
                .param("d", date(ws, r.date())).param("g", r.danger()).param("s", status(r.status())).update();
    }
}
