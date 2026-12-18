package dev.avery.acheckin.gui.admin;

import dev.avery.acheckin.checkin.CheckInManager;
import dev.avery.acheckin.gui.ChatPromptManager;
import dev.avery.acheckin.gui.GuiUtils;
import dev.avery.acheckin.i18n.MessageManager;
import dev.avery.acheckin.pack.DrawAnimationMode;
import dev.avery.acheckin.pack.LimitFormulaEvaluator;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.net.URI;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 全域系統設定箱子面板（完整對應 config.yml 所有設定項目，支援多語系與輸入驗證重試）。
 */
public class AdminConfigMenu {
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");
    private final AdminPanelCoordinator coordinator;

    public AdminConfigMenu(AdminPanelCoordinator coordinator) {
        this.coordinator = coordinator;
    }

    public void open(Player player) {
        MessageManager mm = coordinator.getMessageManager();
        AdminGuiHolder holder = new AdminGuiHolder(AdminGuiHolder.PageType.CONFIG_MENU);
        Inventory inv = Bukkit.createInventory(holder, 54, mm.get("admin-gui.config-menu-title"));
        holder.setInventory(inv);

        var cfg = coordinator.getConfigManager().getConfig();
        String notSet = mm.getPlain("admin-gui.not-set", Map.of());
        String configured = mm.getPlain("admin-gui.configured", Map.of());

        // Row 0：語系與簽到設定
        String lang = cfg.getString("language", "zh_TW");
        inv.setItem(0, GuiUtils.langButton(mm, Material.BOOK,
                "admin-gui.cfg-lang-name", Map.of(),
                "admin-gui.cfg-lang-lore", Map.of("%value%", lang)));

        boolean checkInEnabled = cfg.getBoolean("check-in.enabled", true);
        inv.setItem(1, toggleButton(mm, "admin-gui.cfg-checkin-enabled", checkInEnabled));

        String mode = cfg.getString("check-in.mode", "UTC_DAILY").toUpperCase(Locale.ROOT);
        inv.setItem(2, GuiUtils.langButton(mm, Material.CLOCK,
                "admin-gui.cfg-mode-name", Map.of(),
                "admin-gui.cfg-mode-lore", Map.of("%value%", mode)));

        inv.setItem(3, GuiUtils.langButton(mm, Material.COMPASS,
                "admin-gui.cfg-utc-time-name", Map.of(),
                "admin-gui.cfg-utc-time-lore", Map.of("%value%", cfg.getString("check-in.utc-reset-time", "00:00"))));

        inv.setItem(4, numericButton(mm, Material.SAND, "admin-gui.cfg-cooldown-name",
                mm.getPlain("admin-gui.unit-hours", Map.of("%value%", String.valueOf(cfg.getLong("check-in.cooldown-hours", 24L))))));

        inv.setItem(5, numericButton(mm, Material.FEATHER, "admin-gui.cfg-grace-name",
                mm.getPlain("admin-gui.unit-hours", Map.of("%value%", String.valueOf(cfg.getLong("check-in.grace-hours", 24L))))));

        inv.setItem(6, toggleButton(mm, "admin-gui.cfg-join-notify", cfg.getBoolean("check-in.join-notify.enabled", true)));

        inv.setItem(7, numericButton(mm, Material.REPEATER, "admin-gui.cfg-join-delay-name",
                mm.getPlain("admin-gui.unit-ticks", Map.of("%value%", String.valueOf(cfg.getLong("check-in.join-notify.delay-ticks", 20L))))));

        // Row 1：禮物盒與預設外觀
        inv.setItem(9, toggleButton(mm, "admin-gui.cfg-giftbox-enabled", cfg.getBoolean("gift-box.enabled", true)));

        long defExpire = cfg.getLong("gift-box.default-expire-hours", 24L);
        String expireText = defExpire <= 0
                ? mm.getPlain("admin-gui.unit-permanent", Map.of())
                : mm.getPlain("admin-gui.unit-hours", Map.of("%value%", String.valueOf(defExpire)));
        inv.setItem(10, numericButton(mm, Material.ENDER_PEARL, "admin-gui.cfg-default-expire-name", expireText));

        inv.setItem(11, toggleButton(mm, "admin-gui.cfg-prevent-despawn", cfg.getBoolean("gift-box.prevent-despawn", false)));

        inv.setItem(12, GuiUtils.langButton(mm, Material.ITEM_FRAME,
                "admin-gui.cfg-def-mat-name", Map.of(),
                "admin-gui.cfg-def-mat-lore", Map.of("%value%", cfg.getString("gift-box.default-appearance.material", "PLAYER_HEAD"))));

        String skull = cfg.getString("gift-box.default-appearance.skull-texture", "");
        String skullStatus = skull.isEmpty()
                ? notSet
                : mm.getPlain("admin-gui.configured-len", Map.of("%len%", String.valueOf(skull.length())));
        inv.setItem(13, GuiUtils.langButton(mm, Material.PLAYER_HEAD,
                "admin-gui.cfg-def-skull-name", Map.of(),
                "admin-gui.cfg-def-skull-lore", Map.of("%value%", skullStatus)));

        inv.setItem(14, numericButton(mm, Material.PAINTING, "admin-gui.cfg-def-cmd-name",
                String.valueOf(cfg.getInt("gift-box.default-appearance.custom-model-data", 0))));

        String itemModel = cfg.getString("gift-box.default-appearance.item-model", "");
        inv.setItem(15, GuiUtils.langButton(mm, Material.GLOW_ITEM_FRAME,
                "admin-gui.cfg-def-item-model-name", Map.of(),
                "admin-gui.cfg-def-item-model-lore", Map.of("%value%", itemModel.isEmpty() ? notSet : itemModel)));

        // Row 2：Discord Webhook
        inv.setItem(18, toggleButton(mm, "admin-gui.cfg-webhook-enabled", cfg.getBoolean("discord-webhook.enabled", false)));

        String url = cfg.getString("discord-webhook.url", "");
        inv.setItem(19, GuiUtils.langButton(mm, Material.PAPER,
                "admin-gui.cfg-webhook-url-name", Map.of(),
                "admin-gui.cfg-webhook-url-lore", Map.of("%value%", maskUrl(mm, url))));

        inv.setItem(20, GuiUtils.langButton(mm, Material.NAME_TAG,
                "admin-gui.cfg-webhook-username-name", Map.of(), Map.of(),
                "admin-gui.cfg-webhook-username-lore", Map.of(),
                Map.of("%value%", GuiUtils.safeUserComponent(cfg.getString("discord-webhook.username", "ACheckIn")))));

        String avatar = cfg.getString("discord-webhook.avatar-url", "");
        inv.setItem(21, GuiUtils.langButton(mm, Material.PAINTING,
                "admin-gui.cfg-webhook-avatar-name", Map.of(),
                "admin-gui.cfg-webhook-avatar-lore", Map.of("%value%", avatar.isEmpty() ? notSet : configured)));

        inv.setItem(22, toggleButton(mm, "admin-gui.cfg-evt-checkin", cfg.getBoolean("discord-webhook.events.check-in", true)));
        inv.setItem(23, toggleButton(mm, "admin-gui.cfg-evt-pack", cfg.getBoolean("discord-webhook.events.pack-open", true)));
        inv.setItem(24, toggleButton(mm, "admin-gui.cfg-evt-giftbox", cfg.getBoolean("discord-webhook.events.gift-box-open", true)));
        inv.setItem(25, toggleButton(mm, "admin-gui.cfg-evt-admin", cfg.getBoolean("discord-webhook.events.admin-action", true)));

        // Row 3：自動更新
        inv.setItem(27, toggleButton(mm, "admin-gui.cfg-updater-enabled", cfg.getBoolean("updater.enabled", true)));
        inv.setItem(28, toggleButton(mm, "admin-gui.cfg-updater-notify", cfg.getBoolean("updater.notify-admin-on-join", true)));

        String replaceMode = cfg.getString("updater.replace-mode", "DIRECT").toUpperCase(Locale.ROOT);
        inv.setItem(29, GuiUtils.langButton(mm, Material.ANVIL,
                "admin-gui.cfg-updater-mode-name", Map.of(),
                "admin-gui.cfg-updater-mode-lore", Map.of("%value%", replaceMode)));

        // Row 4：里程碑循環設定與抽獎動畫全域預設
        inv.setItem(36, toggleButton(mm, "admin-gui.cfg-cycle-streak",
                cfg.getBoolean("check-in.milestone-cycle.streak", false)));
        inv.setItem(37, toggleButton(mm, "admin-gui.cfg-cycle-cumulative",
                cfg.getBoolean("check-in.milestone-cycle.cumulative", false)));

        DrawAnimationMode defaultAnimMode = DrawAnimationMode.fromConfig(
                cfg.getString("pack-draw.default-animation-mode", "PSEUDO_RANDOM"));
        String animLabelKey = defaultAnimMode == DrawAnimationMode.TRUE_RANDOM
                ? "pack.draw-mode-true-name"
                : "pack.draw-mode-pseudo-name";
        inv.setItem(38, GuiUtils.langButton(mm, Material.COMPASS,
                "admin-gui.cfg-draw-anim-name", Map.of(),
                "admin-gui.cfg-draw-anim-lore", Map.of("%value%", mm.getPlain(animLabelKey, Map.of()))));

        // 補簽卡機制全域設定（槽位 39~43）
        inv.setItem(39, toggleButton(mm, "admin-gui.cfg-makeup-enabled",
                cfg.getBoolean("makeup.enabled", true)));

        String makeupStorageMode = coordinator.getConfigManager().getMakeupStorageMode();
        inv.setItem(40, GuiUtils.langButton(mm, Material.CHEST_MINECART,
                "admin-gui.cfg-makeup-storage-name", Map.of(),
                "admin-gui.cfg-makeup-storage-lore", Map.of("%value%", makeupStorageMode)));

        inv.setItem(41, toggleButton(mm, "admin-gui.cfg-makeup-rewards",
                cfg.getBoolean("makeup.grant-rewards", true)));

        int maxMakeupDays = coordinator.getConfigManager().getMaxMakeupDays();
        String maxDaysText = maxMakeupDays <= 0
                ? mm.getPlain("admin-gui.unit-unlimited", Map.of())
                : mm.getPlain("admin-gui.unit-days", Map.of("%value%", String.valueOf(maxMakeupDays)));
        inv.setItem(42, numericButton(mm, Material.CLOCK, "admin-gui.cfg-makeup-max-days-name", maxDaysText));

        String costFormula = coordinator.getConfigManager().getMakeupCostFormula();
        inv.setItem(43, GuiUtils.langButton(mm, Material.PAPER,
                "admin-gui.cfg-makeup-formula-name", Map.of(),
                "admin-gui.cfg-makeup-formula-lore", Map.of("%value%", costFormula)));

        GuiUtils.fillRow(inv, 45, Material.GRAY_STAINED_GLASS_PANE);
        inv.setItem(45, GuiUtils.button(Material.OAK_DOOR, mm.get("admin-gui.back-main"), List.of()));
        player.openInventory(inv);
    }

