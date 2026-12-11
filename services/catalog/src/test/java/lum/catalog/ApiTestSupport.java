package lum.catalog;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import lum.common.testing.ApiTestBase;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Socle des tests d'API du catalog : crée de vrais comptes (la table des chapitres référence les utilisateurs). */
abstract class ApiTestSupport extends ApiTestBase {

    private static final Path KEY_FILE = tempKeyFile();

    private static Path tempKeyFile() {
        try {
            return Files.createTempDirectory("lum-test-key").resolve("jwt-key.json");
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry r) {
        configure(r, "catalog");
        r.add("lum.jwt.key-file", () -> KEY_FILE.toString());
    }

    @Autowired AccountService accounts;

    @Override
    protected String service() { return "catalog"; }

    /** Un compte avec son espace privé (propriétaire). */
    Account newAccount() {
        UUID uid = accounts.create("u" + UUID.randomUUID() + "@test.local", "motdepasse-test", "Test");
        UUID ws = jdbc.sql("select workspace_id from workspace_members where user_id = :u").param("u", uid).query(UUID.class).single();
        return new Account(uid, ws);
    }
}
