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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/catalog")
public class AuthController {

    record RegisterRequest(@NotBlank @Email String email, @NotBlank @Size(min = 8, max = 200) String password,
                           @NotBlank @Size(max = 100) String displayName) {}
    record LoginRequest(@NotBlank String email, @NotBlank String password) {}
    record RefreshRequest(@NotBlank String refreshToken) {}
    record Tokens(String accessToken, String refreshToken, long expiresInSeconds) {}
    record WorkspaceView(UUID id, String name, String role) {}
    record Me(UUID id, String email, String displayName, List<WorkspaceView> workspaces) {}

    private final JdbcClient jdbc;
    private final PasswordEncoder encoder;
    private final JwtEncoder jwtEncoder;
    private final JwtDecoder jwtDecoder;
    private final RSAKey rsaKey;
    private final long accessMinutes;
    private final long refreshDays;
    private final AccountService accounts;
    private final boolean registrationEnabled;
    // Limitation des tentatives : 5 échecs par e-mail → blocage 60 s
    private final Map<String, int[]> failures = new ConcurrentHashMap<>();
    private final Map<String, Instant> blockedUntil = new ConcurrentHashMap<>();

    public AuthController(JdbcClient jdbc, PasswordEncoder encoder, JwtEncoder jwtEncoder, JwtDecoder jwtDecoder,
                          RSAKey rsaKey, @Value("${lum.jwt.access-minutes}") long accessMinutes,
                          @Value("${lum.jwt.refresh-days}") long refreshDays, AccountService accounts,
                          @Value("${lum.registration.enabled:true}") boolean registrationEnabled) {
        this.jdbc = jdbc;
        this.encoder = encoder;
        this.jwtEncoder = jwtEncoder;
        this.jwtDecoder = jwtDecoder;
        this.rsaKey = rsaKey;
        this.accessMinutes = accessMinutes;
        this.refreshDays = refreshDays;
        this.accounts = accounts;
        this.registrationEnabled = registrationEnabled;
    }

    record PublicConfig(boolean registrationEnabled) {}

    /** Public : le front masque « Créer un compte » quand l'inscription est fermée. */
    @GetMapping("/auth/config")
    public PublicConfig config() {
        return new PublicConfig(registrationEnabled);
    }

    @GetMapping(value = "/.well-known/jwks.json", produces = "application/json")
    public String jwks() {
        return new JWKSet(rsaKey.toPublicJWK()).toString();
    }

    @PostMapping("/auth/register")
    public Tokens register(@Valid @RequestBody RegisterRequest r) {
        if (!registrationEnabled) throw new ApiException(HttpStatus.FORBIDDEN, "L'inscription est fermée");
        String email = r.email().trim().toLowerCase();
        if (accounts.emailExists(email)) throw new ApiException(HttpStatus.CONFLICT, "Cet e-mail est déjà utilisé");
        return issue(accounts.create(email, r.password(), r.displayName()));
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
            UUID uid = UUID.fromString(jwt.getSubject());
            // Un compte supprimé (par exemple après un « wipe ») ne peut plus obtenir de jeton : l'interface le déconnecte proprement.
            if (jdbc.sql("select count(*) from users where id = :i").param("i", uid).query(Long.class).single() == 0) throw new IllegalArgumentException();
            return issue(uid);
        } catch (Exception e) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Jeton de rafraîchissement invalide");
        }
    }

    @GetMapping("/auth/me")
    public Me me(@AuthenticationPrincipal Jwt jwt) {
        UUID uid = UUID.fromString(jwt.getSubject());
        var rows = jdbc.sql("select email, display_name from users where id = :i").param("i", uid).query().listOfRows();
        if (rows.isEmpty()) throw new ApiException(HttpStatus.UNAUTHORIZED, "Compte introuvable : reconnectez-vous");
        var u = rows.get(0);
        return new Me(uid, (String) u.get("email"), (String) u.get("display_name"), workspaces(uid));
    }

    private List<WorkspaceView> workspaces(UUID uid) {
        return jdbc.sql("""
                select w.id, w.name, m.role from workspace_members m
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
