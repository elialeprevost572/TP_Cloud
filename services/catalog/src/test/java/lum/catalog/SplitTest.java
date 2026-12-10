package lum.catalog;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class SplitTest {
    @Test
    void paragraphesSeparesParLigneVide() {
        assertEquals(List.of("A b.", "C d."), ChapterController.split("A b.\r\n\r\n  \nC d.\n"));
    }

    @Test
    void sansLigneVideUneLigneParBloc() {
        assertEquals(List.of("Un", "Deux"), ChapterController.split("Un\nDeux"));
    }
}
