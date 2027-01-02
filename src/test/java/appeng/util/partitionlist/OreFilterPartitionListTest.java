package appeng.util.partitionlist;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.function.Predicate;

import org.junit.Test;

public class OreFilterPartitionListTest {

    @Test
    public void acceptsEmptyFilter() {
        assertTrue(OreFilterPartitionList.parse("").isSuccess());
        assertTrue(OreFilterPartitionList.parse("   ").isSuccess());
        org.junit.Assert.assertNull(OreFilterPartitionList.makeFilter(""));
    }

    @Test
    public void rejectsOperatorsWithoutOperands() {
        for (String expression : new String[] { "|", "&&", " | & " }) {
            OreFilterPartitionList.ParseResult result = OreFilterPartitionList.parse(expression);
            assertFalse(result.isSuccess());
            assertNotNull(result.getError());
        }
    }

    @Test
    public void acceptsOreNames() {
        assertNotNull(OreFilterPartitionList.makeFilter("ingotIron | ingotGold"));
    }

    @Test
    public void reportsMalformedRegex() {
        OreFilterPartitionList.ParseResult result = OreFilterPartitionList.parse("[");
        assertFalse(result.isSuccess());
        assertTrue(result.getError().contains("(0)"));
    }

    @Test
    public void repeatedConjunctiveOperandIsNotDropped() {
        assertRejectsIronAndGold("!ingotIron&ingotIron");
    }

    @Test
    public void repeatedConjunctiveOperandPreservesWhitespaceAndNegation() {
        assertRejectsIronAndGold(" ingotIron & !ingotIron ");
    }

    @Test
    public void repeatedDisjunctiveOperandIsNotDropped() {
        assertAcceptsIronAndGold("!ingotIron|ingotIron");
    }

    @Test
    public void repeatedDisjunctiveOperandPreservesWhitespaceAndNegation() {
        assertAcceptsIronAndGold(" ingotIron | !ingotIron ");
    }

    private static void assertRejectsIronAndGold(String expression) {
        Predicate<String> filter = makeStringFilter(expression);
        assertNotNull(filter);
        assertFalse(filter.test("ingotIron"));
        assertFalse(filter.test("ingotGold"));
    }

    private static void assertAcceptsIronAndGold(String expression) {
        Predicate<String> filter = makeStringFilter(expression);
        assertNotNull(filter);
        assertTrue(filter.test("ingotIron"));
        assertTrue(filter.test("ingotGold"));
    }

    private static Predicate<String> makeStringFilter(String expression) {
        return OreFilterPartitionList.makeBooleanMatcher(expression, filter -> filter::equals);
    }
}
