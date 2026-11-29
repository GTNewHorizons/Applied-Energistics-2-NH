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
import java.util.stream.Stream;

import org.apache.commons.lang3.StringUtils;
import org.junit.Test;

import appeng.api.config.OreFilterMode;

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
