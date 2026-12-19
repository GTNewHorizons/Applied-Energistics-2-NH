package appeng.client.gui.widgets;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.IntUnaryOperator;

/** Maps visual rows and pixel positions to offsets in a single string. */
final class WrappedText {

    private final List<Integer> starts = new ArrayList<>();
    private final int[] pixels;

    WrappedText(String text, int width, IntUnaryOperator charWidth) {
        pixels = new int[text.length() + 1];
        starts.add(0);
        int start = 0;
        for (int i = 0; i < text.length(); i++) {
            pixels[i + 1] = pixels[i] + Math.max(0, charWidth.applyAsInt(text.charAt(i)));
            if (i > start && pixels[i + 1] - pixels[start] > width) {
                starts.add(i);
                start = i;
            }
        }
    }

    int rows() {
        return starts.size();
    }

    int start(int row) {
        return row == rows() ? pixels.length - 1 : starts.get(row);
    }

    int rowAt(int offset) {
        int index = Collections.binarySearch(starts, offset);
        return index >= 0 ? index : -index - 2;
    }

    int xAt(int row, int offset) {
        return pixels[offset] - pixels[start(row)];
    }

    int offsetAt(int row, int x) {
        int end = start(row + 1);
        for (int i = start(row); i < end; i++) {
            if (2 * x < xAt(row, i) + xAt(row, i + 1)) return i;
        }
        return end;
    }
}
