package appeng.util;

import java.math.RoundingMode;

import com.gtnewhorizon.gtnhlib.util.numberformatting.options.CompactOptions;
import com.gtnewhorizon.gtnhlib.util.numberformatting.options.FormatOptions;

/**
 * Shared GTNHLib options, so compact numbers look the same everywhere in AE. Pass them to
 * {@code NumberFormatUtil.formatNumberCompact}. Don't change them at runtime, they're shared.
 */
public final class AEFormatOptions {

    private static final CompactOptions COMPACT_ONE_DECIMAL = new CompactOptions().setCompactThreshold(10_000)
            .setDecimalPlaces(1).setRoundingMode(RoundingMode.DOWN).disableExponentialFormatting();
    private static final CompactOptions COMPACT_NO_DECIMALS = new CompactOptions().setCompactThreshold(10_000)
            .setDecimalPlaces(0).setRoundingMode(RoundingMode.DOWN).disableExponentialFormatting();

    /**
     * For tight spots like the large terminal font: exact up to 999, then 1K, 12K, 999K, 1M, and T and Q past a
     * trillion. No decimals, like AE's old 3 character form.
     */
    public static final CompactOptions COMPACT_SHORT = new CompactOptions().setCompactThreshold(1_000)
            .setDecimalPlaces(0).setRoundingMode(RoundingMode.DOWN).disableExponentialFormatting();

    /**
     * One decimal place, for rates and short durations where 2 would be noise.
     */
    public static final FormatOptions ONE_DECIMAL = new FormatOptions().setDecimalPlaces(1);

    private AEFormatOptions() {}

    /**
     * Compact options for {@code value}, with the precision AE's old 4 character form had: exact up to 9,999, then one
     * decimal while the leading part is a single digit (1.2M, 4.5Q) and none from 10 up (12K, 456K, 999M). Never rounds
     * up, so a count never shows more than there is. Exponential is off, since 4.5e15 is too wide for a slot where 4.5Q
     * fits.
     */
    public static CompactOptions compactFor(final double value) {
        double lead = Math.abs(value);
        // GTNHLib's suffixes stop at Q, so stop dividing there too
        for (int i = 0; i < 5 && lead >= 1_000; i++) {
            lead /= 1_000;
        }
        return lead < 10 ? COMPACT_ONE_DECIMAL : COMPACT_NO_DECIMALS;
    }
}
