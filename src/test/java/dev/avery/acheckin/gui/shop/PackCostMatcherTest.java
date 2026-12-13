package dev.avery.acheckin.gui.shop;

import dev.avery.acheckin.pack.PackCostItem;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PackCostMatcherTest {

    private static final class FakeSlot {
        Material mat;
        int amount;
        String nbtTag;

        FakeSlot(Material mat, int amount, String nbtTag) {
            this.mat = mat;
            this.amount = amount;
            this.nbtTag = nbtTag;
        }
    }

    private static PackCostMatcher.SlotAccess<String> fakeAccess(FakeSlot[] slots) {
        return new PackCostMatcher.SlotAccess<>() {
            @Override
            public int size() {
                return slots.length;
            }

            @Override
            public Material materialAt(int slot) {
                return slots[slot] != null ? slots[slot].mat : Material.AIR;
            }

            @Override
            public int amountAt(int slot) {
                return slots[slot] != null ? slots[slot].amount : 0;
            }

            @Override
            public boolean matches(int slot, PackCostItem required) {
                FakeSlot s = slots[slot];
                if (s == null || s.mat != required.material()) return false;
                if (!required.matchNbt()) return true;
                return required.id().equals(s.nbtTag);
            }

            @Override
            public String snapshotAndTake(int slot, int amount) {
                FakeSlot s = slots[slot];
                s.amount -= amount;
                String tag = s.mat.name() + "x" + amount;
                if (s.amount <= 0) {
                    slots[slot] = null;
                }
                return tag;
            }
        };
    }

    @Test
    void matchesMaterialOnlyAcrossMultipleSlots() {
        FakeSlot[] slots = new FakeSlot[36];
        slots[0] = new FakeSlot(Material.IRON_INGOT, 3, "plain");
        slots[5] = new FakeSlot(Material.IRON_INGOT, 4, "custom");

        PackCostItem cost = new PackCostItem("iron", Material.IRON_INGOT, 5, "IRON_INGOT", List.of(), "", false);
        var access = fakeAccess(slots);
        assertTrue(PackCostMatcher.hasAllRequiredItems(access, List.of(cost)));

        List<String> consumed = PackCostMatcher.consumeFromSlots(access, List.of(cost));
        assertNotNull(consumed);
        assertNull(slots[0]);
        assertEquals(2, slots[5].amount);
    }

    @Test
    void abortsWithoutModifyingInventoryWhenInsufficient() {
        FakeSlot[] slots = new FakeSlot[36];
        slots[0] = new FakeSlot(Material.DIAMOND, 2, "");

        PackCostItem cost = new PackCostItem("dia", Material.DIAMOND, 5, "DIAMOND", List.of(), "", false);
        var access = fakeAccess(slots);
        assertFalse(PackCostMatcher.hasAllRequiredItems(access, List.of(cost)));
        assertNull(PackCostMatcher.consumeFromSlots(access, List.of(cost)));
        assertEquals(2, slots[0].amount);
    }

    @Test
    void matchesNbtOnlyWhenTagMatches() {
        FakeSlot[] slots = new FakeSlot[36];
        slots[0] = new FakeSlot(Material.PAPER, 10, "plain_paper");
        slots[1] = new FakeSlot(Material.PAPER, 1, "ticket");

        PackCostItem nbtCost = new PackCostItem("ticket", Material.PAPER, 1, "Ticket", List.of(), "", true);
        var access = fakeAccess(slots);
        assertTrue(PackCostMatcher.hasAllRequiredItems(access, List.of(nbtCost)));

        List<String> consumed = PackCostMatcher.consumeFromSlots(access, List.of(nbtCost));
        assertNotNull(consumed);
        assertEquals(10, slots[0].amount);
        assertNull(slots[1]);
    }
}
