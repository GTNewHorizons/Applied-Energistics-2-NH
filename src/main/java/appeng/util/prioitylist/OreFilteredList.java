package appeng.util.prioitylist;

import java.util.Map;
import java.util.StringJoiner;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;
import net.minecraftforge.oredict.OreDictionary;

import org.apache.commons.lang3.StringUtils;

import appeng.api.config.OreFilterMode;
import appeng.api.storage.data.IAEItemStack;
import appeng.core.AELog;
import appeng.core.localization.GuiText;
import codechicken.nei.FormattedTextField.TextFormatter;
import cpw.mods.fml.common.Optional;

public class OreFilteredList implements IPartitionList<IAEItemStack> {

    private static final Pattern BOOLEAN_OPERAND_PATTERN = Pattern.compile("[^&|]+");

    @Optional.Interface(modid = "NotEnoughItems", iface = "codechicken.nei.FormattedTextField.TextFormatter")
    public static class OreFilterTextFormatter implements TextFormatter {

        private final Supplier<OreFilterMode> mode;

        /**
         * Mixed mode colouring, for callers that have no mode setting.
         */
        public OreFilterTextFormatter() {
            this(() -> OreFilterMode.MIXED);
        }

        public OreFilterTextFormatter(Supplier<OreFilterMode> mode) {
            this.mode = mode;
        }

        public String format(String text) {
            final OreFilterMode mode = this.mode.get();

            if (mode == OreFilterMode.SIMPLE) {
                final StringBuilder formattedText = new StringBuilder();
                for (int i = 0; i < text.length(); i++) {
                    final char c = text.charAt(i);
                    final EnumChatFormatting color = switch (c) {
                        case '!' -> EnumChatFormatting.RED;
                        case '*' -> EnumChatFormatting.AQUA;
                        case '&', '|' -> EnumChatFormatting.GRAY;
                        case '(', ')' -> EnumChatFormatting.GOLD;
                        default -> null;
                    };
                    if (color == null) formattedText.append(c);
                    else formattedText.append(color).append(c).append(EnumChatFormatting.RESET);
                }
                return formattedText.toString();
            } else if (mode == OreFilterMode.REGEX || notAWildcard(text)) {
                return text.replaceAll(
                        "([" + Pattern.quote("^$+()[].*?|:{}\\") + "])",
                        EnumChatFormatting.AQUA + "$1" + EnumChatFormatting.RESET);
            } else if (!text.isEmpty()) {
                final String[] parts = text.split("\\|");
                StringJoiner formattedText = new StringJoiner(EnumChatFormatting.GRAY + "|" + EnumChatFormatting.RESET);

                for (String filterText : parts) {
                    formattedText.add(formatRules(filterText));
                }

                if (text.endsWith("|")) {
                    formattedText.add("");
                }

                return formattedText.toString();
            }

            return text;
        }

        private String formatRules(String text) {
            final String[] parts = text.split("\\&");
            StringJoiner formattedText = new StringJoiner(EnumChatFormatting.GRAY + "&" + EnumChatFormatting.RESET);

            for (String filterText : parts) {
                formattedText.add(formatPattern(filterText));
            }

            if (text.endsWith("&")) {
                formattedText.add("");
            }

            return formattedText.toString();
        }

        private String formatPattern(String filter) {
            final Matcher filterMatcher = Pattern.compile("(\\s*)(!*)(.*)").matcher(filter);

            if (filterMatcher.find()) {
                StringBuilder formattedPart = new StringBuilder();
                formattedPart.append(filterMatcher.group(1));

                if ("!".equals(filterMatcher.group(2))) {
                    formattedPart.append(EnumChatFormatting.RED + "!" + EnumChatFormatting.RESET);
                }

                formattedPart.append(
                        filterMatcher.group(3).replace("*", EnumChatFormatting.AQUA + "*" + EnumChatFormatting.RESET));
                return formattedPart.toString();
            }

            return filter;
        }
    }

    private final Predicate<IAEItemStack> filterPredicate;

    /**
     * Mixed mode filter, for callers that have no mode setting.
     */
    public OreFilteredList(String filter) {
        this(filter, OreFilterMode.MIXED);
    }

    public OreFilteredList(String filter, OreFilterMode mode) {
        filterPredicate = makeFilter(filter.trim(), mode);
    }

    @Override
    public boolean isListed(final IAEItemStack input) {
        return filterPredicate != null && filterPredicate.test(input);
    }

    @Override
    public boolean isEmpty() {
        return this.filterPredicate == null;
    }

    @Override
    public Iterable<IAEItemStack> getItems() {
        return null;
    }

