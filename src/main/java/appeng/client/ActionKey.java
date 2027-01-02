package appeng.client;

import org.lwjgl.input.Keyboard;

public enum ActionKey {

    TOGGLE_FOCUS(Keyboard.KEY_NONE),

    SEARCH_CONNECTED_INVENTORIES(Keyboard.KEY_NONE),

    PICK_BLOCK(Keyboard.KEY_NONE),

    CRAFT_FROM_NEI(-98), // Mouse button 2, offset by -100 in Minecraft key bindings.

    OPEN_PORTABLE_CELL_WORKBENCH(Keyboard.KEY_NONE),

    LOCATE_ITEM_FLOW(Keyboard.KEY_NONE),

    CYCLE_CONTROLLER_ANIMATION(Keyboard.KEY_NONE);

    private final int defaultKey;

    ActionKey(int defaultKey) {
        this.defaultKey = defaultKey;
    }

    public String getTranslationKey() {
        return "key." + this.name().toLowerCase() + ".desc";
    }

    public int getDefaultKey() {
        return this.defaultKey;
    }
}
