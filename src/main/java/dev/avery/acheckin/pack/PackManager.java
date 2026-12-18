package dev.avery.acheckin.pack;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import dev.avery.acheckin.checkin.MakeupCardService;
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
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Pattern;

public class PackManager {
    private static final DateTimeFormatter EXPIRE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'").withZone(ZoneOffset.UTC);
    private static final Pattern VALID_PLAYER_NAME = Pattern.compile("^\\.?[a-zA-Z0-9_]{3,16}$");
    private static final int PREVIEW_MAX_ITEMS = 45;

    private final JavaPlugin plugin;
    private final ConfigManager configManager;
    private final MessageManager messageManager;
    private final DiscordWebhookService webhookService;
    private final MiniMessage miniMessage = MiniMessage.miniMessage();

    private final NamespacedKey keyPackId;
    private final NamespacedKey keyBoxUuid;
    private final NamespacedKey keyExpireAt;

    private final Map<String, RandomPack> packs = new LinkedHashMap<>();
    private PackDrawAnimationMenu drawAnimationMenu;
    private MakeupCardService makeupCardService;

    public void setMakeupCardService(MakeupCardService makeupCardService) {
        this.makeupCardService = makeupCardService;
    }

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
            String rawDailyLimit = sec.getString("shop.daily-limit", "");
            String dailyLimitFormula = rawDailyLimit != null ? rawDailyLimit.trim() : "";
            int dailyLimit = 0;
            if (!dailyLimitFormula.isEmpty()) {
                try {
                    dailyLimit = Math.max(0, Integer.parseInt(dailyLimitFormula));
                } catch (NumberFormatException ignored) {
                }
            }
            int totalLimit = Math.max(0, sec.getInt("shop.total-limit", 0));

            List<PackCostItem> costItems = new ArrayList<>();
            ConfigurationSection reqSec = sec.getConfigurationSection("shop.required-items");
            if (reqSec != null) {
                for (String reqId : reqSec.getKeys(false)) {
                    ConfigurationSection rSec = reqSec.getConfigurationSection(reqId);
                    if (rSec == null) continue;
                    String itemBase64 = rSec.getString("item-base64", "");
                    ItemStack restored = (itemBase64 != null && !itemBase64.isBlank())
                            ? ItemSerializer.fromBase64(itemBase64)
                            : null;
                    boolean hasRestored = restored != null && !restored.getType().isAir();

                    Material mat = rSec.contains("material")
                            ? Material.matchMaterial(rSec.getString("material", ""))
                            : null;
                    if (mat == null || mat == Material.AIR || mat == Material.CAVE_AIR || mat == Material.VOID_AIR) {
                        mat = hasRestored ? restored.getType() : Material.STONE;
                    }
                    int amount = Math.max(1, rSec.getInt("amount", 1));
                    String name = rSec.contains("name")
                            ? rSec.getString("name", mat.name())
                            : (hasRestored ? ItemSerializer.getDisplayName(restored) : mat.name());
                    List<String> lore = rSec.contains("lore")
                            ? rSec.getStringList("lore")
                            : (hasRestored ? extractLoreStrings(restored) : List.of());
                    boolean matchNbt = rSec.getBoolean("match-nbt", hasRestored);
                    costItems.add(new PackCostItem(reqId, mat, amount, name, lore, itemBase64, matchNbt));
                }
            }

            List<PackEntry> entries = new ArrayList<>();
            double totalWeight = 0.0;

