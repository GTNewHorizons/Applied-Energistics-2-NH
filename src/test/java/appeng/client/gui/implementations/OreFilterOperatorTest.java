package appeng.client.gui.implementations;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class OreFilterOperatorTest {

    @Test
    public void onlyRightClickCanReplaceRegex() {
        String regex = "^ore.*$";
        for (OreFilterOperator op : OreFilterOperator.values()) {
            assertEquals(regex, op.apply(regex, "oreCoal", false, false));
            assertEquals(regex, op.apply(regex, "oreCoal", false, true));
            assertEquals(regex, op.apply(regex, "oreCoal", true, true));
            assertEquals("oreCoal", op.apply(regex, "oreCoal", true, false));
        }
    }

    @Test
    public void cyclesThroughAllOperators() {
        OreFilterOperator op = OreFilterOperator.OR;
        assertEquals("oreGold | oreCoal", op.apply("oreGold", "oreCoal", false, false));
        assertEquals("oreGold & oreCoal", op.next().apply("oreGold", "oreCoal", false, false));
        assertEquals("oreGold & !oreCoal", op.next().next().apply("oreGold", "oreCoal", false, false));
        assertEquals(op, op.next().next().next());
    }

    @Test
    public void shortcutsOverrideEveryMode() {
        for (OreFilterOperator op : OreFilterOperator.values()) {
            assertEquals("oreCoal", op.apply("ore*", "oreCoal", true, false));
            assertEquals("ore* & oreCoal", op.apply("ore*", "oreCoal", false, true));
            assertEquals("ore* & !oreCoal", op.apply("ore*", "oreCoal", true, true));
        }
    }

    @Test
    public void skipsLeadingOperatorAndKeepsNegation() {
        assertEquals("oreCoal", OreFilterOperator.AND.apply("", "oreCoal", false, false));
        assertEquals("!oreCoal", OreFilterOperator.EXCLUDE.apply("", "oreCoal", false, false));
        assertEquals("!oreCoal", OreFilterOperator.OR.apply("  ", "oreCoal", true, true));
    }
}
