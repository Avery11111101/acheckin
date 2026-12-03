package dev.avery.acheckin.gui.admin;

import dev.avery.acheckin.gui.GuiUtils;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * 全域系統設定箱子面板（完整對應 config.yml 所有設定項目）。
 */
public class AdminConfigMenu {
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");
    private final AdminPanelCoordinator coordinator;

    public AdminConfigMenu(AdminPanelCoordinator coordinator) {
        this.coordinator = coordinator;
    }

    public void open(Player player) {
        AdminGuiHolder holder = new AdminGuiHolder(AdminGuiHolder.PageType.CONFIG_MENU);
        Inventory inv = Bukkit.createInventory(holder, 54, GuiUtils.MM.deserialize("<light_purple><bold>全域系統設定 (config.yml)</bold></light_purple>"));
        holder.setInventory(inv);

        var cfg = coordinator.getConfigManager().getConfig();

        // Row 0：語系與簽到設定
        String lang = cfg.getString("language", "zh_TW");
        inv.setItem(0, GuiUtils.button(Material.BOOK, "<yellow>全伺服器語系</yellow>",
                List.of("<gray>目前：<white>" + lang + "</white>", "<green>點擊切換 zh_TW / en_US</green>")));

        boolean checkInEnabled = cfg.getBoolean("check-in.enabled", true);
        inv.setItem(1, toggleButton("每日簽到開關", checkInEnabled));

        String mode = cfg.getString("check-in.mode", "UTC_DAILY").toUpperCase(Locale.ROOT);
        inv.setItem(2, GuiUtils.button(Material.CLOCK, "<aqua>簽到重置模式</aqua>",
                List.of("<gray>目前：<yellow>" + mode + "</yellow>", "<green>點擊切換 UTC_DAILY / COOLDOWN_24H</green>")));

        inv.setItem(3, GuiUtils.button(Material.COMPASS, "<aqua>UTC 每日重置時間</aqua>",
                List.of("<gray>目前：<white>" + cfg.getString("check-in.utc-reset-time", "00:00") + "</white>", "<green>點擊輸入時間 (HH:mm)</green>")));

        inv.setItem(4, numericButton(Material.SAND, "<gold>冷卻小時數 (COOLDOWN_24H)</gold>",
                cfg.getLong("check-in.cooldown-hours", 24L) + " 小時"));

        inv.setItem(5, numericButton(Material.FEATHER, "<gold>連簽寬限小時數 (grace-hours)</gold>",
                cfg.getLong("check-in.grace-hours", 24L) + " 小時"));

        inv.setItem(6, toggleButton("登入未簽到提醒", cfg.getBoolean("check-in.join-notify.enabled", true)));

        inv.setItem(7, numericButton(Material.REPEATER, "<aqua>登入提醒延遲 (Ticks)</aqua>",
                cfg.getLong("check-in.join-notify.delay-ticks", 20L) + " ticks"));

        // Row 1：禮物盒與預設外觀
        inv.setItem(9, toggleButton("實體禮物盒功能", cfg.getBoolean("gift-box.enabled", true)));

        long defExpire = cfg.getLong("gift-box.default-expire-hours", 24L);
        inv.setItem(10, numericButton(Material.ENDER_PEARL, "<yellow>預設禮物盒效期</yellow>",
                defExpire <= 0 ? "永久有效 (0)" : defExpire + " 小時"));

        inv.setItem(11, toggleButton("防止禮物盒掉落消失", cfg.getBoolean("gift-box.prevent-despawn", false)));

        inv.setItem(12, GuiUtils.button(Material.ITEM_FRAME, "<light_purple>預設外觀材質</light_purple>",
                List.of("<gray>目前：<white>" + cfg.getString("gift-box.default-appearance.material", "PLAYER_HEAD") + "</white>",
                        "<green>點擊輸入 Material 名稱</green>")));

        String skull = cfg.getString("gift-box.default-appearance.skull-texture", "");
        inv.setItem(13, GuiUtils.button(Material.PLAYER_HEAD, "<light_purple>預設頭顱貼圖 (Base64)</light_purple>",
                List.of("<gray>目前：<white>" + (skull.isEmpty() ? "未設定" : "已設定 (" + skull.length() + " 字元)") + "</white>",
                        "<aqua>左鍵</aqua> <gray>輸入 Base64</gray>｜<red>右鍵</red> <gray>清除</gray>")));

        inv.setItem(14, numericButton(Material.PAINTING, "<light_purple>預設 CustomModelData</light_purple>",
                String.valueOf(cfg.getInt("gift-box.default-appearance.custom-model-data", 0))));

        String itemModel = cfg.getString("gift-box.default-appearance.item-model", "");
        inv.setItem(15, GuiUtils.button(Material.GLOW_ITEM_FRAME, "<light_purple>預設 ItemModel 鍵值</light_purple>",
                List.of("<gray>目前：<white>" + (itemModel.isEmpty() ? "未設定" : itemModel) + "</white>",
                        "<aqua>左鍵</aqua> <gray>輸入 namespace:key</gray>｜<red>右鍵</red> <gray>清除</gray>")));

        // Row 2：Discord Webhook
        inv.setItem(18, toggleButton("Discord Webhook 總開關", cfg.getBoolean("discord-webhook.enabled", false)));

        String url = cfg.getString("discord-webhook.url", "");
        inv.setItem(19, GuiUtils.button(Material.PAPER, "<blue>Webhook URL</blue>",
                List.of("<gray>目前：<white>" + maskUrl(url) + "</white>",
                        "<aqua>左鍵</aqua> <gray>輸入 URL</gray>｜<red>右鍵</red> <gray>清除</gray>")));

        inv.setItem(20, GuiUtils.button(Material.NAME_TAG, "<blue>Webhook 顯示名稱</blue>",
                List.of("<gray>目前：<white>" + cfg.getString("discord-webhook.username", "ACheckIn") + "</white>",
                        "<green>點擊修改</green>")));

        String avatar = cfg.getString("discord-webhook.avatar-url", "");
        inv.setItem(21, GuiUtils.button(Material.PAINTING, "<blue>Webhook 頭像網址</blue>",
                List.of("<gray>目前：<white>" + (avatar.isEmpty() ? "未設定" : "已設定") + "</white>",
                        "<aqua>左鍵</aqua> <gray>輸入網址</gray>｜<red>右鍵</red> <gray>清除</gray>")));

        inv.setItem(22, toggleButton("事件通知：每日簽到", cfg.getBoolean("discord-webhook.events.check-in", true)));
        inv.setItem(23, toggleButton("事件通知：開啟禮包", cfg.getBoolean("discord-webhook.events.pack-open", true)));
        inv.setItem(24, toggleButton("事件通知：開啟禮物盒", cfg.getBoolean("discord-webhook.events.gift-box-open", true)));
        inv.setItem(25, toggleButton("事件通知：管理員操作", cfg.getBoolean("discord-webhook.events.admin-action", true)));

        // Row 3：自動更新
        inv.setItem(27, toggleButton("自動檢查更新", cfg.getBoolean("updater.enabled", true)));
        inv.setItem(28, toggleButton("管理員登入更新提醒", cfg.getBoolean("updater.notify-admin-on-join", true)));

        String replaceMode = cfg.getString("updater.replace-mode", "DIRECT").toUpperCase(Locale.ROOT);
        inv.setItem(29, GuiUtils.button(Material.ANVIL, "<green>更新替換模式</green>",
                List.of("<gray>目前：<yellow>" + replaceMode + "</yellow>", "<green>點擊切換 DIRECT / UPDATE_FOLDER</green>")));

        GuiUtils.fillRow(inv, 45, Material.GRAY_STAINED_GLASS_PANE);
        inv.setItem(45, GuiUtils.button(Material.OAK_DOOR, "<yellow>返回主面板</yellow>", List.of()));
        player.openInventory(inv);
    }

