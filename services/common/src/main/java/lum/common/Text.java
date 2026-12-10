package lum.common;

import java.text.Normalizer;
import java.util.Arrays;

/** Normalisation de texte pour la recherche : minuscules, sans accents, apostrophes unifiées. */
public final class Text {
    private Text() {}

    public static String normalize(String s) {
        return new Normalized(s).text().trim().replaceAll("\\s+", " ");
    }

    /** Texte normalisé caractère par caractère, avec la correspondance vers les positions d'origine. */
    public static final class Normalized {
        private final String text;
        private final int[] map; // map[i] = index dans l'original du i-ème caractère normalisé
        private final int originalLength;

        public Normalized(String original) {
            StringBuilder sb = new StringBuilder(original.length());
            int[] m = new int[original.length() * 2 + 1];
            int n = 0;
            for (int i = 0; i < original.length(); i++) {
                char c = original.charAt(i);
                if (c == '’' || c == '‘' || c == '`') c = '\'';
                String d = Normalizer.normalize(String.valueOf(c), Normalizer.Form.NFD);
                for (int k = 0; k < d.length(); k++) {
                    char x = d.charAt(k);
                    if (Character.getType(x) == Character.NON_SPACING_MARK) continue;
                    sb.append(Character.toLowerCase(x));
                    if (n >= m.length) m = Arrays.copyOf(m, m.length * 2);
                    m[n++] = i;
                }
            }
            this.text = sb.toString();
            this.map = Arrays.copyOf(m, n);
            this.originalLength = original.length();
        }

        public String text() { return text; }

        /** Début d'origine pour un indice normalisé. */
        public int originalStart(int normIndex) { return map[normIndex]; }

        /** Fin (exclusive) d'origine pour une fin normalisée exclusive. */
        public int originalEnd(int normEndExclusive) {
            if (normEndExclusive <= 0) return 0;
            return Math.min(originalLength, map[normEndExclusive - 1] + 1);
        }
    }
}
