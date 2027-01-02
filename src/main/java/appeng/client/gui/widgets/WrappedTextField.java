package appeng.client.gui.widgets;

import java.util.function.UnaryOperator;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.util.ChatAllowedCharacters;
import net.minecraft.util.EnumChatFormatting;

import org.lwjgl.input.Keyboard;

import appeng.core.localization.ColorUtils;

/** Displays one editable string across multiple rows without inserting line breaks. */
public class WrappedTextField extends MEGuiTextField {

    private static final int PAD = 3;
    private static final int LINE = 10;

    private final FontRenderer font = Minecraft.getMinecraft().fontRenderer;
    private final GuiScrollbar scroll;
    private final UnaryOperator<String> format;
    private final int visibleRows;
    private WrappedText lines;
    private String[] display;
    private int preferredX = -1;
    private int caretRow;

    public WrappedTextField(int width, int height, GuiScrollbar scroll, UnaryOperator<String> format) {
        super(width, height);
        this.scroll = scroll;
        this.format = format;
        visibleRows = (height - 2 * PAD) / LINE;
        reflow();
    }

    private void reflow() {
        String text = getText();
        lines = new WrappedText(text, w - 2 * PAD - 1, c -> font.getCharWidth((char) c));
        scroll.setRange(0, Math.max(0, lines.rows() - visibleRows), 1);
        display = new String[lines.rows()];
        String styled = format.apply(text);
        boolean hasColors = text.indexOf('\u00a7') < 0
                && text.equals(EnumChatFormatting.getTextWithoutFormattingCodes(styled));
        if (!hasColors) styled = text;
        int pos = 0;
        for (int row = 0; row < lines.rows(); row++) {
            int begin = pos;
            for (int i = lines.start(row); i < lines.start(row + 1); i++) {
                while (hasColors && styled.charAt(pos) == '\u00a7') pos += 2;
                pos++;
            }
            display[row] = styled.substring(begin, pos);
        }
        preferredX = -1;
        revealCaret();
    }

    private void revealCaret() {
        revealCaret(lines.rowAt(field.getSelectionEnd()));
    }

    private void revealCaret(int row) {
        caretRow = row;
        int top = scroll.getCurrentScroll();
        if (row < top) scroll.setCurrentScroll(row);
        else if (row >= top + visibleRows) scroll.setCurrentScroll(row - visibleRows + 1);
    }

    @Override
    public void setText(String text, boolean ignoreTrigger) {
        String old = getText();
        super.setText(text, true);
        reflow();
        if (!ignoreTrigger && !old.equals(getText())) onTextChange(old);
    }

    @Override
    public void setCursorPositionEnd() {
        super.setCursorPositionEnd();
        revealCaret();
    }

    private void move(int offset, boolean select) {
        move(offset, select, lines.rowAt(Math.max(0, offset)));
    }

    private void move(int offset, boolean select, int row) {
        if (select) field.setSelectionPos(offset);
        else field.setCursorPosition(offset);
        // A wrap boundary belongs to both the end of one row and the start of the next.
        revealCaret(row);
    }

    public void placeCursor(int mouseX, int mouseY, boolean select) {
        setFocused(true);
        preferredX = -1;
        int row = scroll.getCurrentScroll() + Math.floorDiv(mouseY - y - PAD, LINE);
        if (mouseY >= y && mouseY < y + h) {
            row = Math.max(scroll.getCurrentScroll(), Math.min(row, scroll.getCurrentScroll() + visibleRows - 1));
        }
        row = Math.max(0, Math.min(row, lines.rows() - 1));
        move(lines.offsetAt(row, mouseX - x - PAD), select, row);
    }

