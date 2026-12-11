package lum.catalog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

/** Membres, rôles, profil, mot de passe, tableau de bord. */
class MembersApiTest extends ApiTestSupport {

    private String emailOf(UUID uid) { return jdbc.sql("select email from users where id = :i").param("i", uid).query(String.class).single(); }

    @Test
    void ajoutDeMembreEtGardeFouDuDernierProprietaire() {
        var owner = newAccount();
        var other = newAccount();
        assertEquals(404, post(owner, "/members", Map.of("email", "inconnu@test.local", "role", "READER")).status());
        assertEquals(400, post(owner, "/members", Map.of("email", emailOf(other.userId()), "role", "ROI")).status());
        assertEquals(201, post(owner, "/members", Map.of("email", emailOf(other.userId()), "role", "ADMIN")).status());
        assertEquals(409, post(owner, "/members", Map.of("email", emailOf(other.userId()), "role", "READER")).status());
        assertEquals(2, get(owner, "/members").list().size());

        // Un administrateur ne touche pas aux propriétaires, un lecteur ne gère rien
        assertEquals(403, as("ADMIN", owner, HttpMethod.PATCH, "/members/" + owner.userId(), Map.of("role", "READER")).status());
        assertEquals(403, as("READER", owner, HttpMethod.POST, "/members", Map.of("email", "x@y.z", "role", "READER")).status());
        // Le seul propriétaire ne peut ni se rétrograder ni partir
        assertEquals(400, patch(owner, "/members/" + owner.userId(), Map.of("role", "ADMIN")).status());
        assertEquals(400, delete(owner, "/members/" + owner.userId()).status());
        assertEquals(204, delete(owner, "/members/" + other.userId()).status());
    }

    @Test
    void profilMotDePasseEtReinitialisation() {
        var a = newAccount();
        var member = newAccount();
        post(a, "/members", Map.of("email", emailOf(member.userId()), "role", "AUTHOR"));
        assertEquals(403, post(a, "/auth/password", Map.of("currentPassword", "mauvais", "newPassword", "nouveau-mdp-123")).status());
        assertEquals(204, post(a, "/auth/password", Map.of("currentPassword", "motdepasse-test", "newPassword", "nouveau-mdp-123")).status());
        assertEquals(200, call(HttpMethod.POST, "/auth/login", null, null, Map.of("email", emailOf(a.userId()), "password", "nouveau-mdp-123")).status());
        var reset = post(a, "/members/" + member.userId() + "/reset-password", Map.of());
        assertEquals(200, reset.status());
        String temp = (String) reset.get("temporaryPassword");
        assertNotNull(temp);
        assertEquals(200, call(HttpMethod.POST, "/auth/login", null, null, Map.of("email", emailOf(member.userId()), "password", temp)).status());
        assertEquals(403, as("AUTHOR", a, HttpMethod.POST, "/members/" + a.userId() + "/reset-password", Map.of()).status());
    }

    @Test
    void tableauDeBordCompteLesContenus() {
        var a = newAccount();
        var universe = post(a, "/universes", Map.of("name", "U"));
        assertEquals(201, universe.status(), universe.text());
        var d = get(a, "/dashboard");
        assertEquals(200, d.status(), d.text());
        @SuppressWarnings("unchecked")
        var totals = (Map<String, Object>) d.get("totals");
        assertEquals(1, ((Number) totals.get("universes")).intValue());
        assertEquals(0, ((Number) totals.get("chapters")).intValue());
    }
}
