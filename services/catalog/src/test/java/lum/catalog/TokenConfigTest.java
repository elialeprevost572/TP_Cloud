package lum.catalog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nimbusds.jose.jwk.RSAKey;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

class TokenConfigTest {

    @TempDir Path dir;

    @Test
    void laCleEstGenereeUneFoisPuisReutilisee() throws Exception {
        Path file = dir.resolve("sous-dossier/jwt-key.json");
        RSAKey first = TokenConfig.loadOrCreate(file);
        assertTrue(Files.exists(file));
        RSAKey second = TokenConfig.loadOrCreate(file);
        assertEquals(first.getKeyID(), second.getKeyID());
        assertEquals(first.getModulus(), second.getModulus());
        assertEquals(first.getPrivateExponent(), second.getPrivateExponent());
    }

    @Test
    void unJetonEmisAvantRedemarrageResteValideApres() throws Exception {
        Path file = dir.resolve("jwt-key.json");
        TokenConfig config = new TokenConfig();
        RSAKey before = TokenConfig.loadOrCreate(file);
        var encoder = config.jwtEncoder(before);
        Jwt token = encoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(SignatureAlgorithm.RS256).keyId(before.getKeyID()).build(),
                JwtClaimsSet.builder().subject("u1").build()));

        RSAKey after = TokenConfig.loadOrCreate(file); // « redémarrage »
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(after.toRSAPublicKey()).build();
        assertEquals("u1", decoder.decode(token.getTokenValue()).getSubject());
    }

    @Test
    void leFichierDeCleEstReserveAuProprietaire() throws Exception {
        Path file = dir.resolve("jwt-key.json");
        TokenConfig.loadOrCreate(file);
        if (Files.getFileStore(file).supportsFileAttributeView("posix")) {
            assertEquals(Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE), Files.getPosixFilePermissions(file));
        }
        try (var files = Files.list(dir)) {
            assertEquals(1, files.count(), "aucun fichier temporaire ne doit rester");
        }
    }

    @Test
    void unFichierCorrompuEstRefuseSansEtreRegenere() throws Exception {
        Path file = dir.resolve("jwt-key.json");
        Files.writeString(file, "pas du json");
        assertThrows(IllegalStateException.class, () -> TokenConfig.loadOrCreate(file));
        assertEquals("pas du json", Files.readString(file));
    }
}