    public void handleClick(Player player, InventoryClickEvent event) {
        event.setCancelled(true);
        int slot = event.getRawSlot();
        if (slot == 45) {
            coordinator.openMain(player);
            return;
        }
        var cfg = coordinator.getConfigManager().getConfig();
        ClickType click = event.getClick();

        switch (slot) {
            case 0 -> {
                String cur = cfg.getString("language", "zh_TW");
                cfg.set("language", "zh_TW".equalsIgnoreCase(cur) ? "en_US" : "zh_TW");
                saveAndRefresh(player, true, false);
            }
            case 1 -> togglePath(player, "check-in.enabled", true, false, false);
            case 2 -> {
                String cur = cfg.getString("check-in.mode", "UTC_DAILY").toUpperCase(Locale.ROOT);
                cfg.set("check-in.mode", "UTC_DAILY".equals(cur) ? "COOLDOWN_24H" : "UTC_DAILY");
                saveAndRefresh(player, false, false);
            }
            case 3 -> promptText(player, "請輸入 UTC 每日重置時間（格式 HH:mm，例如 00:00）：", input -> {
                try {
                    LocalTime parsed = LocalTime.parse(input.trim(), TIME_FMT);
                    cfg.set("check-in.utc-reset-time", parsed.format(TIME_FMT));
                } catch (Exception ignored) {
                }
            }, false);
            case 4 -> adjustLong(player, "check-in.cooldown-hours", 24L, 1L, 1L, click, "請輸入簽到冷卻小時數（>= 1）：", false);
            case 5 -> adjustLong(player, "check-in.grace-hours", 24L, 0L, 1L, click, "請輸入連簽寬限小時數（>= 0）：", false);
            case 6 -> togglePath(player, "check-in.join-notify.enabled", true, false, false);
            case 7 -> adjustLong(player, "check-in.join-notify.delay-ticks", 20L, 1L, 20L, click, "請輸入登入提醒延遲 Ticks（>= 1）：", false);

            case 9 -> togglePath(player, "gift-box.enabled", true, false, false);
            case 10 -> adjustLong(player, "gift-box.default-expire-hours", 24L, 0L, 1L, click, "請輸入預設禮物盒效期小時數（0 = 永久）：", true);
            case 11 -> togglePath(player, "gift-box.prevent-despawn", false, false, false);
            case 12 -> promptText(player, "請輸入預設禮物盒材質 Material（例如 PLAYER_HEAD、CHEST）：", input -> {
                Material mat = Material.matchMaterial(input.trim());
                if (mat != null && !mat.isAir()) {
                    cfg.set("gift-box.default-appearance.material", mat.name());
                }
            }, true);
            case 13 -> promptOrClear(player, click, "gift-box.default-appearance.skull-texture",
                    "請輸入預設頭顱 Base64 貼圖字串：", true);
            case 14 -> adjustLong(player, "gift-box.default-appearance.custom-model-data", 0L, 0L, Integer.MAX_VALUE, 1L, click,
                    "請輸入預設 CustomModelData（0 = 不使用）：", true);
            case 15 -> {
                if (click.isRightClick()) {
                    cfg.set("gift-box.default-appearance.item-model", "");
                    saveAndRefresh(player, false, true);
                } else {
                    promptText(player, "請輸入預設 ItemModel（例如 minecraft:bundle）：", input -> {
                        NamespacedKey key = NamespacedKey.fromString(input.trim());
                        if (key != null) {
                            cfg.set("gift-box.default-appearance.item-model", key.toString());
                        }
                    }, true);
                }
            }

            case 18 -> togglePath(player, "discord-webhook.enabled", false, false, false);
            case 19 -> promptOrClear(player, click, "discord-webhook.url", "請輸入 Discord Webhook URL：", false);
            case 20 -> promptText(player, "請輸入 Webhook 顯示名稱：",
                    input -> cfg.set("discord-webhook.username", input.trim()), false);
            case 21 -> promptOrClear(player, click, "discord-webhook.avatar-url", "請輸入 Webhook 頭像網址：", false);
            case 22 -> togglePath(player, "discord-webhook.events.check-in", true, false, false);
            case 23 -> togglePath(player, "discord-webhook.events.pack-open", true, false, false);
            case 24 -> togglePath(player, "discord-webhook.events.gift-box-open", true, false, false);
            case 25 -> togglePath(player, "discord-webhook.events.admin-action", true, false, false);

            case 27 -> togglePath(player, "updater.enabled", true, false, false);
            case 28 -> togglePath(player, "updater.notify-admin-on-join", true, false, false);
            case 29 -> {
                String cur = cfg.getString("updater.replace-mode", "DIRECT").toUpperCase(Locale.ROOT);
                cfg.set("updater.replace-mode", "DIRECT".equals(cur) ? "UPDATE_FOLDER" : "DIRECT");
                saveAndRefresh(player, false, false);
            }
        }
    }

