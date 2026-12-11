package dev.avery.acheckin.pack;

import dev.avery.acheckin.i18n.MessageManager;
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
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 6x9 箱子隨機抽獎動畫介面：中央區域物品隨機跳動後收斂至正中央，右下角固定顯示本次隨機種子按鈕。
 */
public class PackDrawAnimationMenu implements Listener {
    public static final int INVENTORY_SIZE = 54;
    public static final int SEED_SLOT = 53;
    public static final int WIN_SLOT = 22;
    private static final int[] HIGHLIGHT_SLOTS = {13, 21, 23, 31};
    private static final int[] CENTER_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private final JavaPlugin plugin;
    private final MessageManager messageManager;
    private final PackManager packManager;
    private final DrawSeedGenerator seedGenerator;
    private final MiniMessage miniMessage = MiniMessage.miniMessage();

    private final Set<UUID> pendingSeedPlayers = ConcurrentHashMap.newKeySet();
    private final Map<UUID, PackDrawAnimationHolder> activeSessions = new ConcurrentHashMap<>();

    public PackDrawAnimationMenu(
            JavaPlugin plugin,
            MessageManager messageManager,
            PackManager packManager,
            DrawSeedGenerator seedGenerator
    ) {
        this.plugin = plugin;
        this.messageManager = messageManager;
        this.packManager = packManager;
        this.seedGenerator = seedGenerator;
    }

    public boolean isDrawingOrPending(UUID playerUuid) {
        return pendingSeedPlayers.contains(playerUuid) || activeSessions.containsKey(playerUuid);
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

        seedGenerator.generateAsync(plainName).whenComplete((seed, err) -> {
            if (!plugin.isEnabled()) {
                pendingSeedPlayers.remove(uuid);
                return;
            }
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

                openAnimationInventory(player, targetPack, seed, chosen, validEntries, isGiftBox, streak, totalDays);
            });
        });
    }

    private void openAnimationInventory(
            Player player,
            RandomPack pack,
            PackDrawSeed seed,
            PackEntry chosen,
            List<PackEntry> validEntries,
            boolean isGiftBox,
            int streak,
            int totalDays
    ) {
        PackDrawAnimationHolder holder = new PackDrawAnimationHolder(
                player.getUniqueId(), pack, seed, chosen, isGiftBox, streak, totalDays
        );
        Component title = messageManager.get(
                "pack.draw-title",
                Map.of(),
                Map.of("%pack%", miniMessage.deserialize(pack.displayName()))
        );
        Inventory inv = Bukkit.createInventory(holder, INVENTORY_SIZE, title);
        holder.setInventory(inv);

        fillBorder(inv);
        inv.setItem(SEED_SLOT, buildSeedButton(seed));

        List<ItemStack> displayPool = new ArrayList<>(validEntries.size());
        for (PackEntry entry : validEntries) {
            displayPool.add(entry.buildItemStack(miniMessage));
        }

        randomizeCenterSlots(inv, displayPool);
        activeSessions.put(player.getUniqueId(), holder);
        player.openInventory(inv);

        final int[] tickStep = {0};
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

            int step = tickStep[0]++;
            if (step >= 30) {
                finishAnimation(player, holder, inv);
                return;
            }

            boolean shouldRefresh = step <= 12
                    || (step <= 20 && step % 2 == 0)
                    || (step % 3 == 0);
            if (shouldRefresh) {
                randomizeCenterSlots(inv, displayPool);
                float pitch = 0.8f + Math.min(1.0f, step / 30.0f) * 0.6f;
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, pitch);
            }
        }, 1L, 2L);

        holder.setTask(task);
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
        inv.setItem(SEED_SLOT, buildSeedButton(holder.getSeed()));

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
        for (int i = 45; i < 53; i++) {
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

    private ItemStack buildSeedButton(PackDrawSeed seed) {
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

            List<Component> lore = new ArrayList<>();
            lore.add(messageManager.get("pack.draw-seed-button-preview", Map.of("%seed%", previewSeed))
                    .decoration(TextDecoration.ITALIC, false));
            lore.add(messageManager.get("pack.draw-seed-button-source", Map.of("%source%", sourceLabel))
                    .decoration(TextDecoration.ITALIC, false));
            lore.add(Component.empty());
            lore.add(messageManager.get("pack.draw-seed-button-lore", Map.of())
                    .decoration(TextDecoration.ITALIC, false));
            meta.lore(lore);
            item.setItemMeta(meta);
        }
        return item;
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

        if (event.getRawSlot() == SEED_SLOT) {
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
