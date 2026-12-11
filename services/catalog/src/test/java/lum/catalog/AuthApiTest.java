package lum.catalog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.util.Map;
import java.util.UUID;
import lum.common.testing.TestTokens;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

/** Connexion et renouvellement de session : seuls les comptes qui existent encore peuvent renouveler. */
class AuthApiTest extends ApiTestSupport {

    private Reply login(String email, String password) {
        return call(HttpMethod.POST, "/auth/login", null, null, Map.of("email", email, "password", password));
    }
    private Reply refresh(String token) {
        return call(HttpMethod.POST, "/auth/refresh", null, null, Map.of("refreshToken", token));
    }

    // Dans ces tests, les jetons sont signés avec la clé de test (celle que le service valide) ; « login » reste vérifié séparément.

    @Test
    void renouvellementValidePourUnCompteExistant() {
        String email = "r" + UUID.randomUUID() + "@test.local";
        UUID uid = accounts.create(email, "motdepasse-test", "Test");
        UUID ws = jdbc.sql("select workspace_id from workspace_members where user_id = :u").param("u", uid).query(UUID.class).single();
        var tokens = login(email, "motdepasse-test");
        assertEquals(200, tokens.status());
        assertNotNull(tokens.get("refreshToken"));
        var renewed = refresh(TestTokens.mintRefresh(uid));
        assertEquals(200, renewed.status(), renewed.text());
        assertNotNull(renewed.get("accessToken"));
        assertNotNull(renewed.get("refreshToken"));
        var me = call(HttpMethod.GET, "/auth/me", token(uid, ws, "OWNER"), null, null);
        assertEquals(200, me.status());
        assertEquals(email, me.get("email"));
    }

    @Test
    void jetonsInvalidesRefuses() {
        String email = "r" + UUID.randomUUID() + "@test.local";
        UUID uid = accounts.create(email, "motdepasse-test", "Test");
        UUID ws = jdbc.sql("select workspace_id from workspace_members where user_id = :u").param("u", uid).query(UUID.class).single();
        assertEquals(401, refresh(token(uid, ws, "OWNER")).status(), "un jeton d'accès n'est pas un jeton de renouvellement");
        assertEquals(401, refresh("n'importe quoi").status());
        assertEquals(401, login(email, "mauvais-mot-de-passe").status());
    }

    @Test
    void compteSupprimeNePeutPlusRenouvelerNiLireSonProfil() {
        String email = "r" + UUID.randomUUID() + "@test.local";
        UUID uid = accounts.create(email, "motdepasse-test", "Test");
        UUID ws = jdbc.sql("select workspace_id from workspace_members where user_id = :u").param("u", uid).query(UUID.class).single();
        String refreshToken = TestTokens.mintRefresh(uid);
        assertEquals(200, refresh(refreshToken).status());
        assertEquals(200, call(HttpMethod.GET, "/auth/me", token(uid, ws, "OWNER"), null, null).status());

        // le compte disparaît (par exemple après un « wipe ») : ses anciens jetons ne valent plus rien
        jdbc.sql("delete from workspace_members where user_id = :u").param("u", uid).update();
        jdbc.sql("delete from users where id = :u").param("u", uid).update();
        assertEquals(401, refresh(refreshToken).status(), "renouvellement refusé : l'interface déconnecte proprement");
        assertEquals(401, call(HttpMethod.GET, "/auth/me", token(uid, ws, "OWNER"), null, null).status(), "« me » répond 401 (et non une erreur interne 500)");
    }
}
