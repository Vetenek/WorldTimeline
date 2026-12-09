package dev.worldtimeline.platform;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtString;
import org.junit.jupiter.api.Test;

class CanonicalNbtTest {
    @Test
    void roundTripsCompoundAndNestedLists() throws IOException {
        NbtCompound root = new NbtCompound();
        root.putString("id", "minecraft:chest");
        root.putInt("x", 10);
        root.putInt("y", 64);
        root.putInt("z", -5);
        NbtList items = new NbtList();
        NbtCompound item = new NbtCompound();
        item.putByte("Slot", (byte) 2);
        item.putString("id", "minecraft:diamond");
        item.putInt("count", 3);
        items.add(item);
        root.put("Items", items);
        NbtList tags = new NbtList();
        tags.add(NbtString.of("alpha"));
        root.put("Tags", tags);

        byte[] encoded = CanonicalNbt.encode(root);
        NbtCompound decoded = CanonicalNbt.decode(encoded);
        assertEquals(root, decoded);
    }
}
