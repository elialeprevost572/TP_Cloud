package lum.common.testing;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * Base des tests d'API d'un service : application complète sur un port aléatoire, vrai PostgreSQL (Testcontainers,
 * un seul conteneur pour toute la série de tests), RabbitMQ désactivé. Les jetons viennent de {@link TestTokens}.
 * Chaque service déclare un @DynamicPropertySource qui appelle {@link #configure}.
 */
@RequiresDocker
@Import(TestTokens.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public abstract class ApiTestBase {

    private static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** À appeler depuis le @DynamicPropertySource du service testé. */
    public static void configure(DynamicPropertyRegistry r, String schema) {
        synchronized (PG) {
            if (!PG.isRunning()) PG.start();
        }
        r.add("spring.datasource.url", () -> PG.getJdbcUrl() + "&currentSchema=" + schema);
        r.add("spring.datasource.username", PG::getUsername);
        r.add("spring.datasource.password", PG::getPassword);
        r.add("spring.rabbitmq.listener.simple.auto-startup", () -> "false");
        r.add("lum.outbox.delay-ms", () -> "3600000"); // aucune publication pendant les tests
    }

    @LocalServerPort protected int port;
    @Autowired protected JdbcClient jdbc;

    /** Segment d'URL du service testé : « catalog », « characters »… */
    protected abstract String service();

    private final org.springframework.web.client.RestClient http =
            org.springframework.web.client.RestClient.builder().requestFactory(new JdkClientHttpRequestFactory()).build();

    /** Un utilisateur et son espace de travail. */
    public record Account(UUID userId, UUID workspaceId) {}

    /** Réponse HTTP : objet JSON, liste JSON, ou texte brut (export Markdown). */
    public record Reply(int status, Map<String, Object> map, List<Map<String, Object>> list, String text) {
        public Object get(String key) { return map == null ? null : map.get(key); }
        public UUID id() { return UUID.fromString((String) map.get("id")); }
    }

    public String token(UUID userId, UUID workspaceId, String role) { return TestTokens.mint(userId, workspaceId, role); }

    @SuppressWarnings("unchecked")
    public Reply call(HttpMethod method, String path, String token, UUID workspace, Object body) {
        var req = http.method(method).uri("http://localhost:" + port + "/api/" + service() + path).headers(h -> {
            if (token != null) h.setBearerAuth(token);
            if (workspace != null) h.set("X-Workspace-Id", workspace.toString());
            h.setContentType(MediaType.APPLICATION_JSON);
        });
        if (body != null) req = req.body(body);
        ResponseEntity<String> res = req.retrieve().onStatus(s -> true, (rq, rs) -> { }).toEntity(String.class);
        String text = res.getBody();
        int status = res.getStatusCode().value();
        if (text == null || text.isBlank()) return new Reply(status, null, null, null);
        try {
            Object parsed = MAPPER.readValue(text, Object.class);
            if (parsed instanceof Map<?, ?> m) return new Reply(status, (Map<String, Object>) m, null, text);
            if (parsed instanceof List<?> l) return new Reply(status, null, (List<Map<String, Object>>) l, text);
        } catch (Exception e) {
            // pas du JSON (Markdown, texte) : on garde le texte brut
        }
        return new Reply(status, null, null, text);
    }

    // Raccourcis pour le propriétaire d'un espace
    protected Reply get(Account a, String path) { return call(HttpMethod.GET, path, token(a.userId(), a.workspaceId(), "OWNER"), a.workspaceId(), null); }
    protected Reply post(Account a, String path, Object body) { return call(HttpMethod.POST, path, token(a.userId(), a.workspaceId(), "OWNER"), a.workspaceId(), body); }
    protected Reply patch(Account a, String path, Object body) { return call(HttpMethod.PATCH, path, token(a.userId(), a.workspaceId(), "OWNER"), a.workspaceId(), body); }
    protected Reply put(Account a, String path, Object body) { return call(HttpMethod.PUT, path, token(a.userId(), a.workspaceId(), "OWNER"), a.workspaceId(), body); }
    protected Reply delete(Account a, String path) { return call(HttpMethod.DELETE, path, token(a.userId(), a.workspaceId(), "OWNER"), a.workspaceId(), null); }

    /** Même requête avec le rôle donné (READER, AUTHOR) dans l'espace de {@code owner}. */
    protected Reply as(String role, Account owner, HttpMethod method, String path, Object body) {
        return call(method, path, token(UUID.randomUUID(), owner.workspaceId(), role), owner.workspaceId(), body);
    }

}
