package lum.catalog;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import lum.common.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/catalog")
public class AuthController {

    record RegisterRequest(@NotBlank @Email String email, @NotBlank @Size(min = 8, max = 200) String password,
                           @NotBlank @Size(max = 100) String displayName, Boolean demo) {}
    record LoginRequest(@NotBlank String email, @NotBlank String password) {}
    record RefreshRequest(@NotBlank String refreshToken) {}
    record Tokens(String accessToken, String refreshToken, long expiresInSeconds) {}
    record WorkspaceView(UUID id, String name, String role, boolean demo) {}
    record Me(UUID id, String email, String displayName, List<WorkspaceView> workspaces) {}

    private final JdbcClient jdbc;
    private final PasswordEncoder encoder;
    private final JwtEncoder jwtEncoder;
    private final JwtDecoder jwtDecoder;
    private final RSAKey rsaKey;
    private final long accessMinutes;
    private final long refreshDays;
    // Limitation des tentatives : 5 échecs par e-mail → blocage 60 s
    private final Map<String, int[]> failures = new ConcurrentHashMap<>();
    private final Map<String, Instant> blockedUntil = new ConcurrentHashMap<>();

    public AuthController(JdbcClient jdbc, PasswordEncoder encoder, JwtEncoder jwtEncoder, JwtDecoder jwtDecoder,
                          RSAKey rsaKey, @Value("${lum.jwt.access-minutes}") long accessMinutes,
                          @Value("${lum.jwt.refresh-days}") long refreshDays) {
        this.jdbc = jdbc;
        this.encoder = encoder;
        this.jwtEncoder = jwtEncoder;
        this.jwtDecoder = jwtDecoder;
        this.rsaKey = rsaKey;
        this.accessMinutes = accessMinutes;
        this.refreshDays = refreshDays;
    }

    @GetMapping(value = "/.well-known/jwks.json", produces = "application/json")
    public String jwks() {
        return new JWKSet(rsaKey.toPublicJWK()).toString();
    }

    @PostMapping("/auth/register")
    @Transactional
    public Tokens register(@Valid @RequestBody RegisterRequest r) {
        String email = r.email().trim().toLowerCase();
        if (jdbc.sql("select count(*) from users where email = :e").param("e", email).query(Long.class).single() > 0)
            throw new ApiException(HttpStatus.CONFLICT, "Cet e-mail est déjà utilisé");
        UUID uid = UUID.randomUUID();
        UUID wid = UUID.randomUUID();
        jdbc.sql("insert into users(id, email, password_hash, display_name) values (:i,:e,:p,:d)")
                .param("i", uid).param("e", email).param("p", encoder.encode(r.password())).param("d", r.displayName()).update();
        jdbc.sql("insert into workspaces(id, name, is_demo) values (:i,:n,:d)")
                .param("i", wid).param("n", "Espace de " + r.displayName()).param("d", Boolean.TRUE.equals(r.demo())).update();
        jdbc.sql("insert into workspace_members(workspace_id, user_id, role) values (:w,:u,'OWNER')")
                .param("w", wid).param("u", uid).update();
        return issue(uid);
    }

    @PostMapping("/auth/login")
    public Tokens login(@Valid @RequestBody LoginRequest r, HttpServletRequest http) {
        String email = r.email().trim().toLowerCase();
        Instant until = blockedUntil.get(email);
        if (until != null && until.isAfter(Instant.now()))
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Trop de tentatives, réessayez dans une minute");
        var row = jdbc.sql("select id, password_hash from users where email = :e").param("e", email).query().listOfRows();
        boolean ok = !row.isEmpty() && encoder.matches(r.password(), (String) row.get(0).get("password_hash"));
        if (!ok) {
            int[] n = failures.computeIfAbsent(email, k -> new int[1]);
            if (++n[0] >= 5) {
                blockedUntil.put(email, Instant.now().plus(Duration.ofSeconds(60)));
                n[0] = 0;
            }
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Identifiants invalides");
        }
        failures.remove(email);
        return issue((UUID) row.get(0).get("id"));
    }

    @PostMapping("/auth/refresh")
    public Tokens refresh(@Valid @RequestBody RefreshRequest r) {
        try {
            Jwt jwt = jwtDecoder.decode(r.refreshToken());
            if (!"refresh".equals(jwt.getClaimAsString("typ"))) throw new IllegalArgumentException();
            return issue(UUID.fromString(jwt.getSubject()));
        } catch (Exception e) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Jeton de rafraîchissement invalide");
        }
    }

    @GetMapping("/auth/me")
    public Me me(@AuthenticationPrincipal Jwt jwt) {
        UUID uid = UUID.fromString(jwt.getSubject());
        var u = jdbc.sql("select email, display_name from users where id = :i").param("i", uid).query().singleRow();
        return new Me(uid, (String) u.get("email"), (String) u.get("display_name"), workspaces(uid));
    }

    private List<WorkspaceView> workspaces(UUID uid) {
        return jdbc.sql("""
                select w.id, w.name, m.role, w.is_demo as demo from workspace_members m
                join workspaces w on w.id = m.workspace_id
                where m.user_id = :u and w.deleted_at is null order by w.name
                """).param("u", uid).query(WorkspaceView.class).list();
    }

    private Tokens issue(UUID uid) {
        List<String> claims = workspaces(uid).stream().map(w -> w.id() + ":" + w.role()).toList();
        Instant now = Instant.now();
        var header = JwsHeader.with(SignatureAlgorithm.RS256).build();
        String access = jwtEncoder.encode(JwtEncoderParameters.from(header, JwtClaimsSet.builder()
                .subject(uid.toString()).issuedAt(now).expiresAt(now.plus(Duration.ofMinutes(accessMinutes)))
                .claim("workspaces", claims).claim("typ", "access").build())).getTokenValue();
        String refresh = jwtEncoder.encode(JwtEncoderParameters.from(header, JwtClaimsSet.builder()
                .subject(uid.toString()).issuedAt(now).expiresAt(now.plus(Duration.ofDays(refreshDays)))
                .claim("typ", "refresh").build())).getTokenValue();
        return new Tokens(access, refresh, accessMinutes * 60);
    }
}
