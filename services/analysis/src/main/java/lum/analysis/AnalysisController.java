package lum.analysis;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lum.common.ApiException;
import lum.common.WorkspaceContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;

@RestController
@RequestMapping("/api/analysis")
public class AnalysisController {

    record ConfirmBody(UUID characterId) {}
    record ManualBody(UUID blockId, int start, int end, UUID characterId) {}

    private final JdbcClient jdbc;
    private final AnalysisService analysis;
    private final DictionaryStore dictionary;
    private final ObjectMapper mapper;
    private final RestClient characters;

    public AnalysisController(JdbcClient jdbc, AnalysisService analysis, DictionaryStore dictionary, ObjectMapper mapper,
                              @Value("${lum.characters-url}") String charactersUrl) {
        this.jdbc = jdbc;
        this.analysis = analysis;
        this.dictionary = dictionary;
        this.mapper = mapper;
        var f = new SimpleClientHttpRequestFactory();
        f.setConnectTimeout(Duration.ofSeconds(2));
        f.setReadTimeout(Duration.ofSeconds(5));
        this.characters = RestClient.builder().baseUrl(charactersUrl).requestFactory(f).build();
    }

    /** Statut d'analyse et suggestions de la dernière analyse de la version courante. */
    @GetMapping("/chapters/{chapterId}/candidates")
    public Map<String, Object> candidates(@PathVariable UUID chapterId) {
        UUID w = WorkspaceContext.require().workspaceId();
        Map<String, Object> out = new LinkedHashMap<>();
        var versions = jdbc.sql("select version_id from chapter_versions where chapter_id = :c and workspace_id = :w order by received_at desc limit 1")
                .param("c", chapterId).param("w", w).query(UUID.class).list();
        if (versions.isEmpty()) {
            out.put("status", "EN_ATTENTE");
            out.put("candidates", List.of());
            return out;
        }
        UUID run = analysis.latestRun(w, chapterId);
        out.put("versionId", versions.get(0));
        out.put("runId", run);
        out.put("status", run == null ? "EN_ATTENTE" : "TERMINEE");
        if (run == null) {
            out.put("candidates", List.of());
            return out;
        }
        var rows = jdbc.sql("""
                select c.id, c.block_id, c.start_offset, c.end_offset, c.quote, c.prefix, c.suffix, c.matched_alias, c.confidence, c.status,
                       c.suggested_character_id, c.resolved_character_id, c.origin
                from detection_candidates c join chapter_blocks b on b.block_id = c.block_id
                where c.run_id = :r order by b.position, c.start_offset
                """).param("r", run).query().listOfRows();
        var names = jdbc.sql("select distinct character_id, display_name from dictionary_entries where workspace_id = :w").param("w", w).query().listOfRows();
        Map<Object, Object> nameById = new LinkedHashMap<>();
        for (var n : names) nameById.put(n.get("character_id"), n.get("display_name"));
        List<Map<String, Object>> list = new ArrayList<>();
        for (var r : rows) {
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("id", r.get("id"));
            v.put("blockId", r.get("block_id"));
            v.put("start", r.get("start_offset"));
            v.put("end", r.get("end_offset"));
            v.put("quote", r.get("quote"));
            v.put("prefix", r.get("prefix"));
            v.put("suffix", r.get("suffix"));
            v.put("matchedAlias", r.get("matched_alias"));
            v.put("confidence", r.get("confidence"));
            v.put("status", r.get("status"));
            v.put("origin", r.get("origin"));
            v.put("suggestedCharacterId", r.get("suggested_character_id"));
            v.put("resolvedCharacterId", r.get("resolved_character_id"));
            List<Map<String, Object>> opts = new ArrayList<>();
            for (var o : jdbc.sql("select character_id, score from candidate_options where candidate_id = :c order by score desc").param("c", r.get("id")).query().listOfRows()) {
                opts.add(Map.of("characterId", o.get("character_id"), "score", o.get("score"),
                        "displayName", String.valueOf(nameById.getOrDefault(o.get("character_id"), "?"))));
            }
            v.put("options", opts);
            list.add(v);
        }
        out.put("candidates", list);
        return out;
    }

