package thaumicenergistics.common.integration.tc;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.util.ForgeDirection;

import org.junit.Test;

public class DigiVisSourceDataTest {

    private static NBTTagCompound link() {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setBoolean("hasData", true);
        tag.setIntArray("data", new int[] { -1, 42, 64, -17, ForgeDirection.WEST.ordinal() });
        tag.setLong("uid", 0x123456789abL);
        return tag;
    }

    @Test
    public void preservesExistingCardAndMachineData() {
        DigiVisSourceData source = new DigiVisSourceData();
        source.readFromNBT(link());
        assertTrue(source.hasSourceData());
        assertEquals(-1, source.getSourceDimension());
        assertArrayEquals(new int[] { 42, 64, -17 }, source.getSourcePosition());
        assertEquals(link(), source.writeToNBT());

        NBTTagCompound machine = new NBTTagCompound();
        source.writeToNBT(machine, "linkedSource");
        source.clearData();
        source.readFromNBT(machine, "linkedSource");
        assertEquals(link(), source.writeToNBT());
        assertNull(source.tryGetSource(null));
    }

    @Test
    public void loadingIncompleteWorldDataClearsPreviousAddress() {
        DigiVisSourceData source = new DigiVisSourceData();
        source.readFromNBT(link());
        NBTTagCompound incomplete = link();
        incomplete.removeTag("uid");
        source.readFromNBT(incomplete);
        assertFalse(source.hasSourceData());
        assertNull(source.getSourcePosition());

        source.readFromNBT(link());
        incomplete = link();
        incomplete.setIntArray("data", new int[4]);
        source.readFromNBT(incomplete);
        assertFalse(source.hasSourceData());
        assertFalse(source.writeToNBT().hasKey("uid"));
    }

    @Test
    public void rejectsInvalidCardsWithoutOverwritingExistingLink() {
        DigiVisSourceData source = new DigiVisSourceData();
        source.readFromNBT(link());
        NBTTagCompound other = link();
        other.setLong("uid", 42);
        assertFalse(source.tryLink(other, candidate -> false));
        assertEquals(link(), source.writeToNBT());
        other.removeTag("data");
        assertFalse(source.tryLink(other, candidate -> true));
        assertEquals(link(), source.writeToNBT());
    }

    @Test
    public void replacesLinkAfterValidation() {
        DigiVisSourceData source = new DigiVisSourceData();
        source.readFromNBT(link());
        NBTTagCompound other = link();
        other.setLong("uid", 42);
        assertTrue(source.tryLink(other, candidate -> other.equals(candidate.writeToNBT())));
        assertEquals(other, source.writeToNBT());
    }

    @Test
    public void preservesWholeBlockSources() {
        NBTTagCompound block = link();
        block.setIntArray("data", new int[] { 0, 0, 64, 0, ForgeDirection.UNKNOWN.ordinal() });
        DigiVisSourceData source = new DigiVisSourceData();
        assertTrue(source.tryLink(block, candidate -> true));
        assertEquals(block, source.writeToNBT());
    }

    @Test
    public void rejectsInvalidSidesAndWrongTagTypes() {
        DigiVisSourceData source = new DigiVisSourceData();
        source.readFromNBT(link());
        NBTTagCompound invalid = link();
        invalid.setIntArray("data", new int[] { 0, 0, 64, 0, 99 });
        assertFalse(source.tryLink(invalid, candidate -> true));
        invalid = link();
        invalid.setString("uid", "42");
        assertFalse(source.tryLink(invalid, candidate -> true));
        assertEquals(link(), source.writeToNBT());
    }
}
