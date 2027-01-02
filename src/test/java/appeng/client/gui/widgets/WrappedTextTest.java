package appeng.client.gui.widgets;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class WrappedTextTest {

    @Test
    public void emptyFieldHasOneCaretPosition() {
        WrappedText lines = new WrappedText("", 10, c -> 4);
        assertEquals(1, lines.rows());
        assertEquals(0, lines.offsetAt(0, 40));
    }

    @Test
    public void mapsVariableWidthCharactersAndExactFits() {
        WrappedText lines = new WrappedText("WiWi", 10, c -> c == 'W' ? 8 : 2);
        assertEquals(2, lines.rows());
        assertEquals(1, lines.rowAt(2));
        assertEquals(0, lines.xAt(1, 2));
        assertEquals(2, lines.offsetAt(1, 3));
        assertEquals(3, lines.offsetAt(1, 5));
        assertEquals(4, lines.offsetAt(1, 20));
    }

    @Test
    public void selectionAcrossRowsPreservesOperatorsAndSpaces() {
        String text = "ore* | !dust* & ingot*";
        WrappedText lines = new WrappedText(text, 5, c -> 1);
        int from = lines.offsetAt(0, 3);
        int to = lines.offsetAt(2, 3);
        assertEquals("* | !dust*", text.substring(from, to));
        for (int i = 0; i <= text.length(); i++) {
            int row = lines.rowAt(i);
            assertEquals(i, lines.offsetAt(row, lines.xAt(row, i)));
        }
    }
}