    public void handleClick(Player player, InventoryClickEvent event) {
        event.setCancelled(true);
        ClickType click = event.getClick();
        if (!GuiUtils.isLeftOrRight(click)) return;

        int slot = event.getRawSlot();
        if (slot == 45) {
            coordinator.openMain(player);
            return;
        }
        var cfg = coordinator.getConfigManager().getConfig();
        MessageManager mm = coordinator.getMessageManager();

        switch (slot) {
            case 0 -> {
                String cur = cfg.getString("language", "zh_TW");
                cfg.set("language", "zh_TW".equalsIgnoreCase(cur) ? "en_US" : "zh_TW");
                saveAndRefresh(player, true, false);
            }
            case 1 -> {
                boolean next = !cfg.getBoolean("check-in.enabled", true);
                cfg.set("check-in.enabled", next);
                saveAndRefresh(player, false, false);
                if (next) {
                    CheckInManager checkInManager = coordinator.getCheckInManager();
                    if (checkInManager != null) {
                        checkInManager.broadcastTodayCheckInTitle(null);
                    }
                }
            }
            case 2 -> {
                String cur = cfg.getString("check-in.mode", "UTC_DAILY").toUpperCase(Locale.ROOT);
                cfg.set("check-in.mode", "UTC_DAILY".equals(cur) ? "COOLDOWN_24H" : "UTC_DAILY");
                saveAndRefresh(player, false, false);
            }
            case 3 -> promptValidated(player, mm.getPlain("admin-gui.prompt-utc-time", Map.of()), input -> {
                try {
                    LocalTime parsed = LocalTime.parse(input.trim(), TIME_FMT);
                    cfg.set("check-in.utc-reset-time", parsed.format(TIME_FMT));
                    return null;
                } catch (Exception e) {
                    return mm.getPlain("admin-gui.err-invalid-time", Map.of());
                }
            }, false);
            case 4 -> adjustLong(player, "check-in.cooldown-hours", 24L, 1L, Long.MAX_VALUE, 1L, click,
                    mm.getPlain("admin-gui.prompt-cooldown-hours", Map.of()), false);
            case 5 -> adjustLong(player, "check-in.grace-hours", 24L, 0L, Long.MAX_VALUE, 1L, click,
                    mm.getPlain("admin-gui.prompt-grace-hours", Map.of()), false);
            case 6 -> togglePath(player, "check-in.join-notify.enabled", true, false, false);
            case 7 -> adjustLong(player, "check-in.join-notify.delay-ticks", 20L, 1L, Long.MAX_VALUE, 20L, click,
                    mm.getPlain("admin-gui.prompt-join-delay", Map.of()), false);

            case 9 -> togglePath(player, "gift-box.enabled", true, false, false);
            case 10 -> adjustLong(player, "gift-box.default-expire-hours", 24L, 0L, Long.MAX_VALUE, 1L, click,
                    mm.getPlain("admin-gui.prompt-default-expire", Map.of()), true);
            case 11 -> togglePath(player, "gift-box.prevent-despawn", false, false, false);
            case 12 -> promptValidated(player, mm.getPlain("admin-gui.prompt-default-material", Map.of()), input -> {
                Material mat = Material.matchMaterial(input.trim());
                if (mat == null || mat.isAir() || !mat.isItem()) {
                    return mm.getPlain("admin-gui.err-invalid-material", Map.of());
                }
                cfg.set("gift-box.default-appearance.material", mat.name());
                return null;
            }, true);
            case 13 -> promptOrClear(player, click, "gift-box.default-appearance.skull-texture",
                    mm.getPlain("admin-gui.prompt-skull-texture", Map.of()), false, true);
            case 14 -> adjustLong(player, "gift-box.default-appearance.custom-model-data", 0L, 0L, Integer.MAX_VALUE, 1L, click,
                    mm.getPlain("admin-gui.prompt-cmd", Map.of()), true);
            case 15 -> {
                if (click.isRightClick()) {
                    cfg.set("gift-box.default-appearance.item-model", "");
                    saveAndRefresh(player, false, true);
                } else {
                    promptValidated(player, mm.getPlain("admin-gui.prompt-item-model", Map.of()), input -> {
                        NamespacedKey key = NamespacedKey.fromString(input.trim());
                        if (key == null) {
                            return mm.getPlain("admin-gui.err-invalid-namespaced-key", Map.of());
                        }
                        cfg.set("gift-box.default-appearance.item-model", key.toString());
                        return null;
                    }, true);
                }
            }

            case 18 -> togglePath(player, "discord-webhook.enabled", false, false, false);
            case 19 -> promptOrClear(player, click, "discord-webhook.url",
                    mm.getPlain("admin-gui.prompt-webhook-url", Map.of()), true, false);
            case 20 -> promptValidated(player, mm.getPlain("admin-gui.prompt-webhook-username", Map.of()), input -> {
                String trimmed = input.trim();
                if (trimmed.isEmpty()) {
                    return mm.getPlain("admin-gui.err-empty-text", Map.of());
                }
                cfg.set("discord-webhook.username", trimmed);
                return null;
            }, false);
            case 21 -> promptOrClear(player, click, "discord-webhook.avatar-url",
                    mm.getPlain("admin-gui.prompt-webhook-avatar", Map.of()), true, false);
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
            case 36 -> togglePath(player, "check-in.milestone-cycle.streak", false, false, false);
            case 37 -> togglePath(player, "check-in.milestone-cycle.cumulative", false, false, false);
            case 38 -> {
                DrawAnimationMode current = DrawAnimationMode.fromConfig(
                        cfg.getString("pack-draw.default-animation-mode", "PSEUDO_RANDOM"));
                cfg.set("pack-draw.default-animation-mode", current.toggle().name());
                saveAndRefresh(player, false, false);
            }
            case 39 -> togglePath(player, "makeup.enabled", true, false, false);
            case 40 -> {
                String cur = coordinator.getConfigManager().getMakeupStorageMode();
                String next = switch (cur) {
                    case "BOTH" -> "SYSTEM";
                    case "SYSTEM" -> "ITEM";
                    default -> "BOTH";
                };
                cfg.set("makeup.storage-mode", next);
                saveAndRefresh(player, false, false);
            }
            case 41 -> togglePath(player, "makeup.grant-rewards", true, false, false);
            case 42 -> adjustLong(player, "makeup.max-makeup-days", 0L, 0L, 3650L, 1L, click,
                    mm.getPlain("admin-gui.prompt-makeup-max-days", Map.of()), false);
            case 43 -> promptValidated(player, mm.getPlain("admin-gui.prompt-makeup-formula", Map.of()), input -> {
                String trimmed = input.trim();
                if (!LimitFormulaEvaluator.isValidFormula(trimmed)) {
                    return mm.getPlain("admin-gui.err-invalid-formula", Map.of());
                }
                cfg.set("makeup.cost-formula", trimmed);
                return null;
            }, false);
        }
    }

