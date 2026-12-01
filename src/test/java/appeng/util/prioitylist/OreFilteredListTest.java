package appeng.util.prioitylist;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.stream.Stream;

import org.apache.commons.lang3.StringUtils;
import org.junit.Test;

import appeng.api.config.OreFilterMode;
import appeng.core.localization.GuiText;

public class OreFilteredListTest {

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
        Predicate<String[]> filter = OreFilteredList.makeNameMatcher(expression, OreFilterMode.MIXED);
        assertNotNull(filter);
        assertFalse(filter.test(names("ingotIron")));
        assertFalse(filter.test(names("ingotGold")));
    }

    private static void assertAcceptsIronAndGold(String expression) {
        Predicate<String[]> filter = OreFilteredList.makeNameMatcher(expression, OreFilterMode.MIXED);
        assertNotNull(filter);
        assertTrue(filter.test(names("ingotIron")));
        assertTrue(filter.test(names("ingotGold")));
    }

    private static String[] names(String... names) {
        return names;
    }

    private static void assertMatches(OreFilterMode mode, String expression, String... names) {
        assertTrue(
                mode + " \"" + expression + "\" should match " + String.join(",", names),
                OreFilteredList.makeNameMatcher(expression, mode).test(names));
    }

    private static void assertRejects(OreFilterMode mode, String expression, String... names) {
        assertFalse(
                mode + " \"" + expression + "\" should not match " + String.join(",", names),
                OreFilteredList.makeNameMatcher(expression, mode).test(names));
    }

    private static void assertInvalid(OreFilterMode mode, String expression) {
        try {
            OreFilteredList.makeNameMatcher(expression, mode);
        } catch (RuntimeException expected) {
            return;
        }
        fail(mode + " \"" + expression + "\" should be invalid");
    }

    @Test
    public void emptyFilterIsNoFilterInEveryMode() {
        for (OreFilterMode mode : OreFilterMode.values()) {
            assertNull(OreFilteredList.makeNameMatcher("", mode));
        }
    }

    @Test
    public void regexModeTreatsTheSimplifiedSyntaxAsRegex() {
        // In Mixed mode this text has no trigger character, so each side is an exact name.
        assertRejects(OreFilterMode.MIXED, "ingot|dust", "ingotIron");
        assertMatches(OreFilterMode.REGEX, "ingot|dust", "ingotIron");
        assertMatches(OreFilterMode.REGEX, "ingot|dust", "plateIron", "dustIron");
        assertRejects(OreFilterMode.REGEX, "ingot|dust", "plateIron");

        assertMatches(OreFilterMode.MIXED, "ingot*", "ingotIron");
        assertMatches(OreFilterMode.REGEX, "ingot*", "ingoIron");
        assertRejects(OreFilterMode.REGEX, "!ingotIron", "plateIron");
        assertMatches(OreFilterMode.REGEX, "ingot.ron", "ingotIron");
    }

    @Test
    public void regexModeMatchesAnywhereInANameUnlessAnchored() {
        assertMatches(OreFilterMode.REGEX, "Iron", "ingotIron");
        assertRejects(OreFilterMode.REGEX, "^Iron", "ingotIron");
        assertMatches(OreFilterMode.REGEX, "^(ingot|dust)Iron$", "dustIron");
        assertRejects(OreFilterMode.REGEX, "^(ingot|dust)Iron$", "dustIronSmall");
        assertRejects(OreFilterMode.REGEX, "Iron");
    }

    @Test
    public void regexModeRejectsABrokenPattern() {
        assertInvalid(OreFilterMode.REGEX, "(ingot");
        assertInvalid(OreFilterMode.REGEX, "*ingot");
    }

    private static final OreFilterMode SIMPLE = OreFilterMode.SIMPLE;

    @Test
    public void simpleModeMatchesWholeNamesWithWildcards() {
        assertMatches(SIMPLE, "ingotIron", "ingotIron");
        assertRejects(SIMPLE, "ingotIron", "ingotIronSmall");
        assertRejects(SIMPLE, "Iron", "ingotIron");
        assertMatches(SIMPLE, "ingot*", "ingotIron");
        assertMatches(SIMPLE, "*Iron", "ingotIron");
        assertMatches(SIMPLE, "*got*", "ingotIron");
        assertMatches(SIMPLE, "in*I*n", "ingotIron");
        assertRejects(SIMPLE, "in*I*n", "ingotIrons");
        assertMatches(SIMPLE, " ingotIron ", "ingotIron");
        assertMatches(SIMPLE, "ingot*", "plateIron", "ingotIron");
        // a wildcard never reaches into the next ore name of the same item
        assertRejects(SIMPLE, "ingot*Gold", "ingotIron", "dustGold");
    }

    @Test
    public void simpleModeStarAloneNeedsAnOreName() {
        assertMatches(SIMPLE, "*", "ingotIron");
        assertRejects(SIMPLE, "*");
        assertMatches(SIMPLE, "!*");
        assertRejects(SIMPLE, "**");
    }

    @Test
    public void simpleModeOperandsLookAtAllNamesOfTheItem() {
        assertMatches(SIMPLE, "ingot*&*Gold", "ingotIron", "dustGold");
        assertRejects(SIMPLE, "ingot*&*Gold", "ingotIron");
        assertMatches(SIMPLE, "ingot*|*Gold", "dustGold");
        assertRejects(SIMPLE, "!ingot*", "dustGold", "ingotIron");
        assertMatches(SIMPLE, "!ingot*", "dustGold");
        assertMatches(SIMPLE, "!ingot*");
        assertRejects(SIMPLE, "ingot*");
    }

    @Test
    public void simpleModeAndBindsTighterThanOr() {
        // A | (B & C), where Mixed reads (A | B) & C
        assertMatches(SIMPLE, "ingotIron|dust*&*Gold", "ingotIron");
        assertRejects(OreFilterMode.MIXED, "ingotIron|dust*&*Gold", "ingotIron");
        assertMatches(SIMPLE, "dust*&*Gold|ingotIron", "ingotIron");
        assertMatches(SIMPLE, "ingotIron|dust*&*Gold", "dustGold");
        assertRejects(SIMPLE, "ingotIron|dust*&*Gold", "dustIron");
    }

    @Test
    public void simpleModeBracketsGroup() {
        assertRejects(SIMPLE, "(ingotIron|dust*)&*Gold", "ingotIron");
        assertMatches(SIMPLE, "(ingotIron|dust*)&*Gold", "dustGold");
        assertMatches(SIMPLE, "(ingot*|dust*)&!*Iron", "ingotGold");
        assertRejects(SIMPLE, "(ingot*|dust*)&!*Iron", "ingotIron");
        assertRejects(SIMPLE, "(ingot*|dust*)&!*Iron", "plateGold");
        assertMatches(SIMPLE, "((ingot*))", "ingotIron");
        assertMatches(SIMPLE, " ( ingot* | ( dust* & *Gold ) ) ", "dustGold");
        assertRejects(SIMPLE, " ( ingot* | ( dust* & *Gold ) ) ", "dustIron");
        assertMatches(SIMPLE, "plate*|(ingot*|dust*)&(*Iron|*Gold)", "dustGold");
        assertRejects(SIMPLE, "plate*|(ingot*|dust*)&(*Iron|*Gold)", "dustTin");
        assertMatches(SIMPLE, "plate*|(ingot*|dust*)&(*Iron|*Gold)", "plateTin");
    }

    @Test
    public void simpleModeNegationAppliesToTheNextOperandOrGroup() {
        assertRejects(SIMPLE, "!(ingot*|dust*)", "dustIron");
        assertMatches(SIMPLE, "!(ingot*|dust*)", "plateIron");
        assertMatches(SIMPLE, "!(ingot*&*Iron)", "ingotGold");
        assertRejects(SIMPLE, "!(ingot*&*Iron)", "ingotIron");
        assertMatches(SIMPLE, "!!ingotIron", "ingotIron");
        assertRejects(SIMPLE, "!!ingotIron", "ingotGold");
        assertMatches(SIMPLE, "! ! (ingotIron)", "ingotIron");
        // ! binds tighter than &
        assertMatches(SIMPLE, "!ingot*&*Iron", "dustIron");
        assertRejects(SIMPLE, "!ingot*&*Iron", "dustGold");
    }

    @Test
    public void simpleModeHasNoRegexFeatures() {
        assertMatches(SIMPLE, "a.b", "a.b");
        assertRejects(SIMPLE, "a.b", "axb");
        assertRejects(SIMPLE, "in.*n", "ingotIron");
        assertMatches(SIMPLE, "in.*n", "in.Iron");
        assertRejects(SIMPLE, "ingotX?Iron", "ingotIron");
        assertRejects(SIMPLE, "ingot[IG]*", "ingotIron");
        assertMatches(SIMPLE, "ingot[IG]*", "ingot[IG]ron");
        assertRejects(SIMPLE, "^ingotIron$", "ingotIron");
        assertRejects(SIMPLE, "ingot+", "ingott");
        assertMatches(SIMPLE, "ingot+", "ingot+");
        assertRejects(SIMPLE, "n{2}*", "nnn");
        assertRejects(SIMPLE, "ingot\\w*", "ingotIron");
        assertMatches(SIMPLE, "a\\Eb*", "a\\Ebc");
        assertRejects(SIMPLE, "\\Qingot", "ingot");
        // would be a broken regex
        assertMatches(SIMPLE, "ingot[", "ingot[");
        assertMatches(SIMPLE, "*{", "ingot{");
    }

    @Test
    public void simpleModeKeepsTextLiteralForEveryPlacementOfStars() {
        // no star, star at the end, at the start, at both ends: plain string tests
        assertRejects(SIMPLE, "a.b", "aXb");
        assertMatches(SIMPLE, "a.b*", "a.bc");
        assertRejects(SIMPLE, "a.b*", "aXbc");
        assertMatches(SIMPLE, "*a.b", "ca.b");
        assertRejects(SIMPLE, "*a.b", "caXb");
        assertMatches(SIMPLE, "*a.b*", "ca.bc");
        assertRejects(SIMPLE, "*a.b*", "caXbc");
        // stars anywhere else: regex with the text between them quoted
        assertMatches(SIMPLE, "a.b*c", "a.bXc");
        assertRejects(SIMPLE, "a.b*c", "aXbXc");
        assertMatches(SIMPLE, "a*b*c", "abc");
        assertMatches(SIMPLE, "a*b*c", "aXbXc");
        assertRejects(SIMPLE, "a*b*c", "aXbXcX");
        assertMatches(SIMPLE, "a**b", "ab");
        assertMatches(SIMPLE, "a**b", "aXXb");
        assertRejects(SIMPLE, "a**b", "aXXbX");
        assertMatches(SIMPLE, "*a.*b", "Xa.Xb");
        assertRejects(SIMPLE, "*a.*b", "XaXXb");
        assertMatches(SIMPLE, "a*.b*", "aX.bX");
        assertRejects(SIMPLE, "a*.b*", "aXXbX");
        // the same text in Mixed mode is a regex fragment, where the dot matches anything
        assertMatches(OreFilterMode.MIXED, "a.b*c", "aXbXc");
    }

    @Test
    public void simpleModeRejectsBrokenSyntax() {
        for (String expression : new String[] { "(ingotIron", "ingotIron)", "((ingotIron)", "(ingotIron))", ")", "(",
                "()", "!", "ingotIron&", "&ingotIron", "ingotIron|", "|ingotIron", "ingotIron&&dustIron",
                "ingotIron||dustIron", "ingotIron&|dustIron", "ingotIron!", "ingot!Iron", "ingotIron (dustIron)",
                "(ingotIron) dustIron", "(ingotIron)(dustIron)", "(ingotIron)!dustIron", "ingotIron&()", "!&ingotIron",
                "&", "|" }) {
            assertInvalid(SIMPLE, expression);
        }
    }

    @Test
    public void simpleModeSaysWhatIsWrongAndWhere() {
        assertSimpleError("(ingotIron", GuiText.OreFilterMissingBracket, 1);
        assertSimpleError("dustIron|!(ingot*&(*Iron|*Gold)", GuiText.OreFilterMissingBracket, 11);
        assertSimpleError("ingotIron)", GuiText.OreFilterUnexpectedBracket, 10);
        assertSimpleError("(ingotIron))|dustIron", GuiText.OreFilterUnexpectedBracket, 12);
        assertSimpleError("ingotIron (dustIron)", GuiText.OreFilterMissingOperator, 11);
        assertSimpleError("(ingotIron)!dustIron", GuiText.OreFilterMissingOperator, 12);
        assertSimpleError("(ingotIron!dustIron)", GuiText.OreFilterMissingOperator, 11);
        assertSimpleError("ingotIron&", GuiText.OreFilterMissingName, 11);
        assertSimpleError("ingotIron&|dustIron", GuiText.OreFilterMissingName, 11);
        assertSimpleError("|ingotIron", GuiText.OreFilterMissingName, 1);
        assertSimpleError("ingotIron|()", GuiText.OreFilterMissingName, 12);
        assertSimpleError("!", GuiText.OreFilterMissingName, 2);
    }

    private static void assertSimpleError(String expression, GuiText reason, int position) {
        try {
            OreFilteredList.makeNameMatcher(expression, SIMPLE);
        } catch (OreFilteredList.SimpleSyntaxException e) {
            assertEquals("reason for \"" + expression + "\"", reason, e.reason);
            assertEquals("position in \"" + expression + "\"", position, e.position);
            return;
        }
        fail("\"" + expression + "\" should be invalid");
    }

    @Test
    public void brokenRegexIsReportedAsAPatternError() {
        for (OreFilterMode mode : new OreFilterMode[] { OreFilterMode.REGEX, OreFilterMode.MIXED }) {
            try {
                OreFilteredList.makeNameMatcher("ingot(Iron", mode);
                fail(mode + " should reject an unclosed group");
            } catch (PatternSyntaxException expected) {}
        }
        // Mixed mode without a trigger character still compiles a multi star operand as regex
        assertInvalid(OreFilterMode.MIXED, "in*{*");
    }

    @Test
    public void validFiltersHaveNoSyntaxError() {
        assertNull(OreFilteredList.getSyntaxError("", SIMPLE));
        assertNull(OreFilteredList.getSyntaxError("(ingot*|dust*)&!*Iron", SIMPLE));
        assertNull(OreFilteredList.getSyntaxError("^(ingot|dust)Iron$", OreFilterMode.REGEX));
        assertNull(OreFilteredList.getSyntaxError("ingot*&!*Iron", OreFilterMode.MIXED));
        assertNull(OreFilteredList.getSyntaxError("^(ingot|dust)Iron$", OreFilterMode.MIXED));
    }

    @Test
    public void blankSimpleFilterIsNoFilter() {
        assertNull(OreFilteredList.makeNameMatcher("  ", SIMPLE));
    }

    // Mixed mode must keep behaving exactly like the filter did before modes existed. LegacyFilter below is that old
    // code, kept as the reference.

    private static final String[] LEGACY_EXPRESSIONS = {
            // every wildcard shape
            "", " ", "*", "**", "***", "ingotIron", "ingot*", "*Iron", "*got*", "in*Iron", "*n*I*", "in*ot*", "a*",
            "*a", "*a*", "**a", "a**", "*a**", "i*n*g*o*t*I*r*o*n",
            // negation
            "!", "!!", "!*", "!ingotIron", "!ingot*", "!*Iron", "!*got*", "!in*Iron", "!!ingotIron", "!!ingot*",
            "! ingotIron", "ingot!Iron",
            // and / or, read left to right
            "ingot*&*Iron", "ingot*|dust*", "ingot*&!*Iron", "!ingot*&!dust*", "!ingot*|!dust*",
            "ingotIron|dustIron&*Iron", "ingotIron&dustIron|*Gold", "ingot*|dust*&*Gold|oreIron",
            "!ingot*&*Iron|dustGold&!*Gold", " ingot* & *Iron ", "ingot * | dust*",
            // odd separators and empty operands
            "&", "|", "&&", "||", "&|", "ingotIron&", "&ingotIron", "|ingotIron", "ingotIron|", "ingotIron&&dustIron",
            "ingotIron||dustIron", "ingotIron&|dustIron", "ingotIron|&dustIron", "ingotIron& &dustIron",
            "ingotIron& |dustIron", "ingotIron&!", "ingotIron|!", "!&ingotIron", "!|ingotIron", "*&ingotIron",
            "!*|ingotIron",
            // regex characters that do not switch to regex mode: literal in most shapes, live in multi star ones
            "ingot.ron", "ingot.*", "*.ron", "*t.r*", "in*.*n", "in*I?on*", "*ingotX?Iron*", "ingotX?Iron", "i*n{2}*",
            "ingot{*", "*{2}", "in*{*", "*?*?", "?in*Ir*", "in*Ir*?", "a.b", "a.b*", "a*.b*c", "in*Ir*{", "{*a*b",
            "in*{2*n", "in*Ir*{0}", "in*Iron|in*{*|dust*", "ore:*", "*:*:*", "in*-*n", "ingot-Iron", "a,b*c*", "a/b",
            // regex mode
            "^ingot", "Iron$", "^ingotIron$", "ingot.+", "(ingot|dust)Iron", "ingot[IG]", "ingot\\w+", "^(?!ingot)",
            "ingot|dust+", "!ingot+", "a&b+", "[^a]+", "^$", "\\bIron", "(", ")", "[", "]", "ingot(", "a\\", "+",
            "ingot++", "$^", "(?i)INGOTIRON", "\\Qingot.\\E", "^.*$", ".+", "\\n", "[\\s\\S]+Iron",
            "^ingot.*\\n?dust", };

    private static final String[][] LEGACY_NAME_SETS = { {}, { "ingotIron" }, { "ingotGold" }, { "dustIron" },
            { "oreIron" }, { "ingot" }, { "Iron" }, { "a" }, { "ab" }, { "a.b" }, { "axb" }, { "a.bc" },
            { "ingot.ron" }, { "ingot{" }, { "{2}" }, { "innn" }, { "ingotXIron" }, { "ore:iron" }, { "a:b:c" },
            { "in-n" }, { "INGOTIRON" }, { "!ingotIron" }, { "ingot!Iron" }, { "ingotIron", "dustIron" },
            { "ingotIron", "ingotGold" }, { "ingotGold", "dustIron" }, { "dustGold", "oreIron" },
            { "ingotIron", "ingotAnyIron", "plateIron" }, { "dustIron", "ingotGold", "oreIron", "a.b" },
            { "ingot", "Iron" }, { "in", "Iron" }, { "ingotIron", "dust" }, { "a", "b" }, { "ingot{", "innn" }, };

    @Test
    public void mixedModeMatchesTheLegacyFilter() {
        for (String expression : LEGACY_EXPRESSIONS) {
            final Predicate<String[]> expected = compileOrNull(() -> LegacyFilter.makeMatcher(expression));
            final Predicate<String[]> actual = compileOrNull(
                    () -> OreFilteredList.makeNameMatcher(expression, OreFilterMode.MIXED));
            assertEquals("is a filter: \"" + expression + "\"", expected != null, actual != null);
            if (expected == null) continue;

            for (String[] names : LEGACY_NAME_SETS) {
                assertEquals(
                        "\"" + expression + "\" on " + String.join(",", names),
                        expected.test(names),
                        actual.test(names));
            }
        }
    }

    private interface Compiler {

        Predicate<String[]> compile();
    }

    /** An empty and an invalid filter both end up as "no filter". */
    private static Predicate<String[]> compileOrNull(Compiler compiler) {
        try {
            return compiler.compile();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The parser as it was before filter modes, working on ore names instead of an ItemStack. */
    private static class LegacyFilter {

        private static final Pattern BOOLEAN_OPERAND_PATTERN = Pattern.compile("[^&|]+");

        static Predicate<String[]> makeMatcher(String f) {
            Predicate<String[]> matcher = null;
            if (notAWildcard(f)) {
                final Predicate<String> test = Pattern.compile(f).asPredicate();
                matcher = (names) -> Stream.of(names).anyMatch(test);
            } else if (!f.isEmpty()) {
                matcher = makeBooleanMatcher(f);
            }
            return matcher;
        }

        static Predicate<String[]> makeBooleanMatcher(String f) {
            Predicate<String[]> matcher = null;
            final Matcher operands = BOOLEAN_OPERAND_PATTERN.matcher(f);
            int endLast = 0;

            while (operands.find()) {
                String filter = operands.group().trim();
                if (filter.isEmpty()) continue;
                boolean negated = filter.startsWith("!");
                if (negated) filter = filter.substring(1);

                final Predicate<String> nameTest = filterToPredicate(filter);
                Predicate<String[]> test = (names) -> Stream.of(names).anyMatch(nameTest);

                if (negated) test = test.negate();

                if (matcher == null) {
                    matcher = test;
                } else {
                    boolean or = f.substring(endLast, operands.start()).contains("|");
                    matcher = or ? matcher.or(test) : matcher.and(test);
                }

                endLast = operands.end();
            }
            return matcher;
        }

        static boolean notAWildcard(String f) {
            return f.contains("\\") || f.contains("^")
                    || f.contains("$")
                    || f.contains("+")
                    || f.contains("(")
                    || f.contains(")")
                    || f.contains("[")
                    || f.contains("]");
        }

        static Predicate<String> filterToPredicate(String filter) {
            int numStars = StringUtils.countMatches(filter, "*");
            if (numStars == filter.length()) {
                return (str) -> true;
            } else if (filter.length() > 2 && filter.startsWith("*") && filter.endsWith("*") && numStars == 2) {
                final String pattern = filter.substring(1, filter.length() - 1);
                return (str) -> str.contains(pattern);
            } else if (filter.length() >= 2 && filter.startsWith("*") && numStars == 1) {
                final String pattern = filter.substring(1);
                return (str) -> str.endsWith(pattern);
            } else if (filter.length() >= 2 && filter.endsWith("*") && numStars == 1) {
                final String pattern = filter.substring(0, filter.length() - 1);
                return (str) -> str.startsWith(pattern);
            } else if (numStars == 0) {
                return (str) -> str.equals(filter);
            } else {
                String filterRegexFragment = filter.replace("*", ".*");
                String regexPattern = "^" + filterRegexFragment + "$";
                final Pattern pattern = Pattern.compile(regexPattern);
                return pattern.asPredicate();
            }
        }
    }
}
