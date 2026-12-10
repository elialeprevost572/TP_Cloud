package lum.catalog;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/**
 * Clé RSA générée au démarrage (développement local). En production, la clé viendrait d'un secret.
 * Les autres services valident les jetons avec la clé publique exposée sur /.well-known/jwks.json.
 */
@Configuration
public class TokenConfig {

    @Bean
    RSAKey rsaKey() throws Exception {
        return new RSAKeyGenerator(2048).keyID("lum-" + System.currentTimeMillis()).generate();
    }

    @Bean
    JwtEncoder jwtEncoder(RSAKey key) {
        return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(key)));
    }

    @Bean
    JwtDecoder jwtDecoder(RSAKey key) throws Exception {
        return NimbusJwtDecoder.withPublicKey(key.toRSAPublicKey()).build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        // Argon2id : sel 16 o, hash 32 o, parallélisme 1, mémoire 16 Mio, 3 itérations
        return new Argon2PasswordEncoder(16, 32, 1, 1 << 14, 3);
    }
}