    @Override
    public boolean textboxKeyTyped(char character, int key) {
        if (!isFocused()) return false;
        int caret = field.getSelectionEnd();
        int row = caretRow;
        boolean shift = GuiScreen.isShiftKeyDown();
        boolean ctrl = GuiScreen.isCtrlKeyDown();
        if (key == Keyboard.KEY_UP || key == Keyboard.KEY_DOWN
                || key == Keyboard.KEY_PRIOR
                || key == Keyboard.KEY_NEXT) {
            if (preferredX < 0) preferredX = lines.xAt(row, caret);
            int delta = switch (key) {
                case Keyboard.KEY_UP -> -1;
                case Keyboard.KEY_DOWN -> 1;
                case Keyboard.KEY_PRIOR -> -visibleRows;
                default -> visibleRows;
            };
            int target = Math.max(0, Math.min(row + delta, lines.rows() - 1));
            move(lines.offsetAt(target, preferredX), shift, target);
            return true;
        }
        preferredX = -1;
        String old = getText();
        if (key == Keyboard.KEY_HOME || key == Keyboard.KEY_END) {
            boolean home = key == Keyboard.KEY_HOME;
            if (ctrl) move(home ? 0 : old.length(), shift);
            else move(home ? lines.start(row) : lines.start(row + 1), shift, row);
            return true;
        }
        if (key == Keyboard.KEY_LEFT || key == Keyboard.KEY_RIGHT) {
            int direction = key == Keyboard.KEY_LEFT ? -1 : 1;
            int anchor = field.getCursorPosition();
            if (!shift && !ctrl && anchor != caret) {
                move(direction < 0 ? Math.min(anchor, caret) : Math.max(anchor, caret), false);
            } else {
                move(ctrl ? field.getNthWordFromPos(direction, caret) : caret + direction, shift);
            }
            return true;
        }
        if (ctrl && key == Keyboard.KEY_A) {
            field.setCursorPositionZero();
            field.setSelectionPos(old.length());
        } else if (ctrl && (key == Keyboard.KEY_C || key == Keyboard.KEY_X)) {
            if (!field.getSelectedText().isEmpty()) {
                GuiScreen.setClipboardString(field.getSelectedText());
                if (key == Keyboard.KEY_X) field.writeText("");
            }
        } else {
            boolean paste = ctrl && key == Keyboard.KEY_V;
            // Vanilla only credits the full selection length when the anchor comes first.
            if (caret < field.getCursorPosition() && (paste || ChatAllowedCharacters.isAllowedCharacter(character))) {
                int end = field.getCursorPosition();
                field.setCursorPosition(caret);
                field.setSelectionPos(end);
            }
            if (paste) {
                String input = clipboardText();
                if (!input.isEmpty()) field.writeText(input);
            } else if (!field.textboxKeyTyped(character, key)) {
                return false;
            }
        }
        if (!old.equals(getText())) {
            reflow();
            onTextChange(old);
        } else revealCaret();
        return true;
    }

    public static String clipboardText() {
        return ChatAllowedCharacters.filerAllowedCharacters(
                GuiScreen.getClipboardString().replace("\r\n", "\n").replace('\r', '\n').replace("\n", " | "));
    }

    @Override
    public void drawTextBox() {
        int anchor = field.getCursorPosition();
        int caret = field.getSelectionEnd();
        int top = scroll.getCurrentScroll();
        int left = x + PAD;
        for (int row = top; row < Math.min(lines.rows(), top + visibleRows); row++) {
            int lineY = y + PAD + (row - top) * LINE;
            int from = Math.max(lines.start(row), Math.min(anchor, caret));
            int to = Math.min(lines.start(row + 1), Math.max(anchor, caret));
            if (from < to) {
                Gui.drawRect(
                        left + lines.xAt(row, from),
                        lineY - 1,
                        left + lines.xAt(row, to),
                        lineY + LINE - 1,
                        ColorUtils.oreFilterSelection.getColor());
            }
            font.drawString(display[row], left, lineY, ColorUtils.searchboxText.getColor());
            if (isFocused() && row == caretRow && Minecraft.getSystemTime() / 500 % 2 == 0) {
                int cursorX = left + lines.xAt(row, caret);
                Gui.drawRect(cursorX, lineY - 1, cursorX + 1, lineY + LINE - 1, ColorUtils.oreFilterCaret.getColor());
            }
        }
    }
}
