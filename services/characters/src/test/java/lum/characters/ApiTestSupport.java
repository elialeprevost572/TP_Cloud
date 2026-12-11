package lum.characters;

import java.util.UUID;
import lum.common.testing.ApiTestBase;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Socle des tests d'API de characters. Les références vers catalog sont de simples UUID : aucun compte réel n'est nécessaire. */
abstract class ApiTestSupport extends ApiTestBase {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry r) {
        configure(r, "characters");
    }

    @Override
    protected String service() { return "characters"; }

    Account newAccount() { return new Account(UUID.randomUUID(), UUID.randomUUID()); }
}
