package dev.avery.acheckin.pack;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;

/**
 * 6x9 抽獎動畫箱的 InventoryHolder，保存本次抽獎種子、預定中獎項目與結算狀態。
 */
public class PackDrawAnimationHolder implements InventoryHolder {
    private final UUID playerUuid;
    private final RandomPack pack;
    private final PackDrawSeed seed;
    private final PackEntry chosenEntry;
    private final boolean isGiftBox;
    private final int streak;
    private final int totalDays;

    private Inventory inventory;
    private BukkitTask task;
    private boolean finished;
    private boolean rewardGranted;

    public PackDrawAnimationHolder(
            UUID playerUuid,
            RandomPack pack,
            PackDrawSeed seed,
            PackEntry chosenEntry,
            boolean isGiftBox,
            int streak,
            int totalDays
    ) {
        this.playerUuid = playerUuid;
        this.pack = pack;
        this.seed = seed;
        this.chosenEntry = chosenEntry;
        this.isGiftBox = isGiftBox;
        this.streak = streak;
        this.totalDays = totalDays;
    }

    public UUID getPlayerUuid() {
        return playerUuid;
    }

    public RandomPack getPack() {
        return pack;
    }

    public PackDrawSeed getSeed() {
        return seed;
    }

    public PackEntry getChosenEntry() {
        return chosenEntry;
    }

    public boolean isGiftBox() {
        return isGiftBox;
    }

    public int getStreak() {
        return streak;
    }

    public int getTotalDays() {
        return totalDays;
    }

    public void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }

    public BukkitTask getTask() {
        return task;
    }

    public void setTask(BukkitTask task) {
        this.task = task;
    }

    public boolean isFinished() {
        return finished;
    }

    public void markFinished() {
        this.finished = true;
    }

    public boolean claimRewardGrant() {
        if (rewardGranted) {
            return false;
        }
        rewardGranted = true;
        return true;
    }
}
