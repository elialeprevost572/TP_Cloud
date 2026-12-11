package lum.catalog;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.security.SecureRandom;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lum.common.ApiException;
import lum.common.Role;
import lum.common.WorkspaceContext;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Profil, mot de passe, espaces de travail et membres. Sans service de messagerie, une « invitation » ajoute un compte existant
 * à l'espace, et la réinitialisation d'un mot de passe passe par un propriétaire ou un administrateur (mot de passe provisoire).
 * Les rôles d'un jeton déjà émis ne changent qu'au renouvellement du jeton.
 */
@RestController
@RequestMapping("/api/catalog")
public class AccountController {

    record ProfileIn(@NotBlank @Size(max = 100) String displayName) {}
    record PasswordIn(@NotBlank String currentPassword, @NotBlank @Size(min = 8, max = 200) String newPassword) {}
    record WorkspaceIn(@NotBlank @Size(max = 100) String name) {}
    record MemberIn(@NotBlank String email, @NotBlank String role) {}
    record RoleIn(@NotBlank String role) {}

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String ALPHABET = "abcdefghijkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private final JdbcClient jdbc;
    private final PasswordEncoder encoder;

    public AccountController(JdbcClient jdbc, PasswordEncoder encoder) {
        this.jdbc = jdbc;
        this.encoder = encoder;
    }

    private static UUID user(Jwt jwt) { return UUID.fromString(jwt.getSubject()); }

    private static Role role(String raw) {
        try {
            return Role.valueOf(raw);
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("Rôle invalide : " + raw + " (OWNER, ADMIN, AUTHOR, EDITOR ou READER)");
        }
    }

    // ---- Profil et mot de passe

    @PatchMapping("/auth/profile")
    @Transactional
    public void profile(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ProfileIn b) {
        jdbc.sql("update users set display_name = :n where id = :i").param("n", b.displayName().strip()).param("i", user(jwt)).update();
    }

    @PostMapping("/auth/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void password(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody PasswordIn b) {
        UUID uid = user(jwt);
        String hash = jdbc.sql("select password_hash from users where id = :i").param("i", uid).query(String.class).optional()
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Compte introuvable"));
        if (!encoder.matches(b.currentPassword(), hash)) throw new ApiException(HttpStatus.FORBIDDEN, "Mot de passe actuel incorrect");
        jdbc.sql("update users set password_hash = :h where id = :i").param("h", encoder.encode(b.newPassword())).param("i", uid).update();
    }

    // ---- Espaces de travail

    /** Crée un espace supplémentaire dont l'appelant est propriétaire. */
    @PostMapping("/workspaces")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String, Object> createWorkspace(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody WorkspaceIn b) {
        UUID id = UUID.randomUUID();
        jdbc.sql("insert into workspaces(id, name) values (:i,:n)").param("i", id).param("n", b.name().strip()).update();
        jdbc.sql("insert into workspace_members(workspace_id, user_id, role) values (:w,:u,'OWNER')").param("w", id).param("u", user(jwt)).update();
        return Map.of("id", id);
    }

    @PatchMapping("/workspaces/current")
    @Transactional
    public void renameWorkspace(@Valid @RequestBody WorkspaceIn b) {
        var ctx = WorkspaceContext.require();
        if (!ctx.role().canManageMembers()) throw ApiException.forbidden("Réservé aux propriétaires et administrateurs");
        jdbc.sql("update workspaces set name = :n where id = :w").param("n", b.name().strip()).param("w", ctx.workspaceId()).update();
    }

    // ---- Membres

    @GetMapping("/members")
    public List<Map<String, Object>> members() {
        var ctx = WorkspaceContext.require();
        return jdbc.sql("""
                select u.id, u.email, u.display_name as "displayName", m.role
                from workspace_members m join users u on u.id = m.user_id
                where m.workspace_id = :w order by u.display_name
                """).param("w", ctx.workspaceId()).query().listOfRows();
    }

    private WorkspaceContext manager() {
        var ctx = WorkspaceContext.require();
        if (!ctx.role().canManageMembers()) throw ApiException.forbidden("Réservé aux propriétaires et administrateurs");
        return ctx;
    }

