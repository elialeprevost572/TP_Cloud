package lum.catalog;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/**
 * Clé de signature RSA persistée dans un fichier (LUM_JWT_KEY_FILE) : générée au premier démarrage puis réutilisée,
 * pour que les sessions survivent à un redémarrage. Le fichier contient la clé privée : il reste hors dépôt
 * (dossier .keys/ ignoré par Git), est créé en lecture/écriture pour son seul propriétaire, et la clé n'est jamais journalisée.
 * En hébergement, la clé viendra d'un secret monté à cet emplacement.
 * Les autres services valident les jetons avec la clé publique exposée sur /.well-known/jwks.json.
 */
@Configuration
public class TokenConfig {

    @Bean
    RSAKey rsaKey(@Value("${lum.jwt.key-file}") String keyFile) throws Exception {
        return loadOrCreate(Path.of(keyFile));
    }

    static RSAKey loadOrCreate(Path file) throws Exception {
        if (Files.exists(file)) {
            try {
                return RSAKey.parse(Files.readString(file, StandardCharsets.UTF_8));
            } catch (Exception e) {
                // On ne régénère jamais en silence : cela déconnecterait tout le monde sans explication.
                throw new IllegalStateException("Clé de signature illisible : " + file
                        + ". Corrigez le fichier ou supprimez-le (les sessions en cours seront alors invalidées).", e);
            }
        }
        RSAKey generated = new RSAKeyGenerator(2048).keyUse(KeyUse.SIGNATURE).keyIDFromThumbprint(true).generate();
        write(file, generated.toJSONString());
        return generated;
    }

    private static void write(Path file, String content) throws IOException {
        Path dir = file.toAbsolutePath().getParent();
        if (dir != null) Files.createDirectories(dir);
        Path tmp = Files.createTempFile(dir, ".jwt-key", ".tmp");
        try {
            try {
                Files.setPosixFilePermissions(tmp, PosixFilePermissions.fromString("rw-------"));
            } catch (UnsupportedOperationException ignored) {
                // système de fichiers non POSIX (Windows) : les droits du dossier s'appliquent
            }
            Files.writeString(tmp, content, StandardCharsets.UTF_8);
            Files.move(tmp, file, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(tmp);
        }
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
