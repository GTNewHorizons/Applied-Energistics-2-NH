package thaumicenergistics.common.parts;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.util.ForgeDirection;

import org.junit.Test;

public class PartVisInterfaceTest {

    @Test
    public void preservesLegacyLinkWithoutWritingProviderFlag() {
        NBTTagCompound source = new NBTTagCompound();
        source.setBoolean("hasData", true);
        source.setIntArray("data", new int[] { 0, 42, 64, -17, ForgeDirection.WEST.ordinal() });
        source.setLong("uid", 123L);
        NBTTagCompound legacy = new NBTTagCompound();
        legacy.setBoolean("isProvider", true);
        legacy.setTag("linkedSource", source);

        PartVisInterface part = new PartVisInterface(new ItemStack(new Item()));
        part.readFromNBT(legacy);
        assertTrue(part.isVisProvider());

        NBTTagCompound saved = new NBTTagCompound();
        part.writeToNBT(saved);
        assertFalse(saved.hasKey("isProvider"));
        assertEquals(source, saved.getCompoundTag("linkedSource"));

        PartVisInterface restored = new PartVisInterface(new ItemStack(new Item()));
        restored.readFromNBT(saved);
        assertTrue(restored.isVisProvider());
        restored.getP2PSourceData().clearData();
        assertFalse(restored.isVisProvider());
        restored.writeToNBT(saved);
        assertFalse(saved.hasKey("linkedSource"));
    }

    @Test
    public void ignoresLegacyProviderFlagWithoutValidLink() {
        NBTTagCompound legacy = new NBTTagCompound();
        legacy.setBoolean("isProvider", true);
        PartVisInterface part = new PartVisInterface(new ItemStack(new Item()));
        part.readFromNBT(legacy);
        assertFalse(part.isVisProvider());
    }
}