    /** Seul un propriétaire peut attribuer ou retirer le rôle de propriétaire. */
    private static void checkGrant(WorkspaceContext ctx, Role target) {
        if (target == Role.OWNER && ctx.role() != Role.OWNER) throw ApiException.forbidden("Seul un propriétaire peut gérer les propriétaires");
    }

    @PostMapping("/members")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String, Object> add(@Valid @RequestBody MemberIn b) {
        var ctx = manager();
        Role r = role(b.role());
        checkGrant(ctx, r);
        UUID uid = jdbc.sql("select id from users where email = :e").param("e", b.email().trim().toLowerCase()).query(UUID.class).optional()
                .orElseThrow(() -> ApiException.notFound("Compte avec cet e-mail (la personne doit d'abord créer son compte)"));
        if (jdbc.sql("select count(*) from workspace_members where workspace_id = :w and user_id = :u").param("w", ctx.workspaceId()).param("u", uid).query(Long.class).single() > 0)
            throw new ApiException(HttpStatus.CONFLICT, "Cette personne est déjà membre de l'espace");
        jdbc.sql("insert into workspace_members(workspace_id, user_id, role) values (:w,:u,:r)").param("w", ctx.workspaceId()).param("u", uid).param("r", r.name()).update();
        return Map.of("id", uid);
    }

    private Role currentRole(UUID w, UUID uid) {
        return jdbc.sql("select role from workspace_members where workspace_id = :w and user_id = :u").param("w", w).param("u", uid).query(String.class).optional()
                .map(Role::valueOf).orElseThrow(() -> ApiException.notFound("Membre"));
    }

    private void requireAnotherOwner(UUID w, UUID leaving) {
        if (jdbc.sql("select count(*) from workspace_members where workspace_id = :w and role = 'OWNER' and user_id <> :u").param("w", w).param("u", leaving).query(Long.class).single() == 0)
            throw ApiException.badRequest("L'espace doit conserver au moins un propriétaire");
    }

    @PatchMapping("/members/{userId}")
    @Transactional
    public void changeRole(@PathVariable UUID userId, @Valid @RequestBody RoleIn b) {
        var ctx = manager();
        Role target = role(b.role());
        Role current = currentRole(ctx.workspaceId(), userId);
        checkGrant(ctx, target);
        checkGrant(ctx, current);
        if (current == Role.OWNER && target != Role.OWNER) requireAnotherOwner(ctx.workspaceId(), userId);
        jdbc.sql("update workspace_members set role = :r where workspace_id = :w and user_id = :u").param("r", target.name()).param("w", ctx.workspaceId()).param("u", userId).update();
    }

    @DeleteMapping("/members/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void remove(@PathVariable UUID userId) {
        var ctx = WorkspaceContext.require();
        boolean self = ctx.userId().equals(userId);
        if (!self && !ctx.role().canManageMembers()) throw ApiException.forbidden("Réservé aux propriétaires et administrateurs");
        Role current = currentRole(ctx.workspaceId(), userId);
        if (!self) checkGrant(ctx, current);
        if (current == Role.OWNER) requireAnotherOwner(ctx.workspaceId(), userId);
        jdbc.sql("delete from workspace_members where workspace_id = :w and user_id = :u").param("w", ctx.workspaceId()).param("u", userId).update();
    }

    /** Mot de passe provisoire affiché une seule fois ; la personne le change ensuite depuis son profil. */
    @PostMapping("/members/{userId}/reset-password")
    @Transactional
    public Map<String, String> resetPassword(@PathVariable UUID userId) {
        var ctx = manager();
        Role current = currentRole(ctx.workspaceId(), userId);
        checkGrant(ctx, current);
        StringBuilder pw = new StringBuilder();
        for (int i = 0; i < 14; i++) pw.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        jdbc.sql("update users set password_hash = :h where id = :i").param("h", encoder.encode(pw.toString())).param("i", userId).update();
        return Map.of("temporaryPassword", pw.toString());
    }

    static final Set<String> ROLES = Set.of("OWNER", "ADMIN", "AUTHOR", "EDITOR", "READER");
}