    private Map<String, Object> candidate(UUID w, UUID id) {
        var rows = jdbc.sql("select * from detection_candidates where id = :i and workspace_id = :w").param("i", id).param("w", w).query().listOfRows();
        if (rows.isEmpty()) throw ApiException.notFound("Suggestion");
        var c = rows.get(0);
        UUID latest = analysis.latestRun(w, (UUID) c.get("chapter_id"));
        if (!c.get("run_id").equals(latest)) throw new ApiException(HttpStatus.CONFLICT, "Cette suggestion appartient à une analyse dépassée");
        return c;
    }

    private Map<String, Object> meta(UUID versionId) {
        return jdbc.sql("select book_id, series_id from chapter_versions where version_id = :v").param("v", versionId).query().singleRow();
    }

    /** Confirme une occurrence. Pour une occurrence ambiguë, characterId est obligatoire : rien n'est attribué d'office. */
    @PostMapping("/candidates/{id}/confirm")
    @Transactional
    public Map<String, Object> confirm(@PathVariable UUID id, @RequestBody(required = false) ConfirmBody b, @AuthenticationPrincipal Jwt jwt) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        var c = candidate(w, id);
        UUID character = b != null && b.characterId() != null ? b.characterId() : (UUID) c.get("suggested_character_id");
        if (character == null || (!"SUGGERE".equals(c.get("status")) && (b == null || b.characterId() == null)))
            throw ApiException.badRequest("Occurrence ambiguë : préciser characterId");
        if (jdbc.sql("select count(*) from dictionary_entries where character_id = :c and workspace_id = :w").param("c", character).param("w", w).query(Long.class).single() == 0)
            throw ApiException.badRequest("Personnage inconnu");
        UUID previous = (UUID) c.get("resolved_character_id");
        jdbc.sql("update detection_candidates set status = 'CONFIRME', resolved_character_id = :p, decided_by = :u, decided_at = now() where id = :i")
                .param("p", character).param("u", UUID.fromString(jwt.getSubject())).param("i", id).update();
        UUID ch = (UUID) c.get("chapter_id");
        UUID v = (UUID) c.get("version_id");
        analysis.insertMention(id, w, ch, v, (UUID) c.get("block_id"), (Integer) c.get("start_offset"), (Integer) c.get("end_offset"), (String) c.get("quote"), character);
        var m = meta(v);
        analysis.publishCount(w, ch, v, character, m);
        if (previous != null && !previous.equals(character)) analysis.publishCount(w, ch, v, previous, m);
        return Map.of("id", id, "status", "CONFIRME", "characterId", character);
    }

    @PostMapping("/candidates/{id}/reject")
    @Transactional
    public Map<String, Object> reject(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        var c = candidate(w, id);
        UUID previous = (UUID) c.get("resolved_character_id");
        jdbc.sql("update detection_candidates set status = 'REJETE', resolved_character_id = null, decided_by = :u, decided_at = now() where id = :i")
                .param("u", UUID.fromString(jwt.getSubject())).param("i", id).update();
        jdbc.sql("delete from mention_occurrences where candidate_id = :i").param("i", id).update();
        if (previous != null) analysis.publishCount(w, (UUID) c.get("chapter_id"), (UUID) c.get("version_id"), previous, meta((UUID) c.get("version_id")));
        return Map.of("id", id, "status", "REJETE");
    }

    /** Confirme en une fois toutes les suggestions non ambiguës. */
    @PostMapping("/chapters/{chapterId}/confirm-unambiguous")
    @Transactional
    public Map<String, Object> confirmUnambiguous(@PathVariable UUID chapterId, @AuthenticationPrincipal Jwt jwt) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        UUID run = analysis.latestRun(w, chapterId);
        if (run == null) throw new ApiException(HttpStatus.CONFLICT, "Analyse en attente");
        var ids = jdbc.sql("select id from detection_candidates where run_id = :r and status = 'SUGGERE'").param("r", run).query(UUID.class).list();
        for (UUID id : ids) confirm(id, null, jwt);
        return Map.of("confirmed", ids.size());
    }

    /** Annotation manuelle : surnom, périphrase (« le fils d'Hermès »), nom non détecté. */
    @PostMapping("/chapters/{chapterId}/mentions")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String, Object> manual(@PathVariable UUID chapterId, @RequestBody ManualBody b, @AuthenticationPrincipal Jwt jwt) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        UUID run = analysis.latestRun(w, chapterId);
        if (run == null) throw new ApiException(HttpStatus.CONFLICT, "Analyse en attente");
        UUID v = analysis.currentVersion(w, chapterId);
        var blk = jdbc.sql("select text, text_hash from chapter_blocks where block_id = :b and version_id = :v").param("b", b.blockId()).param("v", v).query().listOfRows();
        if (blk.isEmpty()) throw ApiException.notFound("Bloc");
        String text = (String) blk.get(0).get("text");
        if (b.start() < 0 || b.end() > text.length() || b.start() >= b.end()) throw ApiException.badRequest("Positions invalides");
        if (b.characterId() == null) throw ApiException.badRequest("characterId requis");
        String quote = text.substring(b.start(), b.end());
        UUID id = analysis.insertCandidate(run, w, chapterId, v, b.blockId(), (String) blk.get(0).get("text_hash"), b.start(), b.end(), quote,
                text.substring(Math.max(0, b.start() - Detector.CONTEXT), b.start()), text.substring(b.end(), Math.min(text.length(), b.end() + Detector.CONTEXT)),
                quote, 1.0, "CONFIRME", b.characterId(), b.characterId(), "MANUEL");
        jdbc.sql("update detection_candidates set decided_by = :u, decided_at = now() where id = :i").param("u", UUID.fromString(jwt.getSubject())).param("i", id).update();
        analysis.insertMention(id, w, chapterId, v, b.blockId(), b.start(), b.end(), quote, b.characterId());
        analysis.publishCount(w, chapterId, v, b.characterId(), meta(v));
        return Map.of("id", id, "quote", quote);
    }

    /** Occurrences confirmées, groupées par personnage (liste des personnages du chapitre). */
    @GetMapping("/chapters/{chapterId}/mentions")
    public List<Map<String, Object>> mentions(@PathVariable UUID chapterId) {
        UUID w = WorkspaceContext.require().workspaceId();
        UUID v = analysis.currentVersion(w, chapterId);
        return jdbc.sql("""
                select m.character_id, (select max(display_name) from dictionary_entries d where d.character_id = m.character_id) as display_name,
                       count(*) as mention_count
                from mention_occurrences m where m.version_id = :v group by m.character_id order by mention_count desc
                """).param("v", v).query().listOfRows();
    }

    /** Relance l'analyse de la version courante (après un changement d'alias, par exemple). */
    @PostMapping("/chapters/{chapterId}/analyze")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Transactional
    public Map<String, Object> reanalyze(@PathVariable UUID chapterId) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        UUID v = analysis.currentVersion(w, chapterId);
        return Map.of("runId", analysis.analyze(w, chapterId, v));
    }

    /**
     * Reconstruit la copie locale du dictionnaire depuis characters (reprise après incident).
     * Appel synchrone avec délai court ; en cas d'échec, la copie locale existante est conservée.
     */
    @PostMapping("/dictionary/sync")
    @Transactional
    public Map<String, Object> sync(@AuthenticationPrincipal Jwt jwt) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        String body;
        try {
            body = characters.get().uri("/api/characters/dictionary")
                    .header("Authorization", "Bearer " + jwt.getTokenValue()).header("X-Workspace-Id", w.toString())
                    .retrieve().body(String.class);
        } catch (Exception e) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Service characters indisponible : dictionnaire local conservé");
        }
        int n = 0;
        try {
            for (var s : mapper.readTree(body)) {
                dictionary.apply(w, s);
                n++;
            }
        } catch (Exception e) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "Réponse invalide de characters");
        }
        return Map.of("characters", n);
    }
}
