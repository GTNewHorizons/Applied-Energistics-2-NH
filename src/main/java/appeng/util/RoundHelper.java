package appeng.util;

import com.gtnewhorizon.gtnhlib.util.numberformatting.NumberFormatUtil;
import com.gtnewhorizon.gtnhlib.util.numberformatting.options.FormatOptions;

public class RoundHelper {

    /**
     * Rounds to n decimal places and drops trailing zeros (50.0 shows as 50). Anything that rounds to 0 shows as
     * "<0.01" (for n = 2) instead.
     *
     * @param number Number to round
     * @param n      Decimal places
     * @return String with rounded number
     */
    public static String toRoundedFormattedForm(float number, int n) {
        final FormatOptions options = new FormatOptions().setDecimalPlaces(n);
        final double roundedNumber = Math.round(number * Math.pow(10, n)) / Math.pow(10, n);
        final double precision = 1 / Math.pow(10, n);
        if (roundedNumber < precision) {
            return "<" + NumberFormatUtil.formatNumber(precision, options);
        }

        return NumberFormatUtil.formatNumber(roundedNumber, options);
    }
}
