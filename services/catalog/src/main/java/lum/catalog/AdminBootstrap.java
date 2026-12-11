package lum.catalog;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Crée au démarrage le compte administrateur décrit par LUM_ADMIN_EMAIL, LUM_ADMIN_PASSWORD et LUM_ADMIN_NAME.
 * Idempotent : si le compte existe déjà, rien n'est modifié (le mot de passe n'est jamais réécrit).
 * Sans LUM_ADMIN_EMAIL, rien n'est créé. Un mot de passe vide ou trop court empêche le démarrage.
 */
@Component
public class AdminBootstrap implements ApplicationRunner {

    static final int MIN_PASSWORD_LENGTH = 8;
    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final AccountService accounts;
    private final String email;
    private final String password;
    private final String name;

    public AdminBootstrap(AccountService accounts,
                          @Value("${lum.admin.email:}") String email,
                          @Value("${lum.admin.password:}") String password,
                          @Value("${lum.admin.name:Administrateur}") String name) {
        this.accounts = accounts;
        this.email = email;
        this.password = password;
        this.name = name;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (email == null || email.isBlank()) {
            log.info("LUM_ADMIN_EMAIL non défini : aucun compte administrateur créé");
            return;
        }
        String normalized = email.trim().toLowerCase();
        if (accounts.emailExists(normalized)) {
            log.info("Compte administrateur déjà présent ({}) : inchangé", normalized);
            return;
        }
        validatePassword(password);
        accounts.create(normalized, password, name == null || name.isBlank() ? "Administrateur" : name.trim());
        log.info("Compte administrateur créé ({})", normalized);
    }

    static void validatePassword(String password) {
        if (password == null || password.isBlank())
            throw new IllegalStateException("LUM_ADMIN_PASSWORD est vide : renseignez-le dans .env");
        if (password.length() < MIN_PASSWORD_LENGTH)
            throw new IllegalStateException("LUM_ADMIN_PASSWORD est trop court (minimum " + MIN_PASSWORD_LENGTH + " caractères)");
    }
}
