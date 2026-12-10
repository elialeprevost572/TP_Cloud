package lum.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DetectorTest {
    static final UUID CONNOR = UUID.randomUUID();
    static final UUID TRAVIS = UUID.randomUUID();
    static final UUID EDITH = UUID.randomUUID();
    static final List<Detector.Entry> DICT = List.of(
            new Detector.Entry(CONNOR, "connor alatir", "NOM_COMPLET"), new Detector.Entry(CONNOR, "connor", "PRENOM"),
            new Detector.Entry(CONNOR, "alatir", "NOM"),
            new Detector.Entry(TRAVIS, "travis alatir", "NOM_COMPLET"), new Detector.Entry(TRAVIS, "travis", "PRENOM"),
            new Detector.Entry(TRAVIS, "alatir", "NOM"),
            new Detector.Entry(EDITH, "edith", "PRENOM"));

    static List<Detector.Candidate> run(String... paragraphs) {
        var blocks = java.util.Arrays.stream(paragraphs).map(p -> new Detector.Block(UUID.randomUUID(), p)).toList();
        return Detector.detect(blocks, DICT, null);
    }

    @Test
    void scenario4NomsNonAmbigus() {
        var c = run("Connor rejoignit Travis près du bungalow Hermès. Édith arriva.");
        assertEquals(List.of("Connor", "Travis", "Édith"), c.stream().map(Detector.Candidate::quote).toList());
        assertEquals(List.of(CONNOR, TRAVIS, EDITH), c.stream().map(Detector.Candidate::suggested).toList());
    }

    @Test
    void scenario5AlatirSeulResteAmbigu() {
        var c = run("Alatir hocha la tête.");
        assertEquals(1, c.size());
        assertEquals("AMBIGU", c.get(0).status());
        assertNull(c.get(0).suggested());
        assertEquals(2, c.get(0).options().size());
    }

    @Test
    void leNomCompletCouvreLePrenomEtLeNom() {
        var c = run("Connor Alatir sourit.");
        assertEquals(1, c.size());
        assertEquals("Connor Alatir", c.get(0).quote());
    }

    @Test
    void contexteFortProposeSansConfirmer() {
        var c = run("Travis entra.", "Alatir posa sa lance.");
        var alatir = c.get(1);
        assertEquals("AMBIGU", alatir.status());
        assertEquals(TRAVIS, alatir.options().get(0).characterId());
    }

    @Test
    void respecteLesFrontieresDeMot() {
        assertEquals(0, run("Connorine et Edithe ne sont pas des personnages.").size());
    }
}
