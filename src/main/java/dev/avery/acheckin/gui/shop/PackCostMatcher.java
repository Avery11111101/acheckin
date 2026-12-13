package dev.avery.acheckin.gui.shop;

import dev.avery.acheckin.pack.ItemSerializer;
import dev.avery.acheckin.pack.PackCostItem;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 處理玩家背包中禮包購買所需物品的比對、預檢、原子扣除與失敗退還。
 */
public final class PackCostMatcher {

    private PackCostMatcher() {}

    /**
     * 抽象化背包格位存取介面，便於在無 Bukkit Server 的單元測試環境驗證扣除演算法。
     */
    interface SlotAccess<T> {
        int size();
        Material materialAt(int slot);
        int amountAt(int slot);
        boolean matches(int slot, PackCostItem required);
        T snapshotAndTake(int slot, int amount);
    }

    /**
     * 檢查單一背包物品是否符合 PackCostItem 條件。
     */
    public static boolean matches(ItemStack candidate, PackCostItem required, ItemStack cachedTemplate) {
        if (candidate == null || candidate.getType().isAir() || candidate.getAmount() <= 0) {
            return false;
        }
        if (required == null) {
            return false;
        }
        if (!required.matchNbt()) {
            return candidate.getType() == required.material();
        }
        if (cachedTemplate != null && !cachedTemplate.getType().isAir()) {
            return candidate.isSimilar(cachedTemplate);
        }
        return candidate.getType() == required.material();
    }

    /**
     * 還原 PackCostItem 的比對基準樣板（供 matchNbt=true 時使用）。
     */
    public static ItemStack resolveTemplate(PackCostItem required, MiniMessage mm) {
        if (required == null) return null;
        if (required.itemBase64() != null && !required.itemBase64().isBlank()) {
            ItemStack restored = ItemSerializer.fromBase64(required.itemBase64());
            if (restored != null && !restored.getType().isAir()) {
                return restored;
            }
        }
        return required.buildDisplayItem(mm);
    }

    /**
     * 預檢玩家主背包（0~35 格）是否具備所有需求物品。
     */
    public static boolean hasAllRequiredItems(Inventory inventory, List<PackCostItem> costItems, MiniMessage mm) {
        if (costItems == null || costItems.isEmpty()) {
            return true;
        }
        if (inventory == null) {
            return false;
        }
        return planDeductions(new BukkitSlotAccess(inventory, costItems, mm), costItems) != null;
    }

    /**
     * 從玩家背包扣除所有需求物品，並回傳實際扣除的物品快照（供失敗時退還）。
     * 若數量不足則不修改背包任何格子，直接回傳 null。
     */
    public static List<ItemStack> consumeRequiredItems(Inventory inventory, List<PackCostItem> costItems, MiniMessage mm) {
        if (costItems == null || costItems.isEmpty()) {
            return List.of();
        }
        if (inventory == null) {
            return null;
        }
        return consumeFromSlots(new BukkitSlotAccess(inventory, costItems, mm), costItems);
    }

    static <T> boolean hasAllRequiredItems(SlotAccess<T> slots, List<PackCostItem> costItems) {
        if (costItems == null || costItems.isEmpty()) return true;
        return planDeductions(slots, costItems) != null;
    }

    static <T> List<T> consumeFromSlots(SlotAccess<T> slots, List<PackCostItem> costItems) {
        if (costItems == null || costItems.isEmpty()) return List.of();
        Map<Integer, Integer> slotDeductions = planDeductions(slots, costItems);
        if (slotDeductions == null) {
            return null;
        }
        List<T> consumed = new ArrayList<>();
        for (Map.Entry<Integer, Integer> entry : slotDeductions.entrySet()) {
            if (entry.getValue() <= 0) continue;
            consumed.add(slots.snapshotAndTake(entry.getKey(), entry.getValue()));
        }
        return consumed;
    }

    /**
     * 將先前扣除的物品退還給玩家（背包滿時安全掉落於腳下）。
     */
    public static void refundItems(Player player, List<ItemStack> consumed) {
        if (player == null || consumed == null || consumed.isEmpty()) return;
        for (ItemStack item : consumed) {
            if (item == null || item.getType().isAir() || item.getAmount() <= 0) continue;
            Map<Integer, ItemStack> leftovers = player.getInventory().addItem(item.clone());
            for (ItemStack leftover : leftovers.values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), leftover);
            }
        }
    }

    private static <T> Map<Integer, Integer> planDeductions(SlotAccess<T> slots, List<PackCostItem> costItems) {
        int maxSlot = Math.min(36, slots.size());
        int[] availableInSlot = new int[maxSlot];
        for (int i = 0; i < maxSlot; i++) {
            Material mat = slots.materialAt(i);
            availableInSlot[i] = (mat != null && mat != Material.AIR) ? slots.amountAt(i) : 0;
        }

        Map<Integer, Integer> totalDeductions = new HashMap<>();
        for (PackCostItem cost : costItems) {
            int needed = cost.amount();
            for (int i = 0; i < maxSlot && needed > 0; i++) {
                if (availableInSlot[i] <= 0) continue;
                if (!slots.matches(i, cost)) continue;

                int take = Math.min(needed, availableInSlot[i]);
                availableInSlot[i] -= take;
                needed -= take;
                totalDeductions.merge(i, take, Integer::sum);
            }
            if (needed > 0) {
                return null;
            }
        }
        return totalDeductions;
    }

    private static final class BukkitSlotAccess implements SlotAccess<ItemStack> {
        private final Inventory inventory;
        private final Map<String, ItemStack> templates = new HashMap<>();

        BukkitSlotAccess(Inventory inventory, List<PackCostItem> costItems, MiniMessage mm) {
            this.inventory = inventory;
            for (PackCostItem cost : costItems) {
                if (cost.matchNbt()) {
                    templates.put(cost.id(), resolveTemplate(cost, mm));
                }
            }
        }

        @Override
        public int size() {
            return inventory.getSize();
        }

        @Override
        public Material materialAt(int slot) {
            ItemStack item = inventory.getItem(slot);
            return item != null ? item.getType() : Material.AIR;
        }

        @Override
        public int amountAt(int slot) {
            ItemStack item = inventory.getItem(slot);
            return item != null ? item.getAmount() : 0;
        }

        @Override
        public boolean matches(int slot, PackCostItem required) {
            return PackCostMatcher.matches(inventory.getItem(slot), required, templates.get(required.id()));
        }

        @Override
        public ItemStack snapshotAndTake(int slot, int amount) {
            ItemStack stack = inventory.getItem(slot);
            ItemStack snapshot = stack.clone();
            snapshot.setAmount(amount);
            int remaining = stack.getAmount() - amount;
            if (remaining <= 0) {
                inventory.setItem(slot, null);
            } else {
                stack.setAmount(remaining);
                inventory.setItem(slot, stack);
            }
            return snapshot;
        }
    }
}
