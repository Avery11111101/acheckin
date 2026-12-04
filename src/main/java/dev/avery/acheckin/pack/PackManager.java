package dev.avery.acheckin.pack;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import dev.avery.acheckin.config.ConfigManager;
import dev.avery.acheckin.economy.CurrencyType;
import dev.avery.acheckin.i18n.MessageManager;
import dev.avery.acheckin.webhook.DiscordWebhookService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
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
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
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

    private final Map<String, RandomPack> packs = new LinkedHashMap<>();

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
            PackMode mode = PackMode.parse(sec.getString("mode", "RANDOM"));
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
            String appItemBase64 = appSec != null ? appSec.getString("item-base64", "") : "";

            double price = Math.max(0.0, sec.getDouble("shop.price", 0.0));
            CurrencyType currency = CurrencyType.parse(sec.getString("shop.currency", "VAULT"));
            int dailyLimit = Math.max(0, sec.getInt("shop.daily-limit", 0));
            int totalLimit = Math.max(0, sec.getInt("shop.total-limit", 0));

            List<PackEntry> entries = new ArrayList<>();
            double totalWeight = 0.0;

            ConfigurationSection entriesSec = sec.getConfigurationSection("entries");
            if (entriesSec != null) {
                for (String entryId : entriesSec.getKeys(false)) {
                    ConfigurationSection eSec = entriesSec.getConfigurationSection(entryId);
                    if (eSec == null) continue;
                    double weight = Math.max(0.0, eSec.getDouble("weight", 1.0));
                    if (mode == PackMode.RANDOM && weight <= 0.0) continue;
                    String itemBase64 = eSec.getString("item-base64", "");
                    Material mat = Material.matchMaterial(eSec.getString("material", "STONE"));
                    if (mat == null) mat = Material.STONE;
                    int amount = Math.max(1, eSec.getInt("amount", 1));
                    String name = eSec.getString("name", mat.name());
                    List<String> lore = eSec.getStringList("lore");
                    List<String> cmds = eSec.getStringList("commands");
                    entries.add(new PackEntry(entryId, weight, mat, amount, name, lore, cmds, itemBase64));
                    totalWeight += weight;
                }
            }
            packs.put(packId, new RandomPack(
                    packId, displayName, mode, expireHours,
                    appMat, skullTex, cmd, itemModel, appItemBase64,
                    price, currency, dailyLimit, totalLimit,
                    entries, totalWeight
            ));
        }
    }

    public Collection<RandomPack> getAllPacks() {
        return Collections.unmodifiableCollection(packs.values());
    }

    /**
     * 建立新禮包並立即寫入 packs.yml。
     */
    public RandomPack createPack(String packId) {
        RandomPack created = new RandomPack(
                packId, "<gold><bold>" + packId + "</bold></gold>", PackMode.RANDOM,
                24L, "CHEST", "", 0, "", "",
                0.0, CurrencyType.VAULT, 0, 0,
                new ArrayList<>(), 0.0
        );
        savePack(created);
        return packs.get(packId);
    }

    /**
     * 刪除禮包並同步移除 packs.yml 設定。
     */
    public void deletePack(String packId) {
        packs.remove(packId);
        configManager.getPacksConfig().set("packs." + packId, null);
        configManager.savePacksConfig();
    }

    /**
     * 將 RandomPack 完整寫回 packs.yml 並更新快取。
     */
    public void savePack(RandomPack pack) {
        var cfg = configManager.getPacksConfig();
        String base = "packs." + pack.id();
        cfg.set(base, null);
        cfg.set(base + ".display-name", pack.displayName());
        cfg.set(base + ".mode", pack.mode().name());
        cfg.set(base + ".expire-hours", pack.expireHours());
        cfg.set(base + ".appearance.material", pack.appearanceMaterial());
        cfg.set(base + ".appearance.skull-texture", pack.skullTexture());
        cfg.set(base + ".appearance.custom-model-data", pack.customModelData());
        cfg.set(base + ".appearance.item-model", pack.itemModel());
        if (pack.appearanceItemBase64() != null && !pack.appearanceItemBase64().isBlank()) {
            cfg.set(base + ".appearance.item-base64", pack.appearanceItemBase64());
        }
        cfg.set(base + ".shop.price", pack.price());
        cfg.set(base + ".shop.currency", pack.currency().name());
        cfg.set(base + ".shop.daily-limit", pack.dailyLimit());
        cfg.set(base + ".shop.total-limit", pack.totalLimit());

        double totalWeight = 0.0;
        for (PackEntry entry : pack.entries()) {
            String eBase = base + ".entries." + entry.id();
            cfg.set(eBase + ".weight", entry.weight());
            cfg.set(eBase + ".amount", entry.amount());
            if (entry.serializedItem() != null && !entry.serializedItem().isBlank()) {
                cfg.set(eBase + ".item-base64", entry.serializedItem());
            } else {
                cfg.set(eBase + ".material", entry.material().name());
                cfg.set(eBase + ".name", entry.displayName());
                cfg.set(eBase + ".lore", entry.lore());
            }
            if (entry.commands() != null && !entry.commands().isEmpty()) {
                cfg.set(eBase + ".commands", entry.commands());
            }
            totalWeight += entry.weight();
        }
        configManager.savePacksConfig();
        packs.put(pack.id(), new RandomPack(
                pack.id(), pack.displayName(), pack.mode(), pack.expireHours(),
                pack.appearanceMaterial(), pack.skullTexture(), pack.customModelData(), pack.itemModel(),
                pack.appearanceItemBase64(),
                pack.price(), pack.currency(), pack.dailyLimit(), pack.totalLimit(),
                List.copyOf(pack.entries()), totalWeight
        ));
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
        openPreview(player, packId, null);
    }

    public void openPreview(Player player, String packId, String boxUuid) {
        if (!player.hasPermission("acheckin.use")) {
            messageManager.send(player, "admin.no-permission");
            return;
        }
        RandomPack pack = packs.get(packId);
        if (pack == null) {
            messageManager.send(player, "pack.not-found", Map.of("%pack%", packId));
            return;
        }

        int rows = Math.max(2, Math.min(6, (int) Math.ceil((pack.entries().size() + 9) / 9.0)));
        int size = rows * 9;
        boolean canOpen = boxUuid != null && !boxUuid.isBlank();
        int openSlot = canOpen ? size - 6 : -1;
        int closeSlot = canOpen ? size - 4 : size - 5;

        PackPreviewHolder holder = new PackPreviewHolder(packId, boxUuid, openSlot, closeSlot);
        Component title = messageManager.get("pack.preview-title", Map.of("%pack%", pack.displayName()));
        Inventory inv = Bukkit.createInventory(holder, size, title);
        holder.setInventory(inv);

        int slot = 0;
        for (PackEntry entry : pack.entries()) {
            if (slot >= size - 9) break;
            ItemStack item = entry.buildItemStack(miniMessage);
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                List<Component> lore = meta.hasLore() && meta.lore() != null ? new ArrayList<>(meta.lore()) : new ArrayList<>();
                lore.add(Component.empty());
                if (pack.mode() == PackMode.ALL) {
                    lore.add(messageManager.get("pack.preview-fixed", Map.of())
                            .decoration(TextDecoration.ITALIC, false));
                } else {
                    double pct = pack.totalWeight() > 0 ? (entry.weight() / pack.totalWeight()) * 100.0 : 0.0;
                    String chanceStr = String.format("%.2f", pct);
                    String weightStr = String.format("%.1f", entry.weight());
                    lore.add(messageManager.get("pack.preview-chance", Map.of("%chance%", chanceStr, "%weight%", weightStr))
                            .decoration(TextDecoration.ITALIC, false));
                }
                meta.lore(lore);
                item.setItemMeta(meta);
            }
            inv.setItem(slot++, item);
        }

        if (canOpen) {
            ItemStack openBtn = new ItemStack(Material.LIME_CONCRETE);
            ItemMeta openMeta = openBtn.getItemMeta();
            openMeta.displayName(messageManager.get("pack.preview-open", Map.of()).decoration(TextDecoration.ITALIC, false));
            openMeta.lore(List.of(messageManager.get("pack.preview-open-lore", Map.of()).decoration(TextDecoration.ITALIC, false)));
            openBtn.setItemMeta(openMeta);
            inv.setItem(openSlot, openBtn);
        }

        ItemStack closeBtn = new ItemStack(Material.BARRIER);
        ItemMeta closeMeta = closeBtn.getItemMeta();
        closeMeta.displayName(messageManager.get("pack.preview-close", Map.of()).decoration(TextDecoration.ITALIC, false));
        closeBtn.setItemMeta(closeMeta);
        inv.setItem(closeSlot, closeBtn);

        player.openInventory(inv);
    }

    public void openPackDirect(Player player, String packId, boolean isGiftBox) {
        RandomPack pack = packs.get(packId);
        if (pack == null || pack.entries().isEmpty()
                || (pack.mode() == PackMode.RANDOM && pack.totalWeight() <= 0)) {
            messageManager.send(player, "pack.not-found", Map.of("%pack%", packId));
            return;
        }

        Component rewardComponent;
        String rewardLabel;
        String fallbackId;
        if (pack.mode() == PackMode.ALL) {
            // 固定全領模式：不隨機，依序發放禮包內所有獎勵項目
            List<Component> componentLabels = new ArrayList<>();
            List<String> labels = new ArrayList<>();
            for (PackEntry entry : pack.entries()) {
                grantEntry(player, entry);
                componentLabels.add(entry.resolveDisplayComponent(miniMessage));
                labels.add(entry.resolveDisplayLabel(miniMessage));
            }
            rewardComponent = Component.join(
                    JoinConfiguration.separator(miniMessage.deserialize("<gray>、</gray>")),
                    componentLabels
            );
            rewardLabel = String.join("<gray>、</gray>", labels);
            fallbackId = packId;
        } else {
            // 隨機抽取模式：依權重加權隨機抽取一項獎勵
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
            grantEntry(player, chosen);
            rewardComponent = chosen.resolveDisplayComponent(miniMessage);
            rewardLabel = chosen.resolveDisplayLabel(miniMessage);
            fallbackId = chosen.id();
        }

        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.2f);
        messageManager.send(
                player,
                "pack.opened",
                Map.of("%pack%", pack.displayName()),
                Map.of("%reward%", rewardComponent)
        );

        String eventKey = isGiftBox ? "gift-box-open" : "pack-open";
        String msgKey = isGiftBox ? "discord.gift-box-open" : "discord.pack-open";
        String packName = messageManager.stripMiniMessageTags(pack.displayName());
        String rewardName = messageManager.stripMiniMessageTags(rewardLabel);
        webhookService.sendLocalizedEvent(
                eventKey,
                msgKey,
                isGiftBox ? 0xAA00AA : 0x55FF55,
                Map.of(
                        "%player%", player.getName(),
                        "%pack%", packName.isEmpty() ? packId : packName,
                        "%reward%", rewardName.isEmpty() ? fallbackId : rewardName
                )
        );
    }

    private static final java.util.regex.Pattern VALID_PLAYER_NAME = java.util.regex.Pattern.compile("^[a-zA-Z0-9_]{3,16}$");

    /**
     * 發放單一禮包項目給玩家（無指令則給物品，有指令則以控制台執行）。
     */
    private void grantEntry(Player player, PackEntry entry) {
        if (entry.commands().isEmpty()) {
            giveItemSafe(player, entry.buildItemStack(miniMessage));
            return;
        }
        if (!VALID_PLAYER_NAME.matcher(player.getName()).matches()) {
            plugin.getLogger().warning("Blocked pack console commands for invalid player name: " + player.getName());
            return;
        }
        for (String cmd : entry.commands()) {
            String parsed = cmd.replace("%player%", player.getName());
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), parsed);
        }
    }

    public ItemStack createGiftBox(String packId) {
        RandomPack pack = packs.get(packId);
        if (pack == null) return null;

        ItemStack item = null;
        if (pack.appearanceItemBase64() != null && !pack.appearanceItemBase64().isBlank()) {
            item = ItemSerializer.fromBase64(pack.appearanceItemBase64());
        }
        if (item == null || item.getType().isAir()) {
            Material mat = Material.matchMaterial(pack.appearanceMaterial());
            if (mat == null) mat = Material.CHEST;
            item = new ItemStack(mat);
            ItemMeta baseMeta = item.getItemMeta();
            if (mat == Material.PLAYER_HEAD && baseMeta instanceof SkullMeta skullMeta && !pack.skullTexture().isEmpty()) {
                PlayerProfile profile = Bukkit.createProfile(UUID.randomUUID());
                profile.setProperty(new ProfileProperty("textures", pack.skullTexture()));
                skullMeta.setPlayerProfile(profile);
            }
            if (pack.customModelData() > 0) {
                baseMeta.setCustomModelData(pack.customModelData());
            }
            if (!pack.itemModel().isEmpty()) {
                NamespacedKey modelKey = NamespacedKey.fromString(pack.itemModel());
                if (modelKey != null) {
                    baseMeta.setItemModel(modelKey);
                }
            }
            item.setItemMeta(baseMeta);
        }
        item.setAmount(1);
        ItemMeta meta = item.getItemMeta();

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

    public String getGiftBoxUuid(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(keyBoxUuid, PersistentDataType.STRING);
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
