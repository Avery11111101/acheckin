package dev.avery.acheckin.pack;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import dev.avery.acheckin.config.ConfigManager;
import dev.avery.acheckin.i18n.MessageManager;
import dev.avery.acheckin.webhook.DiscordWebhookService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public class PackManager {
    private static final DateTimeFormatter EXPIRE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'").withZone(ZoneOffset.UTC);

    private final JavaPlugin plugin;
    private final ConfigManager configManager;
    private final MessageManager messageManager;
    private final DiscordWebhookService webhookService;
    private final MiniMessage miniMessage = MiniMessage.miniMessage();

    private final NamespacedKey keyPackId;
    private final NamespacedKey keyBoxUuid;
    private final NamespacedKey keyExpireAt;

    private final Map<String, RandomPack> packs = new HashMap<>();

    public PackManager(JavaPlugin plugin, ConfigManager configManager, MessageManager messageManager, DiscordWebhookService webhookService) {
        this.plugin = plugin;
        this.configManager = configManager;
        this.messageManager = messageManager;
        this.webhookService = webhookService;
        this.keyPackId = new NamespacedKey(plugin, "pack_id");
        this.keyBoxUuid = new NamespacedKey(plugin, "box_uuid");
        this.keyExpireAt = new NamespacedKey(plugin, "expire_at");
        reload();
    }

    public void reload() {
        packs.clear();
        ConfigurationSection packsSec = configManager.getPacksConfig().getConfigurationSection("packs");
        if (packsSec == null) return;

        for (String packId : packsSec.getKeys(false)) {
            ConfigurationSection sec = packsSec.getConfigurationSection(packId);
            if (sec == null) continue;

            String displayName = sec.getString("display-name", packId);
            long expireHours = sec.contains("expire-hours")
                    ? sec.getLong("expire-hours")
                    : configManager.getDefaultGiftBoxExpireHours();

            ConfigurationSection appSec = sec.getConfigurationSection("appearance");
            ConfigurationSection globalApp = configManager.getConfig().getConfigurationSection("gift-box.default-appearance");

            String appMat = getStringOrFallback(appSec, globalApp, "material", "PLAYER_HEAD");
            String skullTex = getStringOrFallback(appSec, globalApp, "skull-texture", "");
            int cmd = appSec != null && appSec.contains("custom-model-data")
                    ? appSec.getInt("custom-model-data", 0)
                    : (globalApp != null ? globalApp.getInt("custom-model-data", 0) : 0);
            String itemModel = getStringOrFallback(appSec, globalApp, "item-model", "");

            List<PackEntry> entries = new ArrayList<>();
            double totalWeight = 0.0;

            ConfigurationSection entriesSec = sec.getConfigurationSection("entries");
            if (entriesSec != null) {
                for (String entryId : entriesSec.getKeys(false)) {
                    ConfigurationSection eSec = entriesSec.getConfigurationSection(entryId);
                    if (eSec == null) continue;
                    double weight = Math.max(0.0, eSec.getDouble("weight", 1.0));
                    if (weight <= 0.0) continue;
                    Material mat = Material.matchMaterial(eSec.getString("material", "STONE"));
                    if (mat == null) mat = Material.STONE;
                    int amount = Math.max(1, eSec.getInt("amount", 1));
                    String name = eSec.getString("name", mat.name());
                    List<String> lore = eSec.getStringList("lore");
                    List<String> cmds = eSec.getStringList("commands");
                    entries.add(new PackEntry(entryId, weight, mat, amount, name, lore, cmds));
                    totalWeight += weight;
                }
            }
            packs.put(packId, new RandomPack(packId, displayName, expireHours, appMat, skullTex, cmd, itemModel, entries, totalWeight));
        }
    }

    private String getStringOrFallback(ConfigurationSection primary, ConfigurationSection fallback, String key, String def) {
        if (primary != null && primary.contains(key)) {
            String val = primary.getString(key, "");
            if (!val.isEmpty()) return val;
        }
        if (fallback != null && fallback.contains(key)) {
            return fallback.getString(key, def);
        }
        return def;
    }

    public RandomPack getPack(String packId) {
        return packs.get(packId);
    }

    public Set<String> getPackIds() {
        return Collections.unmodifiableSet(packs.keySet());
    }

    public void openPreview(Player player, String packId) {
        RandomPack pack = packs.get(packId);
        if (pack == null) {
            messageManager.send(player, "pack.not-found", Map.of("%pack%", packId));
            return;
        }

        int rows = Math.max(2, Math.min(6, (int) Math.ceil((pack.entries().size() + 9) / 9.0)));
        int size = rows * 9;
        PackPreviewHolder holder = new PackPreviewHolder(packId);
        Component title = messageManager.get("pack.preview-title", Map.of("%pack%", pack.displayName()));
        Inventory inv = Bukkit.createInventory(holder, size, title);
        holder.setInventory(inv);

        int slot = 0;
        for (PackEntry entry : pack.entries()) {
            if (slot >= size - 9) break;
            ItemStack item = new ItemStack(entry.material(), Math.min(entry.amount(), entry.material().getMaxStackSize()));
            ItemMeta meta = item.getItemMeta();
            meta.displayName(miniMessage.deserialize(entry.displayName()).decoration(TextDecoration.ITALIC, false));
            List<Component> lore = new ArrayList<>();
            for (String line : entry.lore()) {
                lore.add(miniMessage.deserialize(line).decoration(TextDecoration.ITALIC, false));
            }
            double pct = pack.totalWeight() > 0 ? (entry.weight() / pack.totalWeight()) * 100.0 : 0.0;
            String chanceStr = String.format("%.2f", pct);
            String weightStr = String.format("%.1f", entry.weight());
            lore.add(Component.empty());
            lore.add(messageManager.get("pack.preview-chance", Map.of("%chance%", chanceStr, "%weight%", weightStr))
                    .decoration(TextDecoration.ITALIC, false));
            meta.lore(lore);
            item.setItemMeta(meta);
            inv.setItem(slot++, item);
        }

        ItemStack closeBtn = new ItemStack(Material.BARRIER);
        ItemMeta closeMeta = closeBtn.getItemMeta();
        closeMeta.displayName(messageManager.get("pack.preview-close", Map.of()).decoration(TextDecoration.ITALIC, false));
        closeBtn.setItemMeta(closeMeta);
        inv.setItem(size - 5, closeBtn);

        player.openInventory(inv);
    }

    public void openPackDirect(Player player, String packId, boolean isGiftBox) {
        RandomPack pack = packs.get(packId);
        if (pack == null || pack.entries().isEmpty() || pack.totalWeight() <= 0) {
            messageManager.send(player, "pack.not-found", Map.of("%pack%", packId));
            return;
        }

        double roll = ThreadLocalRandom.current().nextDouble() * pack.totalWeight();
        double cumulative = 0.0;
        PackEntry chosen = pack.entries().get(pack.entries().size() - 1);
        for (PackEntry entry : pack.entries()) {
            cumulative += entry.weight();
            if (roll <= cumulative) {
                chosen = entry;
                break;
            }
        }

        if (chosen.commands().isEmpty()) {
            ItemStack reward = new ItemStack(chosen.material(), chosen.amount());
            ItemMeta meta = reward.getItemMeta();
            meta.displayName(miniMessage.deserialize(chosen.displayName()).decoration(TextDecoration.ITALIC, false));
            if (!chosen.lore().isEmpty()) {
                List<Component> lore = new ArrayList<>();
                for (String l : chosen.lore()) {
                    lore.add(miniMessage.deserialize(l).decoration(TextDecoration.ITALIC, false));
                }
                meta.lore(lore);
            }
            reward.setItemMeta(meta);
            giveItemSafe(player, reward);
        } else {
            for (String cmd : chosen.commands()) {
                String parsed = cmd.replace("%player%", player.getName());
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), parsed);
            }
        }

        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.2f);
        messageManager.send(player, "pack.opened", Map.of(
                "%pack%", pack.displayName(),
                "%reward%", chosen.displayName()
        ));

        String eventKey = isGiftBox ? "gift-box-open" : "pack-open";
        String title = isGiftBox ? "Gift Box Opened" : "Random Pack Opened";
        webhookService.sendEvent(
                eventKey,
                title,
                "Player: **" + player.getName() + "**\nPack: `" + packId + "`\nReward: `" + chosen.id() + "`",
                isGiftBox ? 0xAA00AA : 0x55FF55
        );
    }

    public ItemStack createGiftBox(String packId) {
        RandomPack pack = packs.get(packId);
        if (pack == null) return null;

        Material mat = Material.matchMaterial(pack.appearanceMaterial());
        if (mat == null) mat = Material.CHEST;
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();

        if (mat == Material.PLAYER_HEAD && meta instanceof SkullMeta skullMeta && !pack.skullTexture().isEmpty()) {
            PlayerProfile profile = Bukkit.createProfile(UUID.randomUUID());
            profile.setProperty(new ProfileProperty("textures", pack.skullTexture()));
            skullMeta.setPlayerProfile(profile);
        }

        if (pack.customModelData() > 0) {
            meta.setCustomModelData(pack.customModelData());
        }
        if (!pack.itemModel().isEmpty()) {
            NamespacedKey modelKey = NamespacedKey.fromString(pack.itemModel());
            if (modelKey != null) {
                meta.setItemModel(modelKey);
            }
        }

        meta.displayName(miniMessage.deserialize(pack.displayName()).decoration(TextDecoration.ITALIC, false));

        long expireAt = pack.expireHours() > 0
                ? System.currentTimeMillis() + (pack.expireHours() * 3600_000L)
                : 0L;

        List<Component> lore = new ArrayList<>();
        lore.add(messageManager.get("giftbox.lore-pack", Map.of("%pack%", pack.displayName())).decoration(TextDecoration.ITALIC, false));
        if (expireAt > 0) {
            String formatted = EXPIRE_FORMAT.format(Instant.ofEpochMilli(expireAt));
            lore.add(messageManager.get("giftbox.lore-expire", Map.of("%expire%", formatted)).decoration(TextDecoration.ITALIC, false));
        } else {
            lore.add(messageManager.get("giftbox.lore-never-expire", Map.of()).decoration(TextDecoration.ITALIC, false));
        }
        lore.add(Component.empty());
        lore.add(messageManager.get("giftbox.lore-hint-open", Map.of()).decoration(TextDecoration.ITALIC, false));
        lore.add(messageManager.get("giftbox.lore-hint-preview", Map.of()).decoration(TextDecoration.ITALIC, false));
        lore.add(messageManager.get("giftbox.lore-hint-drop", Map.of()).decoration(TextDecoration.ITALIC, false));
        meta.lore(lore);

        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.set(keyPackId, PersistentDataType.STRING, packId);
        pdc.set(keyBoxUuid, PersistentDataType.STRING, UUID.randomUUID().toString());
        pdc.set(keyExpireAt, PersistentDataType.LONG, expireAt);

        item.setItemMeta(meta);
        return item;
    }

    public boolean isGiftBox(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(keyPackId, PersistentDataType.STRING);
    }

    public String getGiftBoxPackId(ItemStack item) {
        return item.getItemMeta().getPersistentDataContainer().get(keyPackId, PersistentDataType.STRING);
    }

    public boolean isGiftBoxExpired(ItemStack item) {
        Long expireAt = item.getItemMeta().getPersistentDataContainer().get(keyExpireAt, PersistentDataType.LONG);
        return expireAt != null && expireAt > 0 && System.currentTimeMillis() > expireAt;
    }

    public void giveItemSafe(Player player, ItemStack item) {
        Map<Integer, ItemStack> leftovers = player.getInventory().addItem(item);
        for (ItemStack leftover : leftovers.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), leftover);
        }
    }
}