    /**
     * Mixed mode filter, for callers that have no mode setting.
     */
    public static Predicate<IAEItemStack> makeFilter(String f) {
        return makeFilter(f, OreFilterMode.MIXED);
    }

    public static Predicate<IAEItemStack> makeFilter(String f, OreFilterMode mode) {
        try {
            final Predicate<String[]> matcher = makeNameMatcher(f, mode);
            if (matcher == null) return null;
            return new OreListMatcher((is) -> is != null && matcher.test(oreNames(is)));
        } catch (Exception ex) {
            AELog.debug(ex);
            return null;
        }
    }

    /**
     * @return null if the filter is valid or empty, otherwise the reason it is not, for showing to the player
     */
    public static String getSyntaxError(String f, OreFilterMode mode) {
        try {
            makeNameMatcher(f, mode);
            return null;
        } catch (SimpleSyntaxException e) {
            return e.reason.getLocal(e.position);
        } catch (PatternSyntaxException e) {
            // The index only means something to the player if the text they typed is the regex itself.
            final boolean textIsRegex = mode == OreFilterMode.REGEX || mode == OreFilterMode.MIXED && notAWildcard(f);
            return textIsRegex && e.getIndex() >= 0
                    ? GuiText.OreFilterInvalidRegexAt.getLocal(e.getIndex() + 1, e.getDescription())
                    : GuiText.OreFilterInvalidRegex.getLocal(e.getDescription());
        } catch (RuntimeException e) {
            return GuiText.OreFilterInvalidRegex.getLocal(String.valueOf(e.getMessage()));
        }
    }

    /** Why a Simple mode filter does not parse. */
    static class SimpleSyntaxException extends IllegalArgumentException {

        final GuiText reason;
        /** Counted from 1. */
        final int position;

        SimpleSyntaxException(GuiText reason, int index) {
            super(reason + " at position " + (index + 1));
            this.reason = reason;
            this.position = index + 1;
        }
    }

    private static String[] oreNames(ItemStack is) {
        return IntStream.of(OreDictionary.getOreIDs(is)).mapToObj(OreDictionary::getOreName).toArray(String[]::new);
    }

    /**
     * @return a test over all ore names of one item, or null if the filter is empty
     * @throws RuntimeException if the filter is not valid in the given mode
     */
    static Predicate<String[]> makeNameMatcher(String f, OreFilterMode mode) {
        if (f.isEmpty()) return null;
        if (mode == OreFilterMode.REGEX || mode == OreFilterMode.MIXED && notAWildcard(f)) {
            final Predicate<String> test = Pattern.compile(f).asPredicate();
            return (names) -> Stream.of(names).anyMatch(test);
        }
        if (mode == OreFilterMode.MIXED) {
            return makeBooleanMatcher(f, OreFilteredList::filterToNamesPredicate);
        }
        final String regex = simpleToRegex(f);
        return regex == null ? null : joinedNamesMatcher(regex);
    }

    // The simplified syntax compiles to one regex that is run once against all ore names of an item, joined with line
    // breaks. Every operand becomes a lookahead that searches the lines for a matching name, so "and" is two lookaheads
    // in a row, "or" is an alternation of them and "not" is a negative lookahead.

    private static Predicate<String[]> joinedNamesMatcher(String regex) {
        final Pattern pattern = Pattern.compile(regex, Pattern.MULTILINE | Pattern.UNIX_LINES);
        return (names) -> pattern.matcher(String.join("\n", names)).lookingAt();
    }

    /**
     * @param nameRegex regex for one whole ore name
     */
    private static String anyNameMatches(String nameRegex) {
        return "(?=(?s:.*)^" + nameRegex + "$)";
    }

    /**
     * Regex for one whole ore name where {@code *} is a wildcard and every other character is literal.
     */
    private static String wildcardToRegex(String filter) {
        if (StringUtils.countMatches(filter, "*") == filter.length()) {
            return ".+";
        }
        final StringBuilder regex = new StringBuilder();
        for (String literal : StringUtils.splitPreserveAllTokens(filter, '*')) {
            if (!literal.isEmpty()) regex.append(Pattern.quote(literal));
            regex.append(".*");
        }
        regex.setLength(regex.length() - 2);
        return regex.toString();
    }

    /**
     * Simple mode: {@code or := and ('|' and)*}, {@code and := unary ('&' unary)*},
     * {@code unary := '!' unary | '(' or ')' | name}. A name is any other text, with {@code *} as wildcard.
     *
     * @return null if the text is blank
     */
    private static String simpleToRegex(String f) {
        if (f.trim().isEmpty()) return null;
        final int[] pos = { 0 };
        final String regex = simpleOr(f, pos);
        if (pos[0] < f.length()) {
            // simpleOr only stops early at something that cannot continue an expression
            throw new SimpleSyntaxException(
                    f.charAt(pos[0]) == ')' ? GuiText.OreFilterUnexpectedBracket : GuiText.OreFilterMissingOperator,
                    pos[0]);
        }
        return regex;
    }

