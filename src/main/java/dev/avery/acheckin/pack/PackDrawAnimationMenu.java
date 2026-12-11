package dev.avery.acheckin.pack;

import dev.avery.acheckin.config.ConfigManager;
import dev.avery.acheckin.i18n.MessageManager;
import dev.avery.acheckin.storage.DatabaseManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 6x9 箱子隨機抽獎動畫介面：
 * 支援「僅結果隨機（俄羅斯轉盤）」與「跳動真隨機（全隨機跳動）」兩種模式，
 * 玩家可在動畫內即時切換並註明隨機性質，右下角固定顯示模式切換按鈕與本次隨機種子按鈕。
 */
public class PackDrawAnimationMenu implements Listener {
    public static final int INVENTORY_SIZE = 54;
    public static final int MODE_TOGGLE_SLOT = 52;
    public static final int SEED_SLOT = 53;
    public static final int WIN_SLOT = 22;

    private static final int ROULETTE_FULL_ROTATIONS = 2;
    private static final int[] HIGHLIGHT_SLOTS = {13, 21, 23, 31};
    static final int[] ROULETTE_RING_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            25, 34,
            43, 42, 41, 40, 39, 38, 37,
            28, 19
    };
    private static final int[] ROULETTE_INNER_DECOR_SLOTS = {
            20, 21, 23, 24,
            29, 30, 31, 32, 33
    };
    private static final int[] CENTER_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private final JavaPlugin plugin;
    private final ConfigManager configManager;
    private final MessageManager messageManager;
    private final PackManager packManager;
    private final DrawSeedGenerator seedGenerator;
    private final DatabaseManager databaseManager;
    private final MiniMessage miniMessage = MiniMessage.miniMessage();

    private final Set<UUID> pendingSeedPlayers = ConcurrentHashMap.newKeySet();
    private final Map<UUID, PackDrawAnimationHolder> activeSessions = new ConcurrentHashMap<>();
    /** 快取玩家已選擇的動畫模式；若為 Optional.empty() 代表跟隨全域預設 */
    private final Map<UUID, Optional<DrawAnimationMode>> playerModeCache = new ConcurrentHashMap<>();

    public PackDrawAnimationMenu(
            JavaPlugin plugin,
            ConfigManager configManager,
            MessageManager messageManager,
            PackManager packManager,
            DrawSeedGenerator seedGenerator,
            DatabaseManager databaseManager
    ) {
        this.plugin = plugin;
        this.configManager = configManager;
        this.messageManager = messageManager;
        this.packManager = packManager;
        this.seedGenerator = seedGenerator;
        this.databaseManager = databaseManager;
    }

    public boolean isDrawingOrPending(UUID playerUuid) {
        return pendingSeedPlayers.contains(playerUuid) || activeSessions.containsKey(playerUuid);
    }

    /**
     * 取得管理員設定的全域預設抽獎動畫模式。
     */
    public DrawAnimationMode getGlobalDefaultMode() {
        return DrawAnimationMode.fromConfig(
                configManager.getConfig().getString("pack-draw.default-animation-mode", "PSEUDO_RANDOM")
        );
    }

    /**
     * 非同步解析玩家目前生效的動畫模式（個人設定優先，否則跟隨全域預設）。
     */
    public CompletableFuture<DrawAnimationMode> resolveEffectiveModeAsync(UUID uuid) {
        Optional<DrawAnimationMode> cached = playerModeCache.get(uuid);
        if (cached != null) {
            return CompletableFuture.completedFuture(cached.orElseGet(this::getGlobalDefaultMode));
        }
        return databaseManager.getPlayerDrawAnimationMode(uuid)
                .handle((opt, err) -> {
                    Optional<DrawAnimationMode> safeOpt = (err == null && opt != null) ? opt : Optional.empty();
                    playerModeCache.put(uuid, safeOpt);
                    return safeOpt.orElseGet(this::getGlobalDefaultMode);
                });
    }

    /**
     * 更新或重設玩家的動畫模式偏好並寫入資料庫。
     */
    public CompletableFuture<Void> setPlayerModeAsync(UUID uuid, DrawAnimationMode mode) {
        playerModeCache.put(uuid, Optional.ofNullable(mode));
        return databaseManager.setPlayerDrawAnimationMode(uuid, mode);
    }

    /**
     * 非同步產生隨機種子後開啟 6x9 箱子抽獎動畫。若禮包為固定全領模式，則直接發放不播放動畫。
     */
    public void startDraw(Player player, String packId, boolean isGiftBox, int streak, int totalDays) {
        RandomPack pack = packManager.getPack(packId);
        if (pack == null) {
            messageManager.send(player, "pack.not-found", Map.of("%pack%", packId));
            return;
        }
        if (pack.mode() == PackMode.ALL) {
            packManager.openPackDirect(player, packId, isGiftBox, streak, totalDays);
            return;
        }
        List<PackEntry> validEntries = collectValidEntries(pack);
        if (validEntries.isEmpty()) {
            messageManager.send(
                    player,
                    "pack.empty",
                    Map.of(),
                    Map.of("%pack%", miniMessage.deserialize(pack.displayName()))
            );
            return;
        }

        UUID uuid = player.getUniqueId();
        if (!pendingSeedPlayers.add(uuid)) {
            return;
        }

        messageManager.send(player, "pack.draw-preparing");
        String plainName = packManager.getPlainPackName(pack);

        CompletableFuture<PackDrawSeed> seedFuture = seedGenerator.generateAsync(plainName);
        CompletableFuture<DrawAnimationMode> modeFuture = resolveEffectiveModeAsync(uuid);

        seedFuture.thenCombine(modeFuture, (seed, mode) -> new Object[]{seed, mode}).whenComplete((pair, err) -> {
            if (!plugin.isEnabled() || err != null || pair == null) {
                pendingSeedPlayers.remove(uuid);
                return;
            }
            PackDrawSeed seed = (PackDrawSeed) pair[0];
            DrawAnimationMode effectiveMode = (DrawAnimationMode) pair[1];

            Bukkit.getScheduler().runTask(plugin, () -> {
                pendingSeedPlayers.remove(uuid);
                RandomPack latestPack = packManager.getPack(packId);
                RandomPack targetPack = latestPack != null ? latestPack : pack;
                Random deterministicRng = new Random(seed.numericSeed());
                PackEntry chosen = packManager.rollEntry(targetPack, deterministicRng);
                if (chosen == null) {
                    if (player.isOnline()) {
                        messageManager.send(
                                player,
                                "pack.empty",
                                Map.of(),
                                Map.of("%pack%", miniMessage.deserialize(targetPack.displayName()))
                        );
                    }
                    return;
                }

                if (!player.isOnline()) {
                    return;
                }

                // 若已有進行中動畫（理論上應先被攔截），先安全結算舊動畫
                PackDrawAnimationHolder previous = activeSessions.remove(uuid);
                if (previous != null) {
                    cancelTask(previous);
                    settleReward(player, previous);
                }

                openAnimationInventory(
                        player, targetPack, seed, chosen, validEntries, effectiveMode, isGiftBox, streak, totalDays
                );
            });
        });
    }

    private void openAnimationInventory(
            Player player,
            RandomPack pack,
            PackDrawSeed seed,
            PackEntry chosen,
            List<PackEntry> validEntries,
            DrawAnimationMode initialMode,
            boolean isGiftBox,
            int streak,
            int totalDays
    ) {
        List<ItemStack> displayPool = new ArrayList<>(validEntries.size());
        for (PackEntry entry : validEntries) {
            displayPool.add(entry.buildItemStack(miniMessage));
        }

        ItemStack chosenItem = chosen.buildItemStack(miniMessage);
        int targetRingIndex = ThreadLocalRandom.current().nextInt(ROULETTE_RING_SLOTS.length);
        List<ItemStack> ringItems = buildRouletteRing(displayPool, chosenItem, targetRingIndex);
        int totalRouletteSteps = computeTotalRouletteSteps(targetRingIndex, ROULETTE_FULL_ROTATIONS);

        PackDrawAnimationHolder holder = new PackDrawAnimationHolder(
                player.getUniqueId(),
                pack,
                seed,
                chosen,
                isGiftBox,
                streak,
                totalDays,
                initialMode,
                displayPool,
                ringItems,
                targetRingIndex,
                totalRouletteSteps
        );
        Component title = messageManager.get(
                "pack.draw-title",
                Map.of(),
                Map.of("%pack%", miniMessage.deserialize(pack.displayName()))
        );
        Inventory inv = Bukkit.createInventory(holder, INVENTORY_SIZE, title);
        holder.setInventory(inv);

        fillBorder(inv);
        inv.setItem(MODE_TOGGLE_SLOT, buildModeToggleButton(initialMode));
        inv.setItem(SEED_SLOT, buildSeedButton(seed, initialMode));

        if (initialMode == DrawAnimationMode.PSEUDO_RANDOM) {
            renderRouletteFrame(inv, holder, 0);
            holder.setNextMoveTick(computeRouletteTickDelay(0, totalRouletteSteps));
        } else {
            randomizeCenterSlots(inv, displayPool);
        }

        activeSessions.put(player.getUniqueId(), holder);
        player.openInventory(inv);

        BukkitTask task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!plugin.isEnabled() || !player.isOnline()) {
                cancelTask(holder);
                activeSessions.remove(player.getUniqueId(), holder);
                return;
            }
            if (!(player.getOpenInventory().getTopInventory().getHolder() instanceof PackDrawAnimationHolder current)
                    || current != holder) {
                cancelTask(holder);
                activeSessions.remove(player.getUniqueId(), holder);
                settleReward(player, holder);
                return;
            }

            int tick = holder.getTickStep();
            holder.setTickStep(tick + 1);

            if (holder.getAnimationMode() == DrawAnimationMode.PSEUDO_RANDOM) {
                if (tick >= holder.getNextMoveTick()) {
                    int nextRouletteStep = holder.getRouletteStep() + 1;
                    if (nextRouletteStep > holder.getTotalRouletteSteps()) {
                        finishAnimation(player, holder, inv);
                        return;
                    }
                    holder.setRouletteStep(nextRouletteStep);
                    renderRouletteFrame(inv, holder, nextRouletteStep);
                    int delay = computeRouletteTickDelay(nextRouletteStep, holder.getTotalRouletteSteps());
                    holder.setNextMoveTick(tick + delay);
                    float progress = Math.min(1.0f, (float) nextRouletteStep / holder.getTotalRouletteSteps());
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 0.8f + progress * 0.6f);
                }
            } else {
                if (tick >= 30) {
                    finishAnimation(player, holder, inv);
                    return;
                }
                boolean shouldRefresh = tick <= 12
                        || (tick <= 20 && tick % 2 == 0)
                        || (tick % 3 == 0);
                if (shouldRefresh) {
                    randomizeCenterSlots(inv, holder.getDisplayPool());
                    float pitch = 0.8f + Math.min(1.0f, tick / 30.0f) * 0.6f;
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, pitch);
                }
            }
        }, 1L, 2L);

        holder.setTask(task);
    }

    /**
     * 建立 18 格環形軌道獎品序列，確保 {@code targetIndex} 放置中獎物品且無任何空白格。
     */
    static List<ItemStack> buildRouletteRing(List<ItemStack> displayPool, ItemStack chosenItem, int targetIndex) {
        int ringSize = ROULETTE_RING_SLOTS.length;
        List<ItemStack> ring = new ArrayList<>(ringSize);
        int poolSize = displayPool.size();
        for (int i = 0; i < ringSize; i++) {
            if (i == targetIndex) {
                ring.add(chosenItem.clone());
            } else if (poolSize > 0) {
                ring.add(displayPool.get(i % poolSize).clone());
            } else {
                ring.add(chosenItem.clone());
            }
        }
        return ring;
    }

    /**
     * 計算俄羅斯轉盤總移動步數，使最後一步精準停在 {@code targetIndex}。
     */
    static int computeTotalRouletteSteps(int targetIndex, int fullRotations) {
        int ringSize = ROULETTE_RING_SLOTS.length;
        int normalizedTarget = Math.floorMod(targetIndex, ringSize);
        return Math.max(1, fullRotations) * ringSize + normalizedTarget;
    }

    /**
     * 依目前進度計算下一次轉盤移動的等待間隔（以 2-tick 迴圈步數為單位），呈現由快到慢的減速感。
     */
    static int computeRouletteTickDelay(int step, int totalSteps) {
        if (totalSteps <= 0) {
            return 1;
        }
        double ratio = (double) step / totalSteps;
        if (ratio < 0.55) {
            return 1;
        }
        if (ratio < 0.80) {
            return 2;
        }
        if (ratio < 0.92) {
            return 3;
        }
        return 4;
    }

    private void renderRouletteFrame(Inventory inv, PackDrawAnimationHolder holder, int rouletteStep) {
        ItemStack innerGlass = createGlass(Material.BLACK_STAINED_GLASS_PANE);
        for (int slot : ROULETTE_INNER_DECOR_SLOTS) {
            inv.setItem(slot, innerGlass);
        }

        List<ItemStack> ringItems = holder.getRingItems();
        int activeIndex = Math.floorMod(rouletteStep, ROULETTE_RING_SLOTS.length);
        for (int i = 0; i < ROULETTE_RING_SLOTS.length; i++) {
            ItemStack item = ringItems.get(i).clone();
            if (i == activeIndex) {
                ItemMeta meta = item.getItemMeta();
                if (meta != null) {
                    meta.setEnchantmentGlintOverride(true);
                    item.setItemMeta(meta);
                }
            }
            inv.setItem(ROULETTE_RING_SLOTS[i], item);
        }

        // 中央 WIN_SLOT 即時預覽目前指針所指獎品
        inv.setItem(WIN_SLOT, ringItems.get(activeIndex).clone());
    }

    private void finishAnimation(Player player, PackDrawAnimationHolder holder, Inventory inv) {
        cancelTask(holder);
        holder.markFinished();

        for (int slot : CENTER_SLOTS) {
            inv.setItem(slot, null);
        }
        ItemStack highlight = createGlass(Material.LIME_STAINED_GLASS_PANE);
        for (int slot : HIGHLIGHT_SLOTS) {
            inv.setItem(slot, highlight);
        }
        inv.setItem(WIN_SLOT, holder.getChosenEntry().buildItemStack(miniMessage));
        inv.setItem(MODE_TOGGLE_SLOT, buildModeToggleButton(holder.getAnimationMode()));
        inv.setItem(SEED_SLOT, buildSeedButton(holder.getSeed(), holder.getAnimationMode()));

        settleReward(player, holder);
    }

    private void settleReward(Player player, PackDrawAnimationHolder holder) {
        if (!holder.claimRewardGrant()) {
            return;
        }
        packManager.deliverSingleEntryResult(
                player,
                holder.getPack(),
                holder.getChosenEntry(),
                holder.isGiftBox(),
                holder.getStreak(),
                holder.getTotalDays()
        );
    }

    private void randomizeCenterSlots(Inventory inv, List<ItemStack> displayPool) {
        if (displayPool.isEmpty()) return;
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        for (int slot : CENTER_SLOTS) {
            if (rng.nextDouble() < 0.72) {
                ItemStack template = displayPool.get(rng.nextInt(displayPool.size()));
                inv.setItem(slot, template.clone());
            } else {
                inv.setItem(slot, null);
            }
        }
    }

    private void fillBorder(Inventory inv) {
        ItemStack border = createGlass(Material.GRAY_STAINED_GLASS_PANE);
        for (int i = 0; i < 9; i++) {
            inv.setItem(i, border);
        }
        for (int i = 45; i < 52; i++) {
            inv.setItem(i, border);
        }
        int[] sideSlots = {9, 17, 18, 26, 27, 35, 36, 44};
        for (int slot : sideSlots) {
            inv.setItem(slot, border);
        }
    }

    private ItemStack createGlass(Material material) {
        ItemStack pane = new ItemStack(material);
        ItemMeta meta = pane.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(" ").decoration(TextDecoration.ITALIC, false));
            pane.setItemMeta(meta);
        }
        return pane;
    }

    private ItemStack buildModeToggleButton(DrawAnimationMode mode) {
        Material icon = mode == DrawAnimationMode.PSEUDO_RANDOM ? Material.COMPASS : Material.ENDER_EYE;
        ItemStack item = new ItemStack(icon);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            String modeName = messageManager.getPlain(
                    mode == DrawAnimationMode.PSEUDO_RANDOM
                            ? "pack.draw-mode-pseudo-name"
                            : "pack.draw-mode-true-name",
                    Map.of()
            );
            String modeNote = messageManager.getPlain(
                    mode == DrawAnimationMode.PSEUDO_RANDOM
                            ? "pack.draw-mode-pseudo-note"
                            : "pack.draw-mode-true-note",
                    Map.of()
            );

            meta.displayName(messageManager.get("pack.draw-mode-button", Map.of("%mode%", modeName))
                    .decoration(TextDecoration.ITALIC, false));

            List<Component> lore = new ArrayList<>();
            lore.add(messageManager.get("pack.draw-mode-button-note", Map.of("%note%", modeNote))
                    .decoration(TextDecoration.ITALIC, false));
            lore.add(Component.empty());
            lore.add(messageManager.get("pack.draw-mode-toggle-lore", Map.of())
                    .decoration(TextDecoration.ITALIC, false));
            meta.lore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack buildSeedButton(PackDrawSeed seed, DrawAnimationMode mode) {
        ItemStack item = new ItemStack(Material.BOOK);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(messageManager.get("pack.draw-seed-button", Map.of())
                    .decoration(TextDecoration.ITALIC, false));

            String previewSeed = seed.rawSeedString().length() > 32
                    ? seed.rawSeedString().substring(0, 32) + "..."
                    : seed.rawSeedString();
            String sourceLabel = messageManager.getPlain(
                    seed.fromRandomOrg() ? "pack.draw-seed-source-randomorg" : "pack.draw-seed-source-fallback",
                    Map.of()
            );
            String animModeLabel = messageManager.getPlain(
                    mode == DrawAnimationMode.PSEUDO_RANDOM
                            ? "pack.draw-mode-pseudo-name"
                            : "pack.draw-mode-true-name",
                    Map.of()
            );

            List<Component> lore = new ArrayList<>();
            lore.add(messageManager.get("pack.draw-seed-button-preview", Map.of("%seed%", previewSeed))
                    .decoration(TextDecoration.ITALIC, false));
            lore.add(messageManager.get("pack.draw-seed-button-source", Map.of("%source%", sourceLabel))
                    .decoration(TextDecoration.ITALIC, false));
            lore.add(messageManager.get("pack.draw-seed-button-anim", Map.of("%mode%", animModeLabel))
                    .decoration(TextDecoration.ITALIC, false));
            lore.add(Component.empty());
            lore.add(messageManager.get("pack.draw-seed-button-lore", Map.of())
                    .decoration(TextDecoration.ITALIC, false));
            meta.lore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    private void handleModeToggleClick(Player player, PackDrawAnimationHolder holder, Inventory inv) {
        DrawAnimationMode nextMode = holder.getAnimationMode().toggle();
        holder.setAnimationMode(nextMode);
        setPlayerModeAsync(player.getUniqueId(), nextMode);

        inv.setItem(MODE_TOGGLE_SLOT, buildModeToggleButton(nextMode));
        inv.setItem(SEED_SLOT, buildSeedButton(holder.getSeed(), nextMode));

        if (!holder.isFinished()) {
            if (nextMode == DrawAnimationMode.PSEUDO_RANDOM) {
                for (int slot : CENTER_SLOTS) {
                    inv.setItem(slot, null);
                }
                renderRouletteFrame(inv, holder, holder.getRouletteStep());
                holder.setNextMoveTick(holder.getTickStep() + 1);
            } else {
                if (holder.getTickStep() >= 25) {
                    holder.setTickStep(20);
                }
                randomizeCenterSlots(inv, holder.getDisplayPool());
            }
        }

        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
    }

    private void sendSeedToChat(Player player, PackDrawSeed seed) {
        String sourceLabel = messageManager.getPlain(
                seed.fromRandomOrg() ? "pack.draw-seed-source-randomorg" : "pack.draw-seed-source-fallback",
                Map.of()
        );
        Component hoverText = messageManager.get("pack.draw-seed-copy-hover", Map.of());
        Component seedComponent = Component.text(seed.rawSeedString())
                .clickEvent(ClickEvent.copyToClipboard(seed.rawSeedString()))
                .hoverEvent(HoverEvent.showText(hoverText));

        messageManager.send(
                player,
                "pack.draw-seed-chat",
                Map.of(
                        "%pack%", seed.packDisplayName(),
                        "%time%", seed.serverTimeIso(),
                        "%uptime%", String.valueOf(seed.serverUptimeMs()),
                        "%random%", String.valueOf(seed.trueRandomNumber()),
                        "%source%", sourceLabel
                ),
                Map.of("%seed%", seedComponent)
        );
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
    }

    private List<PackEntry> collectValidEntries(RandomPack pack) {
        List<PackEntry> valid = new ArrayList<>();
        for (PackEntry entry : pack.entries()) {
            if (Double.isFinite(entry.weight()) && entry.weight() > 0.0) {
                valid.add(entry);
            }
        }
        return valid;
    }

    private void cancelTask(PackDrawAnimationHolder holder) {
        BukkitTask task = holder.getTask();
        if (task != null) {
            task.cancel();
            holder.setTask(null);
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof PackDrawAnimationHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;

        int rawSlot = event.getRawSlot();
        if (rawSlot == MODE_TOGGLE_SLOT) {
            handleModeToggleClick(player, holder, event.getInventory());
        } else if (rawSlot == SEED_SLOT) {
            sendSeedToChat(player, holder.getSeed());
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!(event.getInventory().getHolder() instanceof PackDrawAnimationHolder)) return;
        int topSize = event.getInventory().getSize();
        for (int slot : event.getRawSlots()) {
            if (slot < topSize) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof PackDrawAnimationHolder holder)) return;
        if (!(event.getPlayer() instanceof Player player)) return;

        cancelTask(holder);
        activeSessions.remove(player.getUniqueId(), holder);
        if (!holder.isFinished()) {
            holder.markFinished();
            settleReward(player, holder);
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        pendingSeedPlayers.remove(player.getUniqueId());
        PackDrawAnimationHolder holder = activeSessions.remove(player.getUniqueId());
        if (holder != null) {
            cancelTask(holder);
            if (!holder.isFinished()) {
                holder.markFinished();
                settleReward(player, holder);
            }
        }
    }

    public void shutdown() {
        pendingSeedPlayers.clear();
        playerModeCache.clear();
        for (PackDrawAnimationHolder holder : new ArrayList<>(activeSessions.values())) {
            cancelTask(holder);
            Player player = Bukkit.getPlayer(holder.getPlayerUuid());
            if (player != null && player.isOnline() && !holder.isFinished()) {
                holder.markFinished();
                settleReward(player, holder);
            }
        }
        activeSessions.clear();
    }
}
