package appeng.client.input;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import com.blamejared.controlling.api.ComboModifier;
import com.blamejared.controlling.api.ControllingApi;

import cpw.mods.fml.common.Loader;

public final class KeyBindingHelper {

    private static final int MOUSE_BUTTON_OFFSET = -100;
    private static final boolean CONTROLLING_LOADED = Loader.isModLoaded("controlling");

    private KeyBindingHelper() {}

    public static boolean matchesKey(KeyBinding keyBinding, int keyCode) {
        return !Keyboard.isRepeatEvent() && matches(keyBinding, keyCode);
    }

    public static boolean matchesMouse(KeyBinding keyBinding, int button) {
        return matches(keyBinding, toInputCode(button));
    }

    /**
     * @param inputCode a keyboard key code, or a mouse button shifted by -100 as in {@link KeyBinding#getKeyCode()}
     */
    public static boolean matches(KeyBinding keyBinding, int inputCode) {
        return inputCode != Keyboard.KEY_NONE && keyBinding.getKeyCode() == inputCode
                && isModifierSatisfied(keyBinding);
    }

    public static boolean isDown(KeyBinding keyBinding) {
        final int keyCode = keyBinding.getKeyCode();
        return keyCode != Keyboard.KEY_NONE && isInputDown(keyCode) && isModifierSatisfied(keyBinding);
    }

    public static String getDisplayName(KeyBinding keyBinding) {
        final String keyName = GameSettings.getKeyDisplayString(keyBinding.getKeyCode());
        if (!CONTROLLING_LOADED || keyBinding.getKeyCode() == Keyboard.KEY_NONE) {
            return keyName;
        }
        return Controlling.getDisplayName(keyBinding, keyName);
    }

    public static int toInputCode(int mouseButton) {
        return mouseButton + MOUSE_BUTTON_OFFSET;
    }

    private static boolean isInputDown(int inputCode) {
        return inputCode < 0 ? Mouse.isButtonDown(inputCode - MOUSE_BUTTON_OFFSET) : Keyboard.isKeyDown(inputCode);
    }

    private static boolean isModifierSatisfied(KeyBinding keyBinding) {
        return !CONTROLLING_LOADED || Controlling.isModifierSatisfied(keyBinding);
    }

    private static final class Controlling {

        static boolean isModifierSatisfied(KeyBinding keyBinding) {
            final ComboModifier modifier = ControllingApi.getComboModifier(keyBinding);
            if (modifier != ComboModifier.NONE) {
                return isDown(modifier);
            }
            for (KeyBinding other : Minecraft.getMinecraft().gameSettings.keyBindings) {
                if (other != keyBinding && other.getKeyCode() == keyBinding.getKeyCode()
                        && isDown(ControllingApi.getComboModifier(other))) {
                    return false;
                }
            }
            return true;
        }

        static String getDisplayName(KeyBinding keyBinding, String keyName) {
            return switch (ControllingApi.getComboModifier(keyBinding)) {
                case CONTROL -> "Ctrl + " + keyName;
                case SHIFT -> "Shift + " + keyName;
                case ALT -> "Alt + " + keyName;
                case NONE -> keyName;
            };
        }

        private static boolean isDown(ComboModifier modifier) {
            return switch (modifier) {
                case CONTROL -> Keyboard.isKeyDown(Keyboard.KEY_LCONTROL) || Keyboard.isKeyDown(Keyboard.KEY_RCONTROL);
                case SHIFT -> Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT);
                case ALT -> Keyboard.isKeyDown(Keyboard.KEY_LMENU) || Keyboard.isKeyDown(Keyboard.KEY_RMENU);
                case NONE -> false;
            };
        }
    }
}