    private static String simpleOr(String f, int[] pos) {
        String regex = simpleAnd(f, pos);
        boolean alternation = false;
        while (pos[0] < f.length() && f.charAt(pos[0]) == '|') {
            pos[0]++;
            regex += "|" + simpleAnd(f, pos);
            alternation = true;
        }
        return alternation ? "(?:" + regex + ")" : regex;
    }

    private static String simpleAnd(String f, int[] pos) {
        String regex = simpleUnary(f, pos);
        while (pos[0] < f.length() && f.charAt(pos[0]) == '&') {
            pos[0]++;
            regex += simpleUnary(f, pos);
        }
        return regex;
    }

    private static String simpleUnary(String f, int[] pos) {
        skipSpaces(f, pos);
        final char c = pos[0] < f.length() ? f.charAt(pos[0]) : 0;
        if (c == '!') {
            pos[0]++;
            return "(?!" + simpleUnary(f, pos) + ")";
        }
        if (c == '(') {
            final int open = pos[0]++;
            final String regex = simpleOr(f, pos);
            if (pos[0] >= f.length()) {
                throw new SimpleSyntaxException(GuiText.OreFilterMissingBracket, open);
            }
            if (f.charAt(pos[0]) != ')') {
                throw new SimpleSyntaxException(GuiText.OreFilterMissingOperator, pos[0]);
            }
            pos[0]++;
            skipSpaces(f, pos);
            return regex;
        }
        final int start = pos[0];
        while (pos[0] < f.length() && "!&|()".indexOf(f.charAt(pos[0])) < 0) pos[0]++;
        final String name = f.substring(start, pos[0]).trim();
        if (name.isEmpty()) {
            throw new SimpleSyntaxException(GuiText.OreFilterMissingName, start);
        }
        return anyNameMatches(wildcardToRegex(name));
    }

    private static void skipSpaces(String f, int[] pos) {
        while (pos[0] < f.length() && Character.isWhitespace(f.charAt(pos[0]))) pos[0]++;
    }

    static <T> Predicate<T> makeBooleanMatcher(String f, Function<String, Predicate<T>> predicateFactory) {
        Predicate<T> matcher = null;
        final Matcher operands = BOOLEAN_OPERAND_PATTERN.matcher(f);
        int endLast = 0;

        while (operands.find()) {
            String filter = operands.group().trim();
            if (filter.isEmpty()) continue;
            boolean negated = filter.startsWith("!");
            if (negated) filter = filter.substring(1);

            Predicate<T> test = predicateFactory.apply(filter);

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

    private static class OreListMatcher implements Predicate<IAEItemStack> {

        final Map<ItemRef, Boolean> cache = new ConcurrentHashMap<>();
        final Predicate<ItemStack> matcher;

        public OreListMatcher(Predicate<ItemStack> matcher) {
            this.matcher = matcher;
        }

        public boolean test(IAEItemStack t) {
            if (t == null) return false;
            return cache.compute(new ItemRef(t), (k, v) -> (v != null) ? v : matcher.test(t.getItemStack()));
        }
    }

    private static boolean notAWildcard(String f) {
        return f.contains("\\") || f.contains("^")
                || f.contains("$")
                || f.contains("+")
                || f.contains("(")
                || f.contains(")")
                || f.contains("[")
                || f.contains("]");
    }

    private static class ItemRef {

        private final Item ref;
        private final int damage;
        private final int hash;

        ItemRef(final IAEItemStack stack) {
            this.ref = stack.getItem();
            this.damage = stack.getItem().isDamageable() ? 0 : stack.getItemDamage();
            this.hash = this.ref.hashCode() ^ this.damage;
        }

        @Override
        public int hashCode() {
            return this.hash;
        }

        @Override
        public boolean equals(final Object obj) {
            if (obj == null || this.getClass() != obj.getClass()) return false;
            final ItemRef other = (ItemRef) obj;
            return this.damage == other.damage && this.ref == other.ref;
        }

        @Override
        public String toString() {
            return "ItemRef [ref=" + this.ref
                    .getUnlocalizedName() + ", damage=" + this.damage + ", hash=" + this.hash + ']';
        }
    }

    private static Predicate<String[]> filterToNamesPredicate(String filter) {
        final Predicate<String> test = filterToPredicate(filter);
        return (names) -> Stream.of(names).anyMatch(test);
    }

    private static Predicate<String> filterToPredicate(String filter) {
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