            ConfigurationSection entriesSec = sec.getConfigurationSection("entries");
            if (entriesSec != null) {
                for (String entryId : entriesSec.getKeys(false)) {
                    ConfigurationSection eSec = entriesSec.getConfigurationSection(entryId);
                    if (eSec == null) continue;
                    double rawWeight = eSec.getDouble("weight", 1.0);
                    double weight = (Double.isFinite(rawWeight) && rawWeight > 0.0) ? rawWeight : 0.0;
                    String itemBase64 = eSec.getString("item-base64", "");
                    ItemStack restored = (itemBase64 != null && !itemBase64.isBlank())
                            ? ItemSerializer.fromBase64(itemBase64)
                            : null;
                    boolean hasRestored = restored != null && !restored.getType().isAir();

                    Material mat = eSec.contains("material")
                            ? Material.matchMaterial(eSec.getString("material", ""))
                            : null;
                    if (mat == null || mat == Material.AIR || mat == Material.CAVE_AIR || mat == Material.VOID_AIR) {
                        mat = hasRestored ? restored.getType() : Material.STONE;
                    }
                    int amount = Math.max(1, eSec.getInt("amount", 1));
                    String name = eSec.contains("name")
                            ? eSec.getString("name", mat.name())
                            : (hasRestored ? ItemSerializer.getDisplayName(restored) : mat.name());
                    List<String> lore = eSec.contains("lore")
                            ? eSec.getStringList("lore")
                            : (hasRestored ? extractLoreStrings(restored) : List.of());
                    List<String> cmds = eSec.getStringList("commands");
                    int makeupCards = Math.max(0, eSec.getInt("makeup-cards", 0));
                    entries.add(new PackEntry(entryId, weight, mat, amount, name, lore, cmds, itemBase64, makeupCards));
                    if (weight > 0.0) {
                        totalWeight += weight;
                    }
                }
            }
            packs.put(packId, new RandomPack(
                    packId, displayName, mode, expireHours,
                    appMat, skullTex, cmd, itemModel, appItemBase64,
                    price, currency, dailyLimit, dailyLimitFormula, totalLimit,
                    costItems, entries, totalWeight
            ));
        }
    }

    public Collection<RandomPack> getAllPacks() {
        return Collections.unmodifiableCollection(packs.values());
    }

    /**
     * 建立新禮包並立即寫入 packs.yml（繼承全域預設禮物盒外觀與效期）。
     */
    public RandomPack createPack(String packId) {
        ConfigurationSection globalApp = configManager.getConfig().getConfigurationSection("gift-box.default-appearance");
        String defaultMat = globalApp != null ? globalApp.getString("material", "PLAYER_HEAD") : "PLAYER_HEAD";
        if (defaultMat == null || defaultMat.isBlank()) {
            defaultMat = "PLAYER_HEAD";
        }
        String defaultSkull = globalApp != null ? globalApp.getString("skull-texture", "") : "";
        int defaultCmd = globalApp != null ? globalApp.getInt("custom-model-data", 0) : 0;
        String defaultItemModel = globalApp != null ? globalApp.getString("item-model", "") : "";
        long defaultExpire = configManager.getDefaultGiftBoxExpireHours();

        RandomPack created = new RandomPack(
                packId, "<gold><bold>" + packId + "</bold></gold>", PackMode.RANDOM,
                defaultExpire, defaultMat, defaultSkull, defaultCmd, defaultItemModel, "",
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
     * 清除指定禮包的禮物盒外觀覆寫，使其恢復繼承 config.yml 的全域預設外觀。
     */
    public void clearAppearanceOverride(String packId) {
        RandomPack pack = packs.get(packId);
        if (pack == null) return;
        ConfigurationSection globalApp = configManager.getConfig().getConfigurationSection("gift-box.default-appearance");
        String defaultMat = globalApp != null ? globalApp.getString("material", "PLAYER_HEAD") : "PLAYER_HEAD";
        String defaultSkull = globalApp != null ? globalApp.getString("skull-texture", "") : "";
        int defaultCmd = globalApp != null ? globalApp.getInt("custom-model-data", 0) : 0;
        String defaultItemModel = globalApp != null ? globalApp.getString("item-model", "") : "";
        savePack(new RandomPack(
                pack.id(), pack.displayName(), pack.mode(), pack.expireHours(),
                defaultMat, defaultSkull, defaultCmd, defaultItemModel, "",
                pack.price(), pack.currency(), pack.dailyLimit(), pack.dailyLimitFormula(), pack.totalLimit(),
                pack.costItems(), pack.entries(), pack.totalWeight()
        ));
    }

    /**
     * 清除指定禮包的禮物盒有效期限覆寫，使其恢復繼承 config.yml 的預設效期。
     */
    public void clearExpireOverride(String packId) {
        RandomPack pack = packs.get(packId);
        if (pack == null) return;
        savePack(new RandomPack(
                pack.id(), pack.displayName(), pack.mode(), configManager.getDefaultGiftBoxExpireHours(),
                pack.appearanceMaterial(), pack.skullTexture(), pack.customModelData(), pack.itemModel(),
                pack.appearanceItemBase64(), pack.price(), pack.currency(), pack.dailyLimit(), pack.dailyLimitFormula(), pack.totalLimit(),
                pack.costItems(), pack.entries(), pack.totalWeight()
        ));
    }

    /**
     * 將 RandomPack 完整寫回 packs.yml 並更新快取（保留零權重項目與全域預設繼承）。
     */
    public void savePack(RandomPack pack) {
        var cfg = configManager.getPacksConfig();
        RandomPack previousPack = packs.get(pack.id());
        String base = "packs." + pack.id();
        cfg.set(base, null);
        cfg.set(base + ".display-name", pack.displayName());
        cfg.set(base + ".mode", pack.mode().name());

        long defaultExpire = configManager.getDefaultGiftBoxExpireHours();
        if (pack.expireHours() != defaultExpire) {
            cfg.set(base + ".expire-hours", pack.expireHours());
        }

        ConfigurationSection globalApp = configManager.getConfig().getConfigurationSection("gift-box.default-appearance");
        String globalMat = globalApp != null ? globalApp.getString("material", "PLAYER_HEAD") : "PLAYER_HEAD";
        String globalSkull = globalApp != null ? globalApp.getString("skull-texture", "") : "";
        int globalCmd = globalApp != null ? globalApp.getInt("custom-model-data", 0) : 0;
        String globalItemModel = globalApp != null ? globalApp.getString("item-model", "") : "";

        if (pack.appearanceMaterial() != null && !pack.appearanceMaterial().isBlank()
                && !pack.appearanceMaterial().equalsIgnoreCase(globalMat)) {
            cfg.set(base + ".appearance.material", pack.appearanceMaterial());
        }
        if (pack.skullTexture() != null && !pack.skullTexture().isBlank()
                && !pack.skullTexture().equals(globalSkull)) {
            cfg.set(base + ".appearance.skull-texture", pack.skullTexture());
        }
        if (pack.customModelData() != globalCmd) {
            cfg.set(base + ".appearance.custom-model-data", pack.customModelData());
        }
        if (pack.itemModel() != null && !pack.itemModel().isBlank()
                && !pack.itemModel().equals(globalItemModel)) {
            cfg.set(base + ".appearance.item-model", pack.itemModel());
        }
        if (pack.appearanceItemBase64() != null && !pack.appearanceItemBase64().isBlank()) {
            cfg.set(base + ".appearance.item-base64", pack.appearanceItemBase64());
        }

        String dailyExpr = pack.effectiveDailyLimitExpression();
        if (pack.price() > 0.0 || pack.hasDailyLimit() || pack.totalLimit() > 0
                || !pack.costItems().isEmpty()
                || (pack.currency() != null && pack.currency() != CurrencyType.VAULT)) {
            cfg.set(base + ".shop.price", pack.price());
            cfg.set(base + ".shop.currency", (pack.currency() != null ? pack.currency() : CurrencyType.VAULT).name());
            if (dailyExpr.isBlank()) {
                cfg.set(base + ".shop.daily-limit", 0);
            } else if (LimitFormulaEvaluator.isStaticInteger(dailyExpr)) {
                cfg.set(base + ".shop.daily-limit", Integer.parseInt(dailyExpr));
            } else {
                cfg.set(base + ".shop.daily-limit", dailyExpr);
            }
            cfg.set(base + ".shop.total-limit", pack.totalLimit());

            for (PackCostItem cost : pack.costItems()) {
                String rBase = base + ".shop.required-items." + cost.id();
                cfg.set(rBase + ".material", cost.material().name());
                cfg.set(rBase + ".amount", cost.amount());
                cfg.set(rBase + ".match-nbt", cost.matchNbt());
                if (cost.itemBase64() != null && !cost.itemBase64().isBlank()) {
                    cfg.set(rBase + ".item-base64", cost.itemBase64());
                } else {
                    if (!cost.displayName().isBlank() && !cost.displayName().equals(cost.material().name())) {
                        cfg.set(rBase + ".name", cost.displayName());
                    }
                    if (!cost.lore().isEmpty()) {
                        cfg.set(rBase + ".lore", cost.lore());
                    }
                }
            }
        }

        double totalWeight = 0.0;
        List<PackEntry> normalizedEntries = new ArrayList<>(pack.entries().size());
        for (PackEntry entry : pack.entries()) {
            PackEntry normalized = normalizeEntryForSave(entry, previousPack);
            normalizedEntries.add(normalized);

            String eBase = base + ".entries." + normalized.id();
            cfg.set(eBase + ".weight", normalized.weight());
            cfg.set(eBase + ".amount", normalized.amount());
            cfg.set(eBase + ".material", normalized.material().name());
            if (normalized.serializedItem() != null && !normalized.serializedItem().isBlank()) {
                cfg.set(eBase + ".item-base64", normalized.serializedItem());
            } else {
                if (normalized.hasCustomDisplayName()) {
                    cfg.set(eBase + ".name", normalized.displayName());
                }
                if (normalized.lore() != null && !normalized.lore().isEmpty()) {
                    cfg.set(eBase + ".lore", normalized.lore());
                }
            }
            if (normalized.commands() != null && !normalized.commands().isEmpty()) {
                cfg.set(eBase + ".commands", normalized.commands());
            }
            if (normalized.makeupCards() > 0) {
                cfg.set(eBase + ".makeup-cards", normalized.makeupCards());
            }
            if (Double.isFinite(normalized.weight()) && normalized.weight() > 0.0) {
                totalWeight += normalized.weight();
            }
        }
        configManager.savePacksConfig();
        packs.put(pack.id(), new RandomPack(
                pack.id(), pack.displayName(), pack.mode(), pack.expireHours(),
                pack.appearanceMaterial(), pack.skullTexture(), pack.customModelData(), pack.itemModel(),
                pack.appearanceItemBase64(),
                pack.price(), pack.currency(), pack.dailyLimit(), pack.dailyLimitFormula(), pack.totalLimit(),
                pack.costItems(), List.copyOf(normalizedEntries), totalWeight
        ));
    }

    private PackEntry normalizeEntryForSave(PackEntry entry, RandomPack previousPack) {
        double safeWeight = (Double.isFinite(entry.weight()) && entry.weight() > 0.0) ? entry.weight() : 0.0;
        int safeMakeupCards = Math.max(0, entry.makeupCards());
        if (entry.serializedItem() == null || entry.serializedItem().isBlank()) {
            return new PackEntry(entry.id(), safeWeight, entry.material(), entry.amount(),
                    entry.displayName(), entry.lore(), entry.commands(), "", safeMakeupCards);
        }
        ItemStack restored = ItemSerializer.fromBase64(entry.serializedItem());
        if (restored == null || restored.getType().isAir()) {
            return new PackEntry(entry.id(), safeWeight, entry.material(), entry.amount(),
                    entry.displayName(), entry.lore(), entry.commands(), entry.serializedItem(), safeMakeupCards);
        }

        List<String> restoredLore = extractLoreStrings(restored);
        List<String> incomingLore = entry.lore() != null ? entry.lore() : List.of();
        PackEntry prevEntry = findEntryById(previousPack, entry.id());
        boolean loreExplicitlyCleared = incomingLore.isEmpty() && prevEntry != null && !prevEntry.lore().isEmpty();

        String updatedBase64 = entry.serializedItem();
        List<String> effectiveLore = restoredLore;
        if (!incomingLore.isEmpty() && !incomingLore.equals(restoredLore)) {
            ItemMeta meta = restored.getItemMeta();
            if (meta != null) {
                List<Component> loreComps = new ArrayList<>(incomingLore.size());
                for (String line : incomingLore) {
                    loreComps.add(miniMessage.deserialize(line).decoration(TextDecoration.ITALIC, false));
                }
                meta.lore(loreComps);
                restored.setItemMeta(meta);
                String reencoded = ItemSerializer.toBase64(restored);
                if (reencoded != null) {
                    updatedBase64 = reencoded;
                }
            }
            effectiveLore = incomingLore;
        } else if (loreExplicitlyCleared && !restoredLore.isEmpty()) {
            ItemMeta meta = restored.getItemMeta();
            if (meta != null) {
                meta.lore(null);
                restored.setItemMeta(meta);
                String reencoded = ItemSerializer.toBase64(restored);
                if (reencoded != null) {
                    updatedBase64 = reencoded;
                }
            }
            effectiveLore = List.of();
        }

        return new PackEntry(
                entry.id(), safeWeight, restored.getType(), entry.amount(),
                ItemSerializer.getDisplayName(restored), effectiveLore, entry.commands(), updatedBase64, safeMakeupCards
        );
    }

    private PackEntry findEntryById(RandomPack pack, String entryId) {
        if (pack == null || entryId == null) return null;
        for (PackEntry e : pack.entries()) {
            if (entryId.equals(e.id())) {
                return e;
            }
        }
        return null;
    }

    private List<String> extractLoreStrings(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return List.of();
        ItemMeta meta = item.getItemMeta();
        if (meta == null || !meta.hasLore() || meta.lore() == null) return List.of();
        List<Component> comps = meta.lore();
        List<String> lines = new ArrayList<>(comps.size());
        for (Component c : comps) {
            lines.add(miniMessage.serialize(c));
        }
        return lines;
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
        boolean isGiftBoxPreview = boxUuid != null && !boxUuid.isBlank();
        boolean hasPerm = isGiftBoxPreview
                ? (player.hasPermission("acheckin.use") || player.hasPermission("acheckin.admin"))
                : (player.hasPermission("acheckin.preview") || player.hasPermission("acheckin.admin"));
        if (!hasPerm) {
            messageManager.send(player, "admin.no-permission");
            return;
        }
        RandomPack pack = packs.get(packId);
        if (pack == null) {
            messageManager.send(player, "pack.not-found", Map.of("%pack%", packId));
            return;
        }

        boolean hasValidEntries = !pack.entries().isEmpty()
                && (pack.mode() == PackMode.ALL || pack.entries().stream().anyMatch(e -> e.weight() > 0.0));
        if (!hasValidEntries) {
            messageManager.send(
                    player,
                    "pack.empty",
                    Map.of(),
                    Map.of("%pack%", miniMessage.deserialize(pack.displayName()))
            );
            return;
        }

        int rows = Math.max(2, Math.min(6, (int) Math.ceil((Math.min(pack.entries().size(), PREVIEW_MAX_ITEMS) + 9) / 9.0)));
        int size = rows * 9;
        int openSlot = isGiftBoxPreview ? size - 6 : -1;
        int closeSlot = isGiftBoxPreview ? size - 4 : size - 5;

        PackPreviewHolder holder = new PackPreviewHolder(packId, boxUuid, openSlot, closeSlot);
        Component title = messageManager.get(
                "pack.preview-title",
                Map.of(),
                Map.of("%pack%", miniMessage.deserialize(pack.displayName()))
        );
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

        if (isGiftBoxPreview) {
            ItemStack openBtn = new ItemStack(Material.LIME_CONCRETE);
            ItemMeta openMeta = openBtn.getItemMeta();
            if (openMeta != null) {
                openMeta.displayName(messageManager.get("pack.preview-open", Map.of()).decoration(TextDecoration.ITALIC, false));
                openMeta.lore(List.of(messageManager.get("pack.preview-open-lore", Map.of()).decoration(TextDecoration.ITALIC, false)));
                openBtn.setItemMeta(openMeta);
            }
            inv.setItem(openSlot, openBtn);
        }

        ItemStack closeBtn = new ItemStack(Material.BARRIER);
        ItemMeta closeMeta = closeBtn.getItemMeta();
        if (closeMeta != null) {
            closeMeta.displayName(messageManager.get("pack.preview-close", Map.of()).decoration(TextDecoration.ITALIC, false));
            closeBtn.setItemMeta(closeMeta);
        }
        inv.setItem(closeSlot, closeBtn);

        if (pack.entries().size() > PREVIEW_MAX_ITEMS) {
            ItemStack notice = new ItemStack(Material.PAPER);
            ItemMeta noticeMeta = notice.getItemMeta();
            if (noticeMeta != null) {
                noticeMeta.displayName(messageManager.get("pack.preview-truncated", Map.of())
                        .decoration(TextDecoration.ITALIC, false));
                noticeMeta.lore(List.of(messageManager.get("pack.preview-truncated-lore", Map.of(
                        "%shown%", String.valueOf(PREVIEW_MAX_ITEMS),
                        "%total%", String.valueOf(pack.entries().size())
                )).decoration(TextDecoration.ITALIC, false)));
                notice.setItemMeta(noticeMeta);
            }
            inv.setItem(size - 1, notice);
        }

        player.openInventory(inv);
    }

    /**
     * 依權重隨機抽取單一有效獎勵項目（明確跳過 weight <= 0 的項目）。
     */
    public PackEntry rollEntry(RandomPack pack) {
        return rollEntry(pack, ThreadLocalRandom.current());
    }

    /**
     * 使用指定的隨機數產生器依權重抽取單一有效獎勵項目（供確定性種子抽獎與測試共用）。
     */
    public PackEntry rollEntry(RandomPack pack, Random random) {
        if (pack == null || pack.entries().isEmpty()) {
            return null;
        }
        Random rng = random != null ? random : ThreadLocalRandom.current();
        List<PackEntry> validEntries = new ArrayList<>();
        double effectiveTotal = 0.0;
        for (PackEntry entry : pack.entries()) {
            if (Double.isFinite(entry.weight()) && entry.weight() > 0.0) {
                validEntries.add(entry);
                effectiveTotal += entry.weight();
            }
        }
        if (validEntries.isEmpty() || effectiveTotal <= 0.0) {
            return null;
        }
        double roll = rng.nextDouble() * effectiveTotal;
        double cumulative = 0.0;
        for (PackEntry entry : validEntries) {
            cumulative += entry.weight();
            if (roll < cumulative) {
                return entry;
            }
        }
        return validEntries.get(validEntries.size() - 1);
    }

    public String getPlainPackName(RandomPack pack) {
        if (pack == null) return "pack";
        String plain = messageManager.stripMiniMessageTags(pack.displayName());
        return (plain == null || plain.isBlank()) ? pack.id() : plain;
    }

    public void setDrawAnimationMenu(PackDrawAnimationMenu drawAnimationMenu) {
        this.drawAnimationMenu = drawAnimationMenu;
    }

    public boolean isDrawAnimationActive(UUID playerUuid) {
        return drawAnimationMenu != null && drawAnimationMenu.isDrawingOrPending(playerUuid);
    }

    /**
     * 若為 RANDOM 模式且已掛載抽獎動畫介面，則播放 6x9 箱子動畫抽獎；否則直接發放。
     */
    public void openPackAnimated(Player player, String packId, boolean isGiftBox, int streak, int totalDays) {
        RandomPack pack = packs.get(packId);
        if (pack != null && pack.mode() == PackMode.RANDOM && drawAnimationMenu != null
                && !drawAnimationMenu.isDrawingOrPending(player.getUniqueId())) {
            drawAnimationMenu.startDraw(player, packId, isGiftBox, streak, totalDays);
            return;
        }
        openPackDirect(player, packId, isGiftBox, streak, totalDays);
    }

    public void openPackDirect(Player player, String packId, boolean isGiftBox) {
        openPackDirect(player, packId, isGiftBox, 0, 0);
    }

    public void openPackDirect(Player player, String packId, boolean isGiftBox, int streak, int totalDays) {
        RandomPack pack = packs.get(packId);
        if (pack == null) {
            messageManager.send(player, "pack.not-found", Map.of("%pack%", packId));
            return;
        }
        if (pack.entries().isEmpty()) {
            messageManager.send(
                    player,
                    "pack.empty",
                    Map.of(),
                    Map.of("%pack%", miniMessage.deserialize(pack.displayName()))
            );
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
                grantEntry(player, entry, streak, totalDays);
                componentLabels.add(entry.resolveDisplayComponent(miniMessage));
                labels.add(entry.resolveDisplayLabel(miniMessage));
            }
            String sep = messageManager.isZh() ? "、" : ", ";
            rewardComponent = Component.join(
                    JoinConfiguration.separator(miniMessage.deserialize("<gray>" + sep + "</gray>")),
                    componentLabels
            );
            rewardLabel = String.join("<gray>" + sep + "</gray>", labels);
            fallbackId = packId;
        } else {
            // 隨機抽取模式：依權重加權隨機抽取一項獎勵
            PackEntry chosen = rollEntry(pack);
            if (chosen == null) {
                messageManager.send(
                        player,
                        "pack.empty",
                        Map.of(),
                        Map.of("%pack%", miniMessage.deserialize(pack.displayName()))
                );
                return;
            }
            deliverSingleEntryResult(player, pack, chosen, isGiftBox, streak, totalDays);
            return;
        }

        notifyPackOpened(player, pack, rewardComponent, rewardLabel, fallbackId, isGiftBox);
    }

    /**
     * 發放單一隨機抽中的獎勵項目，並播放音效、發送聊天室通知與 Discord Webhook。
     */
    public void deliverSingleEntryResult(
            Player player,
            RandomPack pack,
            PackEntry chosen,
            boolean isGiftBox,
            int streak,
            int totalDays
    ) {
        grantEntry(player, chosen, streak, totalDays);
        Component rewardComponent = chosen.resolveDisplayComponent(miniMessage);
        String rewardLabel = chosen.resolveDisplayLabel(miniMessage);
        notifyPackOpened(player, pack, rewardComponent, rewardLabel, chosen.id(), isGiftBox);
    }

    private void notifyPackOpened(
            Player player,
            RandomPack pack,
            Component rewardComponent,
            String rewardLabel,
            String fallbackId,
            boolean isGiftBox
    ) {
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.2f);
        messageManager.send(
                player,
                "pack.opened",
                Map.of(),
                Map.of(
                        "%pack%", miniMessage.deserialize(pack.displayName()),
                        "%reward%", rewardComponent
                )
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
                        "%pack%", packName.isEmpty() ? pack.id() : packName,
                        "%reward%", rewardName.isEmpty() ? fallbackId : rewardName
                )
        );
    }

    /**
     * 發放單一禮包項目給玩家（無指令則給物品，有指令則以控制台執行）。
     */
    private void grantEntry(Player player, PackEntry entry, int streak, int totalDays) {
        if (entry.makeupCards() > 0 && makeupCardService != null) {
            makeupCardService.giveMakeupCards(player, entry.makeupCards(), MakeupCardService.DeliveryMode.AUTO);
        }
        if (entry.commands().isEmpty()) {
            giveItemSafe(player, entry.buildItemStack(miniMessage));
            return;
        }
        if (!VALID_PLAYER_NAME.matcher(player.getName()).matches()) {
            plugin.getLogger().warning("Blocked pack console commands for invalid player name: " + player.getName());
            return;
        }
        for (String cmd : entry.commands()) {
            if (cmd == null) continue;
            String parsed = cmd.trim();
            if (parsed.startsWith("/")) {
                parsed = parsed.substring(1).trim();
            }
            if (parsed.isEmpty()) continue;
            parsed = parsed.replace("%player%", player.getName())
                    .replace("%streak%", String.valueOf(streak))
                    .replace("%total%", String.valueOf(totalDays));
            boolean ok = Bukkit.dispatchCommand(Bukkit.getConsoleSender(), parsed);
            if (!ok) {
                plugin.getLogger().warning("Pack entry '" + entry.id() + "' command returned false: " + parsed);
            }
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
            Material mat = pack.appearanceMaterial() != null ? Material.matchMaterial(pack.appearanceMaterial()) : null;
            if (mat == null || mat.isAir()) {
                plugin.getLogger().warning("Invalid or AIR gift-box material '" + pack.appearanceMaterial()
                        + "' for pack '" + packId + "', falling back to CHEST.");
                mat = Material.CHEST;
            }
            item = new ItemStack(mat);
            ItemMeta baseMeta = item.getItemMeta();
            if (baseMeta != null) {
                if (mat == Material.PLAYER_HEAD && baseMeta instanceof SkullMeta skullMeta
                        && pack.skullTexture() != null && !pack.skullTexture().isEmpty()) {
                    PlayerProfile profile = Bukkit.createProfile(UUID.randomUUID());
                    profile.setProperty(new ProfileProperty("textures", pack.skullTexture()));
                    skullMeta.setPlayerProfile(profile);
                }
                if (pack.customModelData() > 0) {
                    baseMeta.setCustomModelData(pack.customModelData());
                }
                if (pack.itemModel() != null && !pack.itemModel().isEmpty()) {
                    NamespacedKey modelKey = NamespacedKey.fromString(pack.itemModel());
                    if (modelKey != null) {
                        baseMeta.setItemModel(modelKey);
                    }
                }
                item.setItemMeta(baseMeta);
            }
        }
        item.setAmount(1);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            plugin.getLogger().warning("Gift-box ItemMeta was null for pack '" + packId + "', falling back to CHEST.");
            item = new ItemStack(Material.CHEST);
            meta = item.getItemMeta();
            if (meta == null) return null;
        }

        meta.displayName(miniMessage.deserialize(pack.displayName()).decoration(TextDecoration.ITALIC, false));

        long expireAt = pack.expireHours() > 0
                ? System.currentTimeMillis() + (pack.expireHours() * 3600_000L)
                : 0L;

        List<Component> lore = new ArrayList<>();
        lore.add(messageManager.get(
                "giftbox.lore-pack",
                Map.of(),
                Map.of("%pack%", miniMessage.deserialize(pack.displayName()))
        ).decoration(TextDecoration.ITALIC, false));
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
        if (item == null || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(keyPackId, PersistentDataType.STRING);
    }

    public String getGiftBoxUuid(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(keyBoxUuid, PersistentDataType.STRING);
    }

    public boolean isGiftBoxExpired(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        Long expireAt = item.getItemMeta().getPersistentDataContainer().get(keyExpireAt, PersistentDataType.LONG);
        return expireAt != null && expireAt > 0 && System.currentTimeMillis() > expireAt;
    }

    public void giveItemSafe(Player player, ItemStack item) {
        if (item == null || item.getType().isAir()) return;
        Map<Integer, ItemStack> leftovers = player.getInventory().addItem(item);
        if (!leftovers.isEmpty()) {
            for (ItemStack leftover : leftovers.values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), leftover);
            }
            player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.7f, 0.8f);
            messageManager.send(player, "pack.inventory-full-dropped");
        }
    }
}
