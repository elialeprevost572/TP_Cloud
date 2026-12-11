package lum.catalog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import lum.common.ApiException;
import org.junit.jupiter.api.Test;

class ManuscriptFilesTest {

    private static byte[] zip(String... namesAndContents) throws Exception {
        var out = new ByteArrayOutputStream();
        try (var z = new ZipOutputStream(out)) {
            for (int i = 0; i < namesAndContents.length; i += 2) {
                z.putNextEntry(new ZipEntry(namesAndContents[i]));
                z.write(namesAndContents[i + 1].getBytes(StandardCharsets.UTF_8));
                z.closeEntry();
            }
        }
        return out.toByteArray();
    }

    private static final String DOC = "<?xml version=\"1.0\"?><w:document xmlns:w=\"w\"><w:body>"
            + "<w:p><w:r><w:t>Chapitre 17</w:t></w:r></w:p><w:p><w:r><w:t xml:space=\"preserve\">Connor </w:t></w:r><w:r><w:t>entra.</w:t></w:r></w:p></w:body></w:document>";

    @Test
    void docxEstLuParagrapheParParagraphe() throws Exception {
        var sources = ManuscriptFiles.read("Chapitre_17.docx", zip("word/document.xml", DOC));
        assertEquals(1, sources.size());
        assertEquals("Chapitre 17\n\nConnor entra.", sources.get(0).text().strip());
    }

    @Test
    void archiveTrieeEnOrdreNaturelEtNumerosDeduitsDesNoms() throws Exception {
        var sources = ManuscriptFiles.read("livre.zip", zip("10-fin.txt", "Dix", "2-debut.txt", "Deux", "__MACOSX/x.txt", "ignoré", "notes.pdf", "ignoré"));
        assertEquals(List.of("2-debut.txt", "10-fin.txt"), sources.stream().map(ManuscriptFiles.Source::name).toList());
        var p = ManuscriptFiles.pieces(sources.get(0), true).get(0);
        assertEquals("2", p.displayNumber());
        assertEquals("debut", p.title());
    }

    @Test
    void livreCompletDecoupeAuxTitresDeChapitre() {
        String book = "Préface\n\n# Chapitre 1 : Le départ\nTexte un.\n\nChapitre 2\nTexte deux.";
        var pieces = ManuscriptFiles.pieces(new ManuscriptFiles.Source("livre.md", book), true);
        assertEquals(3, pieces.size());
        assertEquals("Avant-propos", pieces.get(0).title());
        assertEquals("Le départ", pieces.get(1).title());
        assertEquals("1", pieces.get(1).displayNumber());
        assertEquals("Chapitre 2", pieces.get(2).title());
        assertEquals("Texte deux.", pieces.get(2).text());
        assertEquals(1, ManuscriptFiles.pieces(new ManuscriptFiles.Source("livre.md", book), false).size(), "sans découpage : un seul chapitre");
    }

    @Test
    void formatsNonPrisEnChargeEtHtmlSansBalises() {
        assertEquals(415, assertThrows(ApiException.class, () -> ManuscriptFiles.read("scan.pdf", new byte[]{1})).status().value());
        var html = ManuscriptFiles.read("a.html", "<p>Salut <b>toi</b></p><script>alert(1)</script>".getBytes(StandardCharsets.UTF_8));
        assertTrue(html.get(0).text().contains("Salut toi"));
        assertTrue(!html.get(0).text().contains("alert") && !html.get(0).text().contains("<"));
    }
}