    private void togglePath(Player player, String path, boolean def, boolean reloadLang, boolean reloadPacks) {
        var cfg = coordinator.getConfigManager().getConfig();
        cfg.set(path, !cfg.getBoolean(path, def));
        saveAndRefresh(player, reloadLang, reloadPacks);
    }

    private void adjustLong(Player player, String path, long def, long min, long max, long step,
                            ClickType click, String prompt, boolean reloadPacks) {
        var cfg = coordinator.getConfigManager().getConfig();
        MessageManager mm = coordinator.getMessageManager();
        if (click == ClickType.SHIFT_LEFT) {
            promptValidated(player, prompt, input -> {
                try {
                    long val = Long.parseLong(input.trim());
                    if (val < min || val > max) {
                        return max == Long.MAX_VALUE
                                ? mm.getPlain("admin-gui.err-invalid-int-min", Map.of("%min%", String.valueOf(min)))
                                : mm.getPlain("admin-gui.err-invalid-int-range", Map.of("%min%", String.valueOf(min), "%max%", String.valueOf(max)));
                    }
                    cfg.set(path, val);
                    return null;
                } catch (NumberFormatException e) {
                    return mm.getPlain("admin-gui.err-invalid-number", Map.of());
                }
            }, reloadPacks);
            return;
        }
        long cur = cfg.getLong(path, def);
        long next = Math.clamp(cur + (click.isLeftClick() ? step : -step), min, max);
        cfg.set(path, next);
        saveAndRefresh(player, false, reloadPacks);
    }

