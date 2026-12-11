package lum.catalog;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamReader;
import lum.common.ApiException;
import org.springframework.http.HttpStatus;

/**
 * Lecture des fichiers de manuscrit : TXT, Markdown, HTML (réduit à du texte), DOCX et archives ZIP de ces formats.
 * Aucune écriture sur le disque ; tailles et nombre d'entrées bornés (archives piégées).
 */
final class ManuscriptFiles {
    private ManuscriptFiles() {}

    static final int MAX_ENTRY_BYTES = 20 * 1024 * 1024;
    static final int MAX_TOTAL_BYTES = 60 * 1024 * 1024;
    static final int MAX_ENTRIES = 500;

    /** Un texte brut trouvé dans un fichier ; name = nom d'origine (avec le chemin dans l'archive). */
    record Source(String name, String text) {}
    /** Un chapitre détecté. */
    record Piece(String file, String displayNumber, String title, String text) {}

    private static final Pattern HEADING = Pattern.compile("(?im)^[ \\t]*(?:#{1,3}[ \\t]+)?(?:chapitre|chapter)[ \\t]+(\\d+|[ivxlcdm]+)\\b[ \\t.:\\-—–]*(.*)$");
    private static final Pattern FILE_NUMBER = Pattern.compile("(?i)^(?:chapitre|chapter|chap|ch)?[\\s_\\-.]*(\\d{1,4})(?:[\\s_\\-.]+(.*))?$");

    static String extension(String name) {
        int i = name.lastIndexOf('.');
        return i < 0 ? "" : name.substring(i + 1).toLowerCase(Locale.ROOT);
    }

    static String baseName(String name) {
        String n = name.replace('\\', '/');
        n = n.substring(n.lastIndexOf('/') + 1);
        int i = n.lastIndexOf('.');
        return i > 0 ? n.substring(0, i) : n;
    }

    /** Extrait les textes d'un fichier envoyé ; une archive ZIP donne un texte par entrée, dans l'ordre naturel des noms. */
    static List<Source> read(String name, byte[] data) {
        String ext = extension(name);
        List<Source> out = new ArrayList<>();
        switch (ext) {
            case "zip" -> readZip(name, data, out, new long[]{0, 0}, 0);
            default -> out.add(new Source(name, single(name, ext, data)));
        }
        out.sort(Comparator.comparing(Source::name, ManuscriptFiles::naturalOrder));
        return out;
    }

