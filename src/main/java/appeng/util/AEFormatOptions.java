package appeng.util;

import java.math.RoundingMode;

import com.gtnewhorizon.gtnhlib.util.numberformatting.options.CompactOptions;
import com.gtnewhorizon.gtnhlib.util.numberformatting.options.FormatOptions;

/**
 * Shared GTNHLib options, so compact numbers look the same everywhere in AE. Pass them to
 * {@code NumberFormatUtil.formatNumberCompact}. Don't change them at runtime, they're shared.
 */
public final class AEFormatOptions {

    /**
     * The normal compact amount: exact up to 9,999, then one decimal (12.3K, 456.7K, 1.2M), and T and Q past a
     * trillion. Never rounds up, so a count never shows more than there is. Fluids in slots look the same up to a
     * trillion.
     */
    public static final CompactOptions COMPACT = new CompactOptions().setCompactThreshold(10_000).setDecimalPlaces(1)
            .setRoundingMode(RoundingMode.DOWN).disableExponentialFormatting();

    /**
     * For tight spots like the large terminal font: exact up to 999, then 1K, 12K, 999K, 1M, and T and Q past a
     * trillion. No decimals, like AE's old 3 character form.
     */
    public static final CompactOptions COMPACT_SHORT = new CompactOptions().setCompactThreshold(1_000)
            .setDecimalPlaces(0).setRoundingMode(RoundingMode.DOWN).disableExponentialFormatting();

    /**
     * Two decimals and K, M, B from 1,000, for power and rates.
     */
    public static final CompactOptions COMPACT_TWO_DECIMALS = new CompactOptions().setCompactThreshold(1_000)
            .setDecimalPlaces(2).setRoundingMode(RoundingMode.HALF_EVEN).disableExponentialFormatting();

    /**
     * One decimal place, for rates and short durations where 2 would be noise.
     */
    public static final FormatOptions ONE_DECIMAL = new FormatOptions().setDecimalPlaces(1);

    private AEFormatOptions() {}
}