    private void togglePath(Player player, String path, boolean def, boolean reloadLang, boolean reloadPacks) {
        var cfg = coordinator.getConfigManager().getConfig();
        cfg.set(path, !cfg.getBoolean(path, def));
        saveAndRefresh(player, reloadLang, reloadPacks);
    }

    private void adjustLong(Player player, String path, long def, long min, long step,
                            ClickType click, String prompt, boolean reloadPacks) {
        adjustLong(player, path, def, min, Long.MAX_VALUE, step, click, prompt, reloadPacks);
    }

    private void adjustLong(Player player, String path, long def, long min, long max, long step,
                            ClickType click, String prompt, boolean reloadPacks) {
        var cfg = coordinator.getConfigManager().getConfig();
        if (click == ClickType.SHIFT_LEFT) {
            promptText(player, prompt, input -> {
                try {
                    long val = Math.clamp(Long.parseLong(input.trim()), min, max);
                    cfg.set(path, val);
                } catch (NumberFormatException ignored) {
                }
            }, reloadPacks);
            return;
        }
        long cur = cfg.getLong(path, def);
        long next = Math.clamp(cur + (click.isLeftClick() ? step : -step), min, max);
        cfg.set(path, next);
        saveAndRefresh(player, false, reloadPacks);
    }

    private void promptOrClear(Player player, ClickType click, String path, String prompt, boolean reloadPacks) {
        if (click.isRightClick()) {
            coordinator.getConfigManager().getConfig().set(path, "");
            saveAndRefresh(player, false, reloadPacks);
            return;
        }
        promptText(player, prompt, input -> coordinator.getConfigManager().getConfig().set(path, input.trim()), reloadPacks);
    }