    private static void readZip(String zipName, byte[] data, List<Source> out, long[] counters, int depth) {
        if (depth > 1) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "Archives imbriquées non prises en charge : " + zipName);
        try (ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(data), StandardCharsets.UTF_8)) {
            ZipEntry e;
            while ((e = zin.getNextEntry()) != null) {
                if (e.isDirectory()) continue;
                String entry = e.getName();
                String file = entry.substring(entry.replace('\\', '/').lastIndexOf('/') + 1);
                if (file.startsWith(".") || entry.startsWith("__MACOSX/")) continue;   // métadonnées macOS
                String ext = extension(file);
                if (!List.of("txt", "md", "markdown", "html", "htm", "docx", "zip").contains(ext)) continue;
                if (++counters[0] > MAX_ENTRIES) throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "Archive trop volumineuse : plus de " + MAX_ENTRIES + " fichiers");
                byte[] bytes = readBounded(zin, MAX_ENTRY_BYTES);
                counters[1] += bytes.length;
                if (counters[1] > MAX_TOTAL_BYTES) throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "Archive trop volumineuse une fois décompressée");
                if (ext.equals("zip")) readZip(entry, bytes, out, counters, depth + 1);
                else out.add(new Source(entry, single(entry, ext, bytes)));
            }
        } catch (IOException ex) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "Archive illisible : " + zipName);
        }
    }

    private static byte[] readBounded(InputStream in, int max) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] chunk = new byte[16 * 1024];
        int n;
        while ((n = in.read(chunk)) > 0) {
            buf.write(chunk, 0, n);
            if (buf.size() > max) throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "Fichier trop volumineux une fois décompressé");
        }
        return buf.toByteArray();
    }

    private static String single(String name, String ext, byte[] data) {
        return switch (ext) {
            case "txt", "md", "markdown" -> new String(data, StandardCharsets.UTF_8);
            case "html", "htm" -> htmlToText(new String(data, StandardCharsets.UTF_8));
            case "docx" -> docxToText(name, data);
            case "pdf", "epub" -> throw new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Le format ." + ext + " n'est pas encore pris en charge (« " + name + " ») : exportez le texte en DOCX, Markdown ou TXT");
            default -> throw new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Format non pris en charge : « " + name + " » (TXT, Markdown, HTML, DOCX ou ZIP)");
        };
    }

    /** HTML réduit à du texte : scripts, styles et balises supprimés, entités courantes décodées. Rien n'est conservé comme HTML. */
    static String htmlToText(String html) {
        String t = html.replaceAll("(?is)<(script|style|head)[^>]*>.*?</\\1>", " ")
                .replaceAll("(?i)</(p|div|h[1-6]|li|tr|br)\\s*>|<br\\s*/?>", "\n\n")
                .replaceAll("(?s)<[^>]*>", "");
        return t.replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&rsquo;", "’");
    }

    /** Paragraphes de word/document.xml, séparés par une ligne vide. XML lu sans DTD ni entités externes. */
    static String docxToText(String name, byte[] data) {
        try (ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(data))) {
            ZipEntry e;
            while ((e = zin.getNextEntry()) != null) {
                if (!e.getName().equals("word/document.xml")) continue;
                byte[] xml = readBounded(zin, MAX_ENTRY_BYTES);
                XMLInputFactory f = XMLInputFactory.newFactory();
                f.setProperty(XMLInputFactory.SUPPORT_DTD, false);
                f.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
                XMLStreamReader r = f.createXMLStreamReader(new ByteArrayInputStream(xml));
                StringBuilder out = new StringBuilder();
                StringBuilder para = new StringBuilder();
                boolean inText = false;
                while (r.hasNext()) {
                    int ev = r.next();
                    if (ev == XMLStreamConstants.START_ELEMENT) {
                        String n = r.getLocalName();
                        if (n.equals("t")) inText = true;
                        else if (n.equals("tab")) para.append('\t');
                        else if (n.equals("br")) para.append('\n');
                    } else if (ev == XMLStreamConstants.END_ELEMENT) {
                        String n = r.getLocalName();
                        if (n.equals("t")) inText = false;
                        else if (n.equals("p")) {
                            out.append(para.toString().strip()).append("\n\n");
                            para.setLength(0);
                        }
                    } else if (inText && (ev == XMLStreamConstants.CHARACTERS || ev == XMLStreamConstants.SPACE)) {
                        para.append(r.getText());
                    }
                }
                return out.toString();
            }
        } catch (Exception ex) {
            if (ex instanceof ApiException a) throw a;
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "Document Word illisible : « " + name + " »");
        }
        throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "« " + name + " » n'est pas un document Word valide");
    }

    /**
     * Découpe un texte en chapitres si au moins deux titres « Chapitre N » (ou « # Chapitre N ») sont trouvés ; sinon le texte entier est un chapitre.
     * Le numéro et le titre viennent du texte, ou à défaut du nom du fichier.
     */
    static List<Piece> pieces(Source s, boolean split) {
        String text = s.text().replace("\r\n", "\n").replace('\r', '\n');
        List<Piece> out = new ArrayList<>();
        if (split) {
            Matcher m = HEADING.matcher(text);
            List<int[]> marks = new ArrayList<>();
            List<String[]> heads = new ArrayList<>();
            while (m.find()) {
                marks.add(new int[]{m.start(), m.end()});
                heads.add(new String[]{m.group(1), m.group(2).strip()});
            }
            if (marks.size() >= 2) {
                String before = text.substring(0, marks.get(0)[0]).strip();
                if (!before.isEmpty()) out.add(new Piece(s.name(), null, "Avant-propos", before));
                for (int i = 0; i < marks.size(); i++) {
                    int end = i + 1 < marks.size() ? marks.get(i + 1)[0] : text.length();
                    String body = text.substring(marks.get(i)[1], end).strip();
                    String[] h = heads.get(i);
                    String title = h[1].isEmpty() ? "Chapitre " + h[0] : h[1];
                    if (!body.isEmpty()) out.add(new Piece(s.name(), h[0], title, body));
                }
                return out;
            }
        }
        // Un seul chapitre : titre et numéro tirés du nom de fichier, ou d'un titre Markdown en première ligne
        String base = baseName(s.name());
        String number = null;
        String title = base;
        Matcher f = FILE_NUMBER.matcher(base);
        if (f.matches()) {
            number = f.group(1);
            title = f.group(2) == null || f.group(2).isBlank() ? "Chapitre " + number : f.group(2).replace('_', ' ').strip();
        } else {
            title = base.replace('_', ' ').strip();
        }
        String body = text.strip();
        Matcher h1 = Pattern.compile("(?m)\\A#\\s+(.+)\\n").matcher(body);
        if (h1.find()) {
            title = h1.group(1).strip();
            body = body.substring(h1.end()).strip();
        }
        if (!body.isEmpty()) out.add(new Piece(s.name(), number, title, body));
        return out;
    }

    /** Ordre « naturel » : chapitre2 avant chapitre10. */
    static int naturalOrder(String a, String b) {
        Matcher ma = Pattern.compile("\\d+|\\D+").matcher(a.toLowerCase(Locale.ROOT));
        Matcher mb = Pattern.compile("\\d+|\\D+").matcher(b.toLowerCase(Locale.ROOT));
        while (ma.find() && mb.find()) {
            String x = ma.group(), y = mb.group();
            int c = Character.isDigit(x.charAt(0)) && Character.isDigit(y.charAt(0))
                    ? new java.math.BigInteger(x).compareTo(new java.math.BigInteger(y)) : x.compareTo(y);
            if (c != 0) return c;
        }
        return Integer.compare(a.length(), b.length());
    }
}
