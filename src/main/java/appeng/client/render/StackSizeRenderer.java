package appeng.client.render;

import net.minecraft.client.gui.FontRenderer;

import org.lwjgl.opengl.GL11;

import com.gtnewhorizon.gtnhlib.util.numberformatting.NumberFormatUtil;

import appeng.api.config.TerminalFontSize;
import appeng.api.storage.data.IAEStack;
import appeng.util.AEFormatOptions;

public class StackSizeRenderer {

    public static void drawStackSize(int offsetX, int offsetY, long stackSize, FontRenderer font,
            TerminalFontSize fontSize) {
        drawStackSize(offsetX, offsetY, getToBeRenderedStackSize(stackSize, fontSize), font, fontSize);
    }

    /**
     * Like {@link #drawStackSize(int, int, long, FontRenderer, TerminalFontSize)}, but a fluid gets
     * {@link #getToBeRenderedStackSize(IAEStack, long, TerminalFontSize)}.
     */
    public static void drawStackSize(int offsetX, int offsetY, IAEStack<?> stack, long stackSize, FontRenderer font,
            TerminalFontSize fontSize) {
        drawStackSize(offsetX, offsetY, getToBeRenderedStackSize(stack, stackSize, fontSize), font, fontSize);
    }

    public static void drawStackSize(int offsetX, int offsetY, String customText, FontRenderer font,
            TerminalFontSize fontSize) {
        float scale = 1.0f;
        float shiftX = 0f;
        float shiftY = 0f;

        if (fontSize == TerminalFontSize.LARGE && customText.length() > 3) {
            fontSize = TerminalFontSize.DYNAMIC;
        }

        if (fontSize == TerminalFontSize.SMALL) {
            scale = 0.5f;
            shiftX = 2;
            shiftY = 1;
        } else if (fontSize == TerminalFontSize.LARGE) {
            scale = 0.85f;
        } else if (fontSize == TerminalFontSize.DYNAMIC) {
            if (customText.length() == 3) {
                scale = 0.786f;
                shiftX = 0.5f;
            } else if (customText.length() == 4) {
                scale = 0.644f;
                shiftX = 1f;
                shiftY = 0.5f;
            } else if (customText.length() > 4) {
                scale = 0.5f;
                shiftX = 2;
                shiftY = 1;
            } else {
                scale = 0.85f;
            }
        }

        if (scale == 1.0f) {
            font.drawStringWithShadow(
                    customText,
                    offsetX + 16 + 1 - font.getStringWidth(customText),
                    offsetY + 16 - 7,
                    16777215);
        } else {
            final float inverseScaleFactor = 1.0f / scale;
            GL11.glScaled(scale, scale, scale);

            // 456.7K is as wide as the slot, so text that would stick out on the left loses the gap on the right
            final float width = font.getStringWidth(customText) * scale;
            final float left = Math
                    .max(offsetX - shiftX + 16.0f + 1.0f - width, Math.min(offsetX, offsetX + 16.0f - width));
            final int X = (int) (left * inverseScaleFactor);
            final int Y = (int) (((float) offsetY - shiftY + 16.0f - 7.0f * scale) * inverseScaleFactor);

            font.drawStringWithShadow(customText, X, Y, 16777215);

            GL11.glScaled(inverseScaleFactor, inverseScaleFactor, inverseScaleFactor);
        }
    }

    public static String getToBeRenderedStackSize(final long originalSize, TerminalFontSize fontSize) {
        if (fontSize == TerminalFontSize.LARGE) {
            return NumberFormatUtil.formatNumberCompact(originalSize, AEFormatOptions.COMPACT_SHORT);
        } else {
            return NumberFormatUtil.formatNumberCompact(originalSize, AEFormatOptions.COMPACT);
        }
    }

    /**
     * Fluids use GTNHLib's shared slot amount so they look the same as in every other mod: no unit unless the player
     * turns it on, and short enough for half scale. Anything else goes through
     * {@link #getToBeRenderedStackSize(long, TerminalFontSize)}.
     */
    public static String getToBeRenderedStackSize(final IAEStack<?> stack, final long originalSize,
            TerminalFontSize fontSize) {
        if (stack != null && stack.isFluid()) {
            return NumberFormatUtil.formatFluidSlotAmount(originalSize);
        }
        return getToBeRenderedStackSize(originalSize, fontSize);
    }
}
