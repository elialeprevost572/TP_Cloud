package lum.common;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class TextTest {
    @Test
    void normaliseSansAccentsNiMajuscules() {
        assertEquals("amelie brooks", Text.normalize("  Amélie   BROOKS "));
        assertEquals("l'ebranleur", Text.normalize("L’Ébranleur"));
    }

    @Test
    void conserveLesPositionsDOrigine() {
        String s = "Où est Amélie ?";
        var n = new Text.Normalized(s);
        int i = n.text().indexOf("amelie");
        assertEquals("Amélie", s.substring(n.originalStart(i), n.originalEnd(i + "amelie".length())));
    }
}
