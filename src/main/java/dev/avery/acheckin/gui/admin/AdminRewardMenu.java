package dev.avery.acheckin.gui.admin;

import dev.avery.acheckin.checkin.MilestoneHelper;
import dev.avery.acheckin.gui.GuiUtils;
import dev.avery.acheckin.i18n.MessageManager;
import dev.avery.acheckin.pack.ItemSerializer;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * 每日簽到、連續里程碑、累積里程碑獎勵編輯面板。
 */
public class AdminRewardMenu {
    private static final int PAGE_SIZE = 45;
    private final AdminPanelCoordinator coordinator;

    public AdminRewardMenu(AdminPanelCoordinator coordinator) {
        this.coordinator = coordinator;
    }

    public void openList(Player player, int page) {
        MessageManager mm = coordinator.getMessageManager();
        List<String> sectionPaths = collectRewardSections();
        int totalPages = Math.max(1, (int) Math.ceil(sectionPaths.size() / (double) PAGE_SIZE));
        int safePage = Math.max(0, Math.min(page, totalPages - 1));

        AdminGuiHolder holder = new AdminGuiHolder(AdminGuiHolder.PageType.REWARD_LIST, "", "", safePage,
                AdminGuiHolder.ContentEditMode.WEIGHT, safePage, "");
        Inventory inv = Bukkit.createInventory(holder, 54, mm.get("admin-gui.reward-list-title"));
        holder.setInventory(inv);

        int start = safePage * PAGE_SIZE;
        var cfg = coordinator.getConfigManager().getRewardsConfig();

        for (int i = 0; i < PAGE_SIZE && start + i < sectionPaths.size(); i++) {
            String path = sectionPaths.get(start + i);
            Material icon = path.equals("daily") ? Material.SUNFLOWER
                    : (path.startsWith("streak.") ? Material.BLAZE_POWDER : Material.NETHER_STAR);
            Component title = formatSectionTitle(mm, path);
            List<Component> lore = new ArrayList<>(GuiUtils.parseLoreList(mm, "admin-gui.reward-list-item-lore", Map.of(
                    "%items%", String.valueOf(cfg.getStringList(path + ".items").size()),
                    "%packs%", String.valueOf(cfg.getStringList(path + ".packs").size()),
                    "%boxes%", String.valueOf(cfg.getStringList(path + ".gift-boxes").size()),
                    "%commands%", String.valueOf(cfg.getStringList(path + ".commands").size())
            ), Map.of()));
            if (!"daily".equals(path)) {
                String rootKey = path.startsWith("streak.") ? "streak" : "cumulative";
                boolean cycleEnabled = MilestoneHelper.isMilestoneCycleEnabled(
                        coordinator.getConfigManager(), rootKey, cfg.getConfigurationSection(path));
                lore.add(0, GuiUtils.noItalic(mm.get(cycleEnabled
                        ? "admin-gui.reward-list-cycle-on"
                        : "admin-gui.reward-list-cycle-off")));
            }
            inv.setItem(i, GuiUtils.button(icon, title, lore));
        }

        GuiUtils.fillRow(inv, 45, Material.GRAY_STAINED_GLASS_PANE);
        if (safePage > 0) {
            inv.setItem(45, GuiUtils.button(Material.ARROW, mm.get("admin-gui.prev-page"), List.of()));
        }
        inv.setItem(46, GuiUtils.langButton(mm, Material.PAPER,
                "admin-gui.page-info", Map.of("%page%", String.valueOf(safePage + 1), "%total%", String.valueOf(totalPages)),
                "admin-gui.page-info-lore", Map.of("%count%", String.valueOf(sectionPaths.size()))));
        inv.setItem(47, GuiUtils.langButton(mm, Material.BLAZE_POWDER,
                "admin-gui.reward-add-streak-name", Map.of(),
                "admin-gui.reward-add-streak-lore", Map.of()));
        boolean streakCycle = coordinator.getConfigManager().isStreakMilestoneCycleEnabled();
        inv.setItem(48, GuiUtils.langButton(mm, streakCycle ? Material.LIME_DYE : Material.GRAY_DYE,
                streakCycle ? "admin-gui.reward-cycle-streak-on" : "admin-gui.reward-cycle-streak-off", Map.of(),
                "admin-gui.reward-cycle-toggle-lore", Map.of()));
        inv.setItem(49, GuiUtils.button(Material.OAK_DOOR, mm.get("admin-gui.back-main"), List.of()));
        boolean cumulativeCycle = coordinator.getConfigManager().isCumulativeMilestoneCycleEnabled();
        inv.setItem(50, GuiUtils.langButton(mm, cumulativeCycle ? Material.LIME_DYE : Material.GRAY_DYE,
                cumulativeCycle ? "admin-gui.reward-cycle-cumulative-on" : "admin-gui.reward-cycle-cumulative-off", Map.of(),
                "admin-gui.reward-cycle-toggle-lore", Map.of()));
        inv.setItem(51, GuiUtils.langButton(mm, Material.NETHER_STAR,
                "admin-gui.reward-add-cumulative-name", Map.of(),
                "admin-gui.reward-add-cumulative-lore", Map.of()));
        if (start + PAGE_SIZE < sectionPaths.size()) {
            inv.setItem(53, GuiUtils.button(Material.ARROW, mm.get("admin-gui.next-page"), List.of()));
        }
        player.openInventory(inv);
    }

