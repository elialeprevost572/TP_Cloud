package lum.analysis;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lum.common.ApiException;
import lum.common.Outbox;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AnalysisService {
    private static final Logger log = LoggerFactory.getLogger(AnalysisService.class);

    public record IncomingBlock(UUID id, int position, String text) {}

    private final JdbcClient jdbc;
    private final Outbox outbox;
    private final Timer timer;
    private final MeterRegistry registry;

    public AnalysisService(JdbcClient jdbc, Outbox outbox, MeterRegistry registry) {
        this.jdbc = jdbc;
        this.outbox = outbox;
        this.registry = registry;
        this.timer = Timer.builder("lum_analysis_duration").description("Durée d'analyse d'une version de chapitre").register(registry);
    }

    /** Enregistre une nouvelle version reçue de catalog (idempotent). */
    @Transactional
    public void storeVersion(UUID ws, UUID chapterId, UUID versionId, UUID bookId, UUID seriesId, String title, List<IncomingBlock> blocks) {
        int n = jdbc.sql("""
                insert into chapter_versions(version_id, chapter_id, workspace_id, book_id, series_id, title) values (:v,:c,:w,:b,:s,:t)
                on conflict do nothing
                """).param("v", versionId).param("c", chapterId).param("w", ws).param("b", bookId).param("s", seriesId).param("t", title).update();
        if (n == 0) return;
        for (var b : blocks) {
            jdbc.sql("insert into chapter_blocks(block_id, version_id, position, text, text_hash) values (:i,:v,:p,:t,:h)")
                    .param("i", b.id()).param("v", versionId).param("p", b.position()).param("t", b.text()).param("h", sha256(b.text())).update();
        }
    }

    /** Version la plus récente reçue pour un chapitre. */
    public UUID currentVersion(UUID ws, UUID chapterId) {
        return jdbc.sql("select version_id from chapter_versions where chapter_id = :c and workspace_id = :w order by received_at desc limit 1")
                .param("c", chapterId).param("w", ws).query(UUID.class).optional()
                .orElseThrow(() -> ApiException.notFound("Chapitre (aucune version reçue par l'analyse)"));
    }

    public UUID latestRun(UUID ws, UUID chapterId) {
        UUID v = currentVersion(ws, chapterId);
        return jdbc.sql("select id from analysis_runs where version_id = :v order by started_at desc limit 1")
                .param("v", v).query(UUID.class).optional().orElse(null);
    }

    record Prior(UUID characterId, String status, String blockHash, int start, int end, String quote, String prefix,
                 String suffix, String origin, UUID blockId) {}

    /**
     * Analyse une version. Les décisions déjà prises sur le même chapitre sont reprises :
     * même bloc (empreinte identique) et mêmes positions → décision reportée ;
     * même citation et même contexte dans un bloc modifié → À REVOIR avec le personnage proposé.
     */
    @Transactional
    public UUID analyze(UUID ws, UUID chapterId, UUID versionId) {
        return timer.record(() -> doAnalyze(ws, chapterId, versionId));
    }

    private UUID doAnalyze(UUID ws, UUID chapterId, UUID versionId) {
        var blocks = jdbc.sql("select block_id, text, text_hash from chapter_blocks where version_id = :v order by position")
                .param("v", versionId).query().listOfRows();
        List<Detector.Block> db = blocks.stream().map(r -> new Detector.Block((UUID) r.get("block_id"), (String) r.get("text"))).toList();
        Map<UUID, String> hashByBlock = new HashMap<>();
        for (var r : blocks) hashByBlock.put((UUID) r.get("block_id"), (String) r.get("text_hash"));
        List<Detector.Entry> entries = jdbc.sql("select character_id, normalized_value, category from dictionary_entries where workspace_id = :w")
                .param("w", ws).query(Detector.Entry.class).list();

        // Décisions de la dernière analyse du chapitre (toutes versions confondues)
        UUID priorRun = jdbc.sql("select id from analysis_runs where chapter_id = :c and workspace_id = :w order by started_at desc limit 1")
                .param("c", chapterId).param("w", ws).query(UUID.class).optional().orElse(null);
        List<Prior> priors = priorRun == null ? List.of() : jdbc.sql("""
                select resolved_character_id as character_id, status, block_hash, start_offset as start, end_offset as "end",
                       quote, prefix, suffix, origin, block_id
                from detection_candidates where run_id = :r and status in ('CONFIRME','REJETE')
                """).param("r", priorRun).query(Prior.class).list();

        UUID run = UUID.randomUUID();
        jdbc.sql("insert into analysis_runs(id, workspace_id, chapter_id, version_id) values (:i,:w,:c,:v)")
                .param("i", run).param("w", ws).param("c", chapterId).param("v", versionId).update();

        var found = Detector.detect(db, entries, null);
        int ambiguous = 0;
        List<Prior> usedPriors = new java.util.ArrayList<>();
        for (var c : found) {
            String hash = hashByBlock.get(c.blockId());
            String status = c.status();
            UUID resolved = null;
            UUID suggested = c.suggested();
            String origin = "REGLES";
            Prior exact = priors.stream().filter(p -> p.blockHash().equals(hash) && p.start() == c.start() && p.end() == c.end()).findFirst().orElse(null);
            if (exact != null) {
                status = exact.status();
                resolved = exact.characterId();
                usedPriors.add(exact);
            } else {
                Prior fuzzy = priors.stream().filter(p -> "CONFIRME".equals(p.status()) && p.quote().equals(c.quote())
                        && tail(p.prefix()).equals(tail(c.prefix())) && head(p.suffix()).equals(head(c.suffix()))).findFirst().orElse(null);
                if (fuzzy != null) {
                    status = "A_REVOIR";
                    suggested = fuzzy.characterId();
                    origin = "REANCRAGE";
                    usedPriors.add(fuzzy);
                }
            }
            if ("AMBIGU".equals(status) || "A_REVOIR".equals(status)) ambiguous++;
            UUID cid = insertCandidate(run, ws, chapterId, versionId, c.blockId(), hash, c.start(), c.end(), c.quote(), c.prefix(),
                    c.suffix(), c.matchedAlias(), c.confidence(), status, suggested, resolved, origin);
            for (var o : c.options()) {
                jdbc.sql("insert into candidate_options(candidate_id, character_id, score) values (:c,:p,:s)")
                        .param("c", cid).param("p", o.characterId()).param("s", BigDecimal.valueOf(o.score())).update();
            }
            if ("CONFIRME".equals(status)) insertMention(cid, ws, chapterId, versionId, c.blockId(), c.start(), c.end(), c.quote(), resolved);
        }
        // Annotations manuelles précédentes non retrouvées par les règles : réancrage par citation et contexte
        for (Prior p : priors) {
            if (usedPriors.contains(p) || !"CONFIRME".equals(p.status()) || !"MANUEL".equals(p.origin())) continue;
            for (var r : blocks) {
                String text = (String) r.get("text");
                String h = (String) r.get("text_hash");
                int i = h.equals(p.blockHash()) ? p.start() : text.indexOf(p.prefix().isEmpty() ? p.quote() : tail(p.prefix()) + p.quote());
                if (i < 0) continue;
                int start = h.equals(p.blockHash()) ? p.start() : i + (p.prefix().isEmpty() ? 0 : tail(p.prefix()).length());
                int end = start + p.quote().length();
                if (end > text.length() || !text.substring(start, end).equals(p.quote())) continue;
                boolean same = h.equals(p.blockHash());
                UUID cid = insertCandidate(run, ws, chapterId, versionId, (UUID) r.get("block_id"), h, start, end, p.quote(),
                        text.substring(Math.max(0, start - Detector.CONTEXT), start), text.substring(end, Math.min(text.length(), end + Detector.CONTEXT)),
                        p.quote(), same ? 1.0 : 0.6, same ? "CONFIRME" : "A_REVOIR", p.characterId(), same ? p.characterId() : null, same ? "MANUEL" : "REANCRAGE");
                if (same) insertMention(cid, ws, chapterId, versionId, (UUID) r.get("block_id"), start, end, p.quote(), p.characterId());
                else ambiguous++;
                break;
            }
        }

        int total = jdbc.sql("select count(*) from detection_candidates where run_id = :r").param("r", run).query(Integer.class).single();
        jdbc.sql("update analysis_runs set finished_at = now(), candidates_count = :c, ambiguous_count = :a where id = :r")
                .param("c", total).param("a", ambiguous).param("r", run).update();
        var meta = jdbc.sql("select book_id, series_id from chapter_versions where version_id = :v").param("v", versionId).query().singleRow();
        outbox.add("MentionsDetected", ws, Map.of("chapterId", chapterId, "versionId", versionId, "runId", run,
                "candidatesCount", total, "ambiguousCount", ambiguous));
        // Les mentions reprises automatiquement sont republiées vers le registre des apparitions.
        for (UUID character : jdbc.sql("select distinct character_id from mention_occurrences where version_id = :v").param("v", versionId).query(UUID.class).list()) {
            publishCount(ws, chapterId, versionId, character, meta);
        }
        registry.counter("lum_candidates_total").increment(total);
        registry.counter("lum_candidates_ambiguous_total").increment(ambiguous);
        log.info("Analyse terminée chapterId={} versionId={} candidats={} ambigus={}", chapterId, versionId, total, ambiguous);
        return run;
    }

    UUID insertCandidate(UUID run, UUID ws, UUID chapterId, UUID versionId, UUID blockId, String hash, int start, int end,
                         String quote, String prefix, String suffix, String alias, double confidence, String status,
                         UUID suggested, UUID resolved, String origin) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                insert into detection_candidates(id, run_id, workspace_id, chapter_id, version_id, block_id, block_hash, start_offset,
                  end_offset, quote, prefix, suffix, matched_alias, confidence, status, suggested_character_id, resolved_character_id, origin)
                values (:i,:r,:w,:c,:v,:b,:h,:s,:e,:q,:p,:sf,:a,:cf,:st,:sg,:rs,:o)
                """).param("i", id).param("r", run).param("w", ws).param("c", chapterId).param("v", versionId).param("b", blockId)
                .param("h", hash).param("s", start).param("e", end).param("q", quote).param("p", prefix).param("sf", suffix)
                .param("a", alias).param("cf", BigDecimal.valueOf(confidence)).param("st", status).param("sg", suggested)
                .param("rs", resolved).param("o", origin).update();
        return id;
    }

    void insertMention(UUID candidate, UUID ws, UUID chapterId, UUID versionId, UUID blockId, int start, int end, String quote, UUID character) {
        jdbc.sql("""
                insert into mention_occurrences(id, candidate_id, workspace_id, chapter_id, version_id, block_id, start_offset, end_offset, quote, character_id)
                values (:i,:c,:w,:ch,:v,:b,:s,:e,:q,:p) on conflict (candidate_id) do update set character_id = excluded.character_id
                """).param("i", UUID.randomUUID()).param("c", candidate).param("w", ws).param("ch", chapterId).param("v", versionId)
                .param("b", blockId).param("s", start).param("e", end).param("q", quote).param("p", character).update();
    }

    /** Publie le nombre d'occurrences confirmées d'un personnage dans la version courante du chapitre. */
    void publishCount(UUID ws, UUID chapterId, UUID versionId, UUID character, Map<String, Object> meta) {
        int count = jdbc.sql("select count(*) from mention_occurrences where version_id = :v and character_id = :c")
                .param("v", versionId).param("c", character).query(Integer.class).single();
        outbox.add("MentionConfirmed", ws, Map.of("chapterId", chapterId, "versionId", versionId, "characterId", character,
                "bookId", meta.get("book_id") == null ? "" : meta.get("book_id").toString(),
                "seriesId", meta.get("series_id") == null ? "" : meta.get("series_id").toString(), "mentionCount", count));
    }

    static String tail(String s) { return s.length() <= 15 ? s : s.substring(s.length() - 15); }
    static String head(String s) { return s.length() <= 15 ? s : s.substring(0, 15); }

    static String sha256(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