    private void promptText(Player player, String prompt, java.util.function.Consumer<String> updater, boolean reloadPacks) {
        coordinator.getPromptManager().prompt(player, prompt, input -> {
            updater.accept(input);
            saveAndRefresh(player, false, reloadPacks);
        }, () -> open(player));
    }

    private void saveAndRefresh(Player player, boolean reloadLang, boolean reloadPacks) {
        coordinator.getConfigManager().saveMainConfig();
        if (reloadLang) {
            coordinator.getMessageManager().reload();
        }
        if (reloadPacks) {
            coordinator.getPackManager().reload();
        }
        open(player);
    }

    private org.bukkit.inventory.ItemStack toggleButton(String label, boolean enabled) {
        return GuiUtils.button(
                enabled ? Material.LIME_DYE : Material.GRAY_DYE,
                (enabled ? "<green>✔ " : "<red>✘ ") + label + "</" + (enabled ? "green" : "red") + ">",
                List.of("<gray>目前狀態：" + (enabled ? "<green>已啟用</green>" : "<red>已停用</red>"), "<green>點擊切換</green>")
        );
    }

    private org.bukkit.inventory.ItemStack numericButton(Material mat, String title, String value) {
        return GuiUtils.button(mat, title, List.of(
                "<gray>目前：<yellow>" + value + "</yellow>",
                "<aqua>左鍵增加</aqua>｜<aqua>右鍵減少</aqua>",
                "<aqua>Shift + 左鍵</aqua> <gray>直接輸入數值</gray>"
        ));
    }

    private String maskUrl(String url) {
        if (url == null || url.isBlank()) return "未設定";
        if (url.length() <= 24) return "已設定";
        return url.substring(0, 20) + "...";
    }
}