    public void openEdit(Player player, String sectionPath) {
        openEdit(player, sectionPath, 0);
    }

    public void openEdit(Player player, String sectionPath, int returnListPage) {
        MessageManager mm = coordinator.getMessageManager();
        AdminGuiHolder holder = new AdminGuiHolder(AdminGuiHolder.PageType.REWARD_EDIT, sectionPath, "", 0,
                AdminGuiHolder.ContentEditMode.WEIGHT, returnListPage, "");
        Inventory inv = Bukkit.createInventory(holder, 54,
                mm.get("admin-gui.reward-edit-title", Map.of("%section%", sectionPath)));
        holder.setInventory(inv);

        var cfg = coordinator.getConfigManager().getRewardsConfig();
        List<String> itemsBase64 = cfg.getStringList(sectionPath + ".items");
        for (int i = 0; i < PAGE_SIZE && i < itemsBase64.size(); i++) {
            ItemStack item = ItemSerializer.fromBase64(itemsBase64.get(i));
            if (item == null || item.getType().isAir()) {
                inv.setItem(i, GuiUtils.langButton(mm, Material.BARRIER,
                        "admin-gui.invalid-item-title", Map.of(),
                        "admin-gui.invalid-item-lore", Map.of()));
                continue;
            }
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                List<Component> lore = meta.hasLore() && meta.lore() != null ? new ArrayList<>(meta.lore()) : new ArrayList<>();
                lore.add(Component.empty());
                lore.add(GuiUtils.noItalic(mm.get("admin-gui.reward-item-remove-hint")));
                meta.lore(lore);
                item.setItemMeta(meta);
            }
            inv.setItem(i, item);
        }

        GuiUtils.fillRow(inv, 45, Material.GRAY_STAINED_GLASS_PANE);
        inv.setItem(45, GuiUtils.button(Material.OAK_DOOR, mm.get("admin-gui.back-list"), List.of()));

        if ("daily".equals(sectionPath)) {
            boolean enabled = cfg.getBoolean("daily.enabled", true);
            inv.setItem(47, GuiUtils.langButton(mm, enabled ? Material.LIME_DYE : Material.GRAY_DYE,
                    enabled ? "admin-gui.reward-daily-on" : "admin-gui.reward-daily-off", Map.of(),
                    "admin-gui.click-toggle-lore", Map.of()));
        } else {
            inv.setItem(47, buildMilestoneCycleButton(mm, cfg, sectionPath));
        }

        List<String> boundPacks = cfg.getStringList(sectionPath + ".packs");
        inv.setItem(48, buildBoundButton(mm, Material.ENDER_CHEST, "admin-gui.bind-packs-name",
                "admin-gui.bind-packs-lore", boundPacks));

        inv.setItem(49, GuiUtils.langButton(mm, Material.PAPER,
                "admin-gui.reward-help-name", Map.of(),
                "admin-gui.reward-help-lore", Map.of()));

        List<String> boundBoxes = cfg.getStringList(sectionPath + ".gift-boxes");
        inv.setItem(50, buildBoundButton(mm, Material.CHEST, "admin-gui.bind-boxes-name",
                "admin-gui.bind-boxes-lore", boundBoxes));