    private void promptOrClear(Player player, ClickType click, String path, String prompt, boolean requireUrl, boolean reloadPacks) {
        if (click.isRightClick()) {
            coordinator.getConfigManager().getConfig().set(path, "");
            saveAndRefresh(player, false, reloadPacks);
            return;
        }
        MessageManager mm = coordinator.getMessageManager();
        promptValidated(player, prompt, input -> {
            String trimmed = input.trim();
            if (trimmed.isEmpty()) {
                return mm.getPlain("admin-gui.err-empty-text", Map.of());
            }
            if (requireUrl && !isValidHttpUrl(trimmed)) {
                return mm.getPlain("admin-gui.err-invalid-url", Map.of());
            }
            coordinator.getConfigManager().getConfig().set(path, trimmed);
            return null;
        }, reloadPacks);
    }

    private boolean isValidHttpUrl(String raw) {
        String lower = raw.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            return false;
        }
        try {
            URI uri = URI.create(raw);
            return uri.getHost() != null && !uri.getHost().isBlank();
        } catch (Exception e) {
            return false;
        }
    }

    private void promptValidated(Player player, String prompt, ChatPromptManager.PromptValidator validator, boolean reloadPacks) {
        coordinator.getPromptManager().promptValidated(player, prompt, input -> {
            String err = validator.validateAndApply(input);
            if (err != null) {
                return err;
            }
            saveAndRefresh(player, false, reloadPacks);
            return null;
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

    private ItemStack toggleButton(MessageManager mm, String keyPrefix, boolean enabled) {
        String label = mm.getPlain(keyPrefix, Map.of());
        String statusStr = mm.getPlain(enabled ? "admin-gui.enabled" : "admin-gui.disabled", Map.of());
        Component title = mm.get(enabled ? "admin-gui.toggle-name-on" : "admin-gui.toggle-name-off",
                Map.of("%label%", label));
        List<Component> lore = GuiUtils.parseLoreList(mm, "admin-gui.toggle-lore",
                Map.of("%status%", statusStr), Map.of());
        return GuiUtils.button(enabled ? Material.LIME_DYE : Material.GRAY_DYE, title, lore);
    }

    private ItemStack numericButton(MessageManager mm, Material mat, String nameKey, String value) {
        return GuiUtils.langButton(mm, mat, nameKey, Map.of(),
                "admin-gui.numeric-lore", Map.of("%value%", value));
    }

    private String maskUrl(MessageManager mm, String url) {
        if (url == null || url.isBlank()) return mm.getPlain("admin-gui.not-set", Map.of());
        if (url.length() <= 24) return mm.getPlain("admin-gui.configured", Map.of());
        return url.substring(0, 20) + "...";
    }
}
