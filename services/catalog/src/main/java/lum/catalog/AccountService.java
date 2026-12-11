package lum.catalog;

import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Création d'un compte : utilisateur (mot de passe haché en Argon2id) + espace de travail privé dont il est propriétaire. */
@Service
public class AccountService {

    private final JdbcClient jdbc;
    private final PasswordEncoder encoder;

    public AccountService(JdbcClient jdbc, PasswordEncoder encoder) {
        this.jdbc = jdbc;
        this.encoder = encoder;
    }

    public boolean emailExists(String normalizedEmail) {
        return jdbc.sql("select count(*) from users where email = :e").param("e", normalizedEmail)
                .query(Long.class).single() > 0;
    }

    @Transactional
    public UUID create(String normalizedEmail, String password, String displayName) {
        UUID uid = UUID.randomUUID();
        UUID wid = UUID.randomUUID();
        jdbc.sql("insert into users(id, email, password_hash, display_name) values (:i,:e,:p,:d)")
                .param("i", uid).param("e", normalizedEmail).param("p", encoder.encode(password)).param("d", displayName).update();
        jdbc.sql("insert into workspaces(id, name) values (:i,:n)")
                .param("i", wid).param("n", "Espace de " + displayName).update();
        jdbc.sql("insert into workspace_members(workspace_id, user_id, role) values (:w,:u,'OWNER')")
                .param("w", wid).param("u", uid).update();
        return uid;
    }
}