        int makeupCards = Math.max(0, cfg.getInt(sectionPath + ".makeup-cards", 0));
        inv.setItem(51, GuiUtils.langButton(mm, Material.FILLED_MAP,
                "admin-gui.reward-makeup-cards-name", Map.of("%amount%", String.valueOf(makeupCards)),
                "admin-gui.reward-makeup-cards-lore", Map.of("%amount%", String.valueOf(makeupCards))));

        int cmdsCount = cfg.getStringList(sectionPath + ".commands").size();
        inv.setItem(52, GuiUtils.langButton(mm, Material.COMMAND_BLOCK,
                "admin-gui.edit-commands-name", Map.of("%count%", String.valueOf(cmdsCount)),
                "admin-gui.edit-commands-lore", Map.of()));

        if (!"daily".equals(sectionPath)) {
            inv.setItem(53, GuiUtils.langButton(mm, Material.TNT,
                    "admin-gui.reward-delete-name", Map.of(),
                    "admin-gui.reward-delete-lore", Map.of()));
        }
        player.openInventory(inv);
    }

    public void handleListClick(Player player, AdminGuiHolder holder, InventoryClickEvent event) {
        event.setCancelled(true);
        if (!GuiUtils.isLeftOrRight(event.getClick())) return;

        int slot = event.getRawSlot();
        int page = holder.getPage();
        List<String> sections = collectRewardSections();

        if (slot == 45 && page > 0) {
            openList(player, page - 1);
        } else if (slot == 47) {
            promptNewMilestone(player, "streak", page);
        } else if (slot == 48) {
            var mainCfg = coordinator.getConfigManager().getConfig();
            mainCfg.set("check-in.milestone-cycle.streak", !coordinator.getConfigManager().isStreakMilestoneCycleEnabled());
            coordinator.getConfigManager().saveMainConfig();
            openList(player, page);
        } else if (slot == 49) {
            coordinator.openMain(player);
        } else if (slot == 50) {
            var mainCfg = coordinator.getConfigManager().getConfig();
            mainCfg.set("check-in.milestone-cycle.cumulative", !coordinator.getConfigManager().isCumulativeMilestoneCycleEnabled());
            coordinator.getConfigManager().saveMainConfig();
            openList(player, page);
        } else if (slot == 51) {
            promptNewMilestone(player, "cumulative", page);
        } else if (slot == 53 && (page + 1) * PAGE_SIZE < sections.size()) {
            openList(player, page + 1);
        } else if (slot >= 0 && slot < PAGE_SIZE) {
            int idx = page * PAGE_SIZE + slot;
            if (idx < sections.size()) {
                openEdit(player, sections.get(idx), page);
            }
        }
    }

    public void handleEditClick(Player player, AdminGuiHolder holder, InventoryClickEvent event) {
        String path = holder.getTargetId();
        int returnListPage = holder.getReturnListPage();
        int rawSlot = event.getRawSlot();
        var cfg = coordinator.getConfigManager().getRewardsConfig();
        MessageManager mm = coordinator.getMessageManager();

        if (rawSlot >= 54) {
            if (event.getAction() == InventoryAction.COLLECT_TO_CURSOR) {
                event.setCancelled(true);
                return;
            }
            if (event.isShiftClick()) {
                event.setCancelled(true);
                ItemStack clicked = event.getCurrentItem();
                List<String> items = new ArrayList<>(cfg.getStringList(path + ".items"));
                if (clicked != null && !clicked.getType().isAir() && items.size() < PAGE_SIZE) {
                    String b64 = ItemSerializer.toBase64(clicked);
                    if (b64 != null) {
                        items.add(b64);
                        cfg.set(path + ".items", items);
                        coordinator.getConfigManager().saveRewardsConfig();
                        event.setCurrentItem(null);
                        openEdit(player, path, returnListPage);
                    }
                }
            }
            return;
        }

        event.setCancelled(true);
        ClickType click = event.getClick();
        if (!GuiUtils.isLeftOrRight(click)) return;

        if (rawSlot == 45) {
            openList(player, returnListPage);
        } else if (rawSlot == 47 && "daily".equals(path)) {
            cfg.set("daily.enabled", !cfg.getBoolean("daily.enabled", true));
            coordinator.getConfigManager().saveRewardsConfig();
            openEdit(player, path, returnListPage);
        } else if (rawSlot == 47 && !"daily".equals(path)) {
            String cyclePath = path + ".cycle";
            if (!cfg.isSet(cyclePath)) {
                cfg.set(cyclePath, true);
            } else if (cfg.getBoolean(cyclePath)) {
                cfg.set(cyclePath, false);
            } else {
                cfg.set(cyclePath, null);
            }
            coordinator.getConfigManager().saveRewardsConfig();
            openEdit(player, path, returnListPage);
        } else if (rawSlot == 48) {
            coordinator.openSelector(player, "reward:" + path, "packs", 0, returnListPage);
        } else if (rawSlot == 50) {
            coordinator.openSelector(player, "reward:" + path, "gift-boxes", 0, returnListPage);
        } else if (rawSlot == 51) {
            if (click == ClickType.SHIFT_LEFT) {
                coordinator.getPromptManager().promptValidated(player, mm.getPlain("admin-gui.prompt-makeup-cards", Map.of()), input -> {
                    int val;
                    try {
                        val = Integer.parseInt(input.trim());
                    } catch (NumberFormatException e) {
                        return mm.getPlain("admin-gui.err-invalid-number", Map.of());
                    }
                    if (val < 0 || val > 1000) {
                        return mm.getPlain("admin-gui.err-invalid-int-range", Map.of("%min%", "0", "%max%", "1000"));
                    }
                    cfg.set(path + ".makeup-cards", val > 0 ? val : null);
                    coordinator.getConfigManager().saveRewardsConfig();
                    openEdit(player, path, returnListPage);
                    return null;
                }, () -> openEdit(player, path, returnListPage));
            } else {
                int cur = Math.max(0, cfg.getInt(path + ".makeup-cards", 0));
                int next = Math.clamp(cur + (click.isLeftClick() ? 1 : -1), 0, 1000);
                cfg.set(path + ".makeup-cards", next > 0 ? next : null);
                coordinator.getConfigManager().saveRewardsConfig();
                openEdit(player, path, returnListPage);
            }
        } else if (rawSlot == 52) {
            coordinator.openCommandList(player, "reward:" + path, 0, returnListPage);
        } else if (rawSlot == 53 && !"daily".equals(path)) {
            coordinator.getPromptManager().promptValidated(player,
                    mm.getPlain("admin-gui.prompt-confirm-delete-milestone", Map.of("%section%", path)),
                    input -> {
                        if (!"confirm".equalsIgnoreCase(input.trim())) {
                            return mm.getPlain("admin-gui.err-confirm-required", Map.of());
                        }
                        cfg.set(path, null);
                        coordinator.getConfigManager().saveRewardsConfig();
                        openList(player, returnListPage);
                        return null;
                    }, () -> openEdit(player, path, returnListPage));
        } else if (rawSlot >= 0 && rawSlot < PAGE_SIZE) {
            List<String> items = new ArrayList<>(cfg.getStringList(path + ".items"));
            if (rawSlot < items.size() && click.isRightClick()) {
                items.remove(rawSlot);
                cfg.set(path + ".items", items);
                coordinator.getConfigManager().saveRewardsConfig();
                openEdit(player, path, returnListPage);
            } else if (rawSlot >= items.size() && click.isLeftClick()) {
                ItemStack cursor = event.getCursor();
                if (cursor != null && !cursor.getType().isAir() && items.size() < PAGE_SIZE) {
                    String b64 = ItemSerializer.toBase64(cursor);
                    if (b64 != null) {
                        items.add(b64);
                        cfg.set(path + ".items", items);
                        coordinator.getConfigManager().saveRewardsConfig();
                        event.getView().setCursor(null);
                        openEdit(player, path, returnListPage);
                    }
                }
            }
        }
    }

    private void promptNewMilestone(Player player, String type, int page) {
        MessageManager mm = coordinator.getMessageManager();
        String promptKey = "streak".equals(type) ? "admin-gui.prompt-new-streak" : "admin-gui.prompt-new-cumulative";
        coordinator.getPromptManager().promptValidated(player, mm.getPlain(promptKey, Map.of()), input -> {
            int days;
            try {
                days = Integer.parseInt(input.trim());
            } catch (NumberFormatException e) {
                return mm.getPlain("admin-gui.err-invalid-number", Map.of());
            }
            if (days <= 0) {
                return mm.getPlain("admin-gui.err-invalid-int-min", Map.of("%min%", "1"));
            }
            String path = type + "." + days;
            var cfg = coordinator.getConfigManager().getRewardsConfig();
            if (cfg.contains(path)) {
                return mm.getPlain("admin-gui.err-duplicate-id", Map.of("%id%", path));
            }
            cfg.set(path + ".commands", List.of());
            cfg.set(path + ".items", List.of());
            cfg.set(path + ".packs", List.of());
            cfg.set(path + ".gift-boxes", List.of());
            coordinator.getConfigManager().saveRewardsConfig();
            openEdit(player, path, page);
            return null;
        }, () -> openList(player, page));
    }

    private ItemStack buildMilestoneCycleButton(MessageManager mm,
                                                org.bukkit.configuration.file.FileConfiguration cfg,
                                                String sectionPath) {
        String rootKey = sectionPath.startsWith("streak.") ? "streak" : "cumulative";
        String cyclePath = sectionPath + ".cycle";
        if (!cfg.isSet(cyclePath)) {
            boolean inherited = MilestoneHelper.isTypeCycleEnabled(coordinator.getConfigManager(), rootKey);
            String state = mm.getPlain(inherited ? "admin-gui.enabled" : "admin-gui.disabled", Map.of());
            return GuiUtils.langButton(mm, Material.REPEATER,
                    "admin-gui.reward-cycle-inherit", Map.of("%state%", state),
                    "admin-gui.reward-cycle-item-lore", Map.of());
        }
        boolean forced = cfg.getBoolean(cyclePath);
        return GuiUtils.langButton(mm, forced ? Material.LIME_DYE : Material.GRAY_DYE,
                forced ? "admin-gui.reward-cycle-forced-on" : "admin-gui.reward-cycle-forced-off", Map.of(),
                "admin-gui.reward-cycle-item-lore", Map.of());
    }

    private ItemStack buildBoundButton(MessageManager mm, Material mat, String nameKey, String loreKey, List<String> boundIds) {
        Component name = mm.get(nameKey, Map.of("%count%", String.valueOf(boundIds.size())));
        List<Component> lore = new ArrayList<>();
        if (boundIds.isEmpty()) {
            lore.add(GuiUtils.noItalic(mm.get("admin-gui.none-bound")));
        } else {
            int limit = Math.min(3, boundIds.size());
            for (int i = 0; i < limit; i++) {
                lore.add(GuiUtils.noItalic(mm.get("admin-gui.bound-preview-entry", Map.of("%id%", boundIds.get(i)))));
            }
            if (boundIds.size() > 3) {
                lore.add(GuiUtils.noItalic(mm.get("admin-gui.bound-more", Map.of("%count%", String.valueOf(boundIds.size())))));
            }
        }
        lore.add(Component.empty());
        lore.addAll(GuiUtils.parseLoreList(mm, loreKey, Map.of(), Map.of()));
        return GuiUtils.button(mat, name, lore);
    }

    private List<String> collectRewardSections() {
        List<String> result = new ArrayList<>();
        result.add("daily");
        var cfg = coordinator.getConfigManager().getRewardsConfig();
        collectNumericSubKeys(cfg.getConfigurationSection("streak"), "streak", result);
        collectNumericSubKeys(cfg.getConfigurationSection("cumulative"), "cumulative", result);
        return result;
    }

    private void collectNumericSubKeys(ConfigurationSection sec, String prefix, List<String> out) {
        if (sec == null) return;
        List<String> keys = new ArrayList<>(sec.getKeys(false));
        keys.sort(Comparator.comparingInt(k -> {
            try { return Integer.parseInt(k); } catch (NumberFormatException e) { return Integer.MAX_VALUE; }
        }));
        for (String k : keys) {
            out.add(prefix + "." + k);
        }
    }

    private Component formatSectionTitle(MessageManager mm, String path) {
        if ("daily".equals(path)) {
            return mm.get("admin-gui.reward-section-daily");
        }
        if (path.startsWith("streak.")) {
            return mm.get("admin-gui.reward-section-streak", Map.of("%days%", path.substring(7)));
        }
        if (path.startsWith("cumulative.")) {
            return mm.get("admin-gui.reward-section-cumulative", Map.of("%days%", path.substring(11)));
        }
        return Component.text(path);
    }
}
