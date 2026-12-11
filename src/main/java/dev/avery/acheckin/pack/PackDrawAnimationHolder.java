package dev.avery.acheckin.pack;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.UUID;

/**
 * 6x9 抽獎動畫箱的 InventoryHolder，保存本次抽獎種子、預定中獎項目、動畫模式與結算狀態。
 */
public class PackDrawAnimationHolder implements InventoryHolder {
    private final UUID playerUuid;
    private final RandomPack pack;
    private final PackDrawSeed seed;
    private final PackEntry chosenEntry;
    private final boolean isGiftBox;
    private final int streak;
    private final int totalDays;
    private final List<ItemStack> displayPool;
    private final List<ItemStack> ringItems;
    private final int targetRingIndex;
    private final int totalRouletteSteps;

    private DrawAnimationMode animationMode;
    private int rouletteStep = 0;
    private int tickStep = 0;
    private int nextMoveTick = 0;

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
            int totalDays,
            DrawAnimationMode initialMode,
            List<ItemStack> displayPool,
            List<ItemStack> ringItems,
            int targetRingIndex,
            int totalRouletteSteps
    ) {
        this.playerUuid = playerUuid;
        this.pack = pack;
        this.seed = seed;
        this.chosenEntry = chosenEntry;
        this.isGiftBox = isGiftBox;
        this.streak = streak;
        this.totalDays = totalDays;
        this.animationMode = initialMode;
        this.displayPool = List.copyOf(displayPool);
        this.ringItems = List.copyOf(ringItems);
        this.targetRingIndex = targetRingIndex;
        this.totalRouletteSteps = totalRouletteSteps;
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

    public List<ItemStack> getDisplayPool() {
        return displayPool;
    }

    public List<ItemStack> getRingItems() {
        return ringItems;
    }

    public int getTargetRingIndex() {
        return targetRingIndex;
    }

    public int getTotalRouletteSteps() {
        return totalRouletteSteps;
    }

    public DrawAnimationMode getAnimationMode() {
        return animationMode;
    }

    public void setAnimationMode(DrawAnimationMode animationMode) {
        this.animationMode = animationMode;
    }

    public int getRouletteStep() {
        return rouletteStep;
    }

    public void setRouletteStep(int rouletteStep) {
        this.rouletteStep = rouletteStep;
    }

    public int getTickStep() {
        return tickStep;
    }

    public void setTickStep(int tickStep) {
        this.tickStep = tickStep;
    }

    public int getNextMoveTick() {
        return nextMoveTick;
    }

    public void setNextMoveTick(int nextMoveTick) {
        this.nextMoveTick = nextMoveTick;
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
