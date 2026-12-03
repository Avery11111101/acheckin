package dev.avery.acheckin.gui.admin;

import dev.avery.acheckin.gui.GuiUtils;
import dev.avery.acheckin.pack.ItemSerializer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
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

/**
 * 每日簽到、連續里程碑、累積里程碑獎勵編輯面板。
 */
public class AdminRewardMenu {
    private final AdminPanelCoordinator coordinator;

    public AdminRewardMenu(AdminPanelCoordinator coordinator) {
        this.coordinator = coordinator;
    }

    public void openList(Player player, int page) {
        AdminGuiHolder holder = new AdminGuiHolder(AdminGuiHolder.PageType.REWARD_LIST, "", "", page, AdminGuiHolder.ContentEditMode.WEIGHT);
        Inventory inv = Bukkit.createInventory(holder, 54, GuiUtils.MM.deserialize("<aqua><bold>每日與里程碑獎勵管理</bold></aqua>"));
        holder.setInventory(inv);

        List<String> sectionPaths = collectRewardSections();
        int pageSize = 45;
        int start = page * pageSize;
        var cfg = coordinator.getConfigManager().getRewardsConfig();

        for (int i = 0; i < pageSize && start + i < sectionPaths.size(); i++) {
            String path = sectionPaths.get(start + i);
            Material icon = path.equals("daily") ? Material.SUNFLOWER
                    : (path.startsWith("streak.") ? Material.BLAZE_POWDER : Material.NETHER_STAR);
            String title = formatSectionTitle(path);
            int itemsCount = cfg.getStringList(path + ".items").size();
            int packsCount = cfg.getStringList(path + ".packs").size();
            int boxesCount = cfg.getStringList(path + ".gift-boxes").size();
            int cmdsCount = cfg.getStringList(path + ".commands").size();

            inv.setItem(i, GuiUtils.button(icon, title, List.of(
                    "<gray>NBT 物品獎勵：<white>" + itemsCount + "</white> 項",
                    "<gray>直接抽取禮包：<white>" + packsCount + "</white> 個",
                    "<gray>實體禮物盒：<white>" + boxesCount + "</white> 個",
                    "<gray>自訂指令：<white>" + cmdsCount + "</white> 條",
                    "",
                    "<green>點擊編輯此獎勵項目</green>"
            )));
        }

        GuiUtils.fillRow(inv, 45, Material.GRAY_STAINED_GLASS_PANE);
        if (page > 0) inv.setItem(45, GuiUtils.button(Material.ARROW, "<yellow>上一頁</yellow>", List.of()));
        inv.setItem(47, GuiUtils.button(Material.BLAZE_POWDER, "<gold><bold>+ 新增連續里程碑</bold></gold>", List.of("<gray>輸入連續簽到天數")));
        inv.setItem(49, GuiUtils.button(Material.OAK_DOOR, "<yellow>返回主面板</yellow>", List.of()));
        inv.setItem(51, GuiUtils.button(Material.NETHER_STAR, "<aqua><bold>+ 新增累積里程碑</bold></aqua>", List.of("<gray>輸入累積簽到天數")));
        if (start + pageSize < sectionPaths.size()) inv.setItem(53, GuiUtils.button(Material.ARROW, "<yellow>下一頁</yellow>", List.of()));
        player.openInventory(inv);
    }

    public void openEdit(Player player, String sectionPath) {
        AdminGuiHolder holder = new AdminGuiHolder(AdminGuiHolder.PageType.REWARD_EDIT, sectionPath, "", 0, AdminGuiHolder.ContentEditMode.WEIGHT);
        Inventory inv = Bukkit.createInventory(holder, 54, GuiUtils.MM.deserialize("<aqua><bold>編輯獎勵：" + sectionPath + "</bold></aqua>"));
        holder.setInventory(inv);

        var cfg = coordinator.getConfigManager().getRewardsConfig();
        List<String> itemsBase64 = cfg.getStringList(sectionPath + ".items");
        for (int i = 0; i < 45 && i < itemsBase64.size(); i++) {
            ItemStack item = ItemSerializer.fromBase64(itemsBase64.get(i));
            if (item == null) continue;
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                List<Component> lore = meta.hasLore() && meta.lore() != null ? new ArrayList<>(meta.lore()) : new ArrayList<>();
                lore.add(Component.empty());
                lore.add(GuiUtils.MM.deserialize("<red>右鍵 移除此物品獎勵</red>").decoration(TextDecoration.ITALIC, false));
                meta.lore(lore);
                item.setItemMeta(meta);
            }
            inv.setItem(i, item);
        }

        GuiUtils.fillRow(inv, 45, Material.GRAY_STAINED_GLASS_PANE);
        inv.setItem(45, GuiUtils.button(Material.OAK_DOOR, "<yellow>返回獎勵列表</yellow>", List.of()));

        if ("daily".equals(sectionPath)) {
            boolean enabled = cfg.getBoolean("daily.enabled", true);
            inv.setItem(47, GuiUtils.button(enabled ? Material.LIME_DYE : Material.GRAY_DYE,
                    enabled ? "<green>每日獎勵：已啟用</green>" : "<red>每日獎勵：已停用</red>",
                    List.of("<gray>點擊切換開關")));
        }

        int packsCount = cfg.getStringList(sectionPath + ".packs").size();
        inv.setItem(48, GuiUtils.button(Material.ENDER_CHEST, "<gold>綁定直接抽取禮包 (" + packsCount + ")</gold>",
                List.of("<gray>點擊開啟禮包勾選器")));

        int boxesCount = cfg.getStringList(sectionPath + ".gift-boxes").size();
        inv.setItem(50, GuiUtils.button(Material.CHEST, "<light_purple>綁定實體禮物盒 (" + boxesCount + ")</light_purple>",
                List.of("<gray>點擊開啟禮物盒勾選器")));

        inv.setItem(49, GuiUtils.button(Material.PAPER, "<aqua>操作說明</aqua>",
                List.of("<gray>直接將背包物品拖放進上方空格", "<gray>即可加入無損 NBT 獎勵物品！")));

        int cmdsCount = cfg.getStringList(sectionPath + ".commands").size();
        inv.setItem(52, GuiUtils.button(Material.COMMAND_BLOCK, "<gold>指令獎勵編輯 (" + cmdsCount + ")</gold>",
                List.of("<gray>點擊管理此獎勵的執行指令")));

        if (!"daily".equals(sectionPath)) {
            inv.setItem(53, GuiUtils.button(Material.TNT, "<red>刪除此里程碑</red>", List.of("<red>點擊後於聊天室確認刪除</red>")));
        }
        player.openInventory(inv);
    }

    public void handleListClick(Player player, AdminGuiHolder holder, InventoryClickEvent event) {
        event.setCancelled(true);
        int slot = event.getRawSlot();
        int page = holder.getPage();

        if (slot == 45 && page > 0) {
            openList(player, page - 1);
        } else if (slot == 47) {
            promptNewMilestone(player, "streak", page);
        } else if (slot == 49) {
            coordinator.openMain(player);
        } else if (slot == 51) {
            promptNewMilestone(player, "cumulative", page);
        } else if (slot == 53) {
            openList(player, page + 1);
        } else if (slot >= 0 && slot < 45) {
            List<String> sections = collectRewardSections();
            int idx = page * 45 + slot;
            if (idx < sections.size()) {
                openEdit(player, sections.get(idx));
            }
        }
    }

    public void handleEditClick(Player player, AdminGuiHolder holder, InventoryClickEvent event) {
        String path = holder.getTargetId();
        int rawSlot = event.getRawSlot();
        var cfg = coordinator.getConfigManager().getRewardsConfig();

        if (rawSlot >= 54) {
            if (event.getAction() == InventoryAction.COLLECT_TO_CURSOR) {
                event.setCancelled(true);
                return;
            }
            if (event.isShiftClick()) {
                event.setCancelled(true);
                ItemStack clicked = event.getCurrentItem();
                List<String> items = new ArrayList<>(cfg.getStringList(path + ".items"));
                if (clicked != null && !clicked.getType().isAir() && items.size() < 45) {
                    String b64 = ItemSerializer.toBase64(clicked);
                    if (b64 != null) {
                        items.add(b64);
                        cfg.set(path + ".items", items);
                        coordinator.getConfigManager().saveRewardsConfig();
                        event.setCurrentItem(null);
                        openEdit(player, path);
                    }
                }
            }
            return;
        }

        event.setCancelled(true);
        if (rawSlot == 45) {
            openList(player, 0);
        } else if (rawSlot == 47 && "daily".equals(path)) {
            cfg.set("daily.enabled", !cfg.getBoolean("daily.enabled", true));
            coordinator.getConfigManager().saveRewardsConfig();
            openEdit(player, path);
        } else if (rawSlot == 48) {
            coordinator.openSelector(player, "reward:" + path, "packs", 0);
        } else if (rawSlot == 50) {
            coordinator.openSelector(player, "reward:" + path, "gift-boxes", 0);
        } else if (rawSlot == 52) {
            coordinator.openCommandList(player, "reward:" + path);
        } else if (rawSlot == 53 && !"daily".equals(path)) {
            coordinator.getPromptManager().prompt(player, "請輸入 confirm 確認刪除此里程碑：", input -> {
                if ("confirm".equalsIgnoreCase(input.trim())) {
                    cfg.set(path, null);
                    coordinator.getConfigManager().saveRewardsConfig();
                    openList(player, 0);
                } else {
                    openEdit(player, path);
                }
            }, () -> openEdit(player, path));
        } else if (rawSlot >= 0 && rawSlot < 45) {
            List<String> items = new ArrayList<>(cfg.getStringList(path + ".items"));
            if (rawSlot < items.size() && event.isRightClick()) {
                items.remove(rawSlot);
                cfg.set(path + ".items", items);
                coordinator.getConfigManager().saveRewardsConfig();
                openEdit(player, path);
            } else if (rawSlot >= items.size()) {
                ItemStack cursor = event.getCursor();
                if (cursor != null && !cursor.getType().isAir() && items.size() < 45) {
                    String b64 = ItemSerializer.toBase64(cursor);
                    if (b64 != null) {
                        items.add(b64);
                        cfg.set(path + ".items", items);
                        coordinator.getConfigManager().saveRewardsConfig();
                        event.getView().setCursor(null);
                        openEdit(player, path);
                    }
                }
            }
        }
    }

    private void promptNewMilestone(Player player, String type, int page) {
        String label = "streak".equals(type) ? "連續簽到" : "累積簽到";
        coordinator.getPromptManager().prompt(player, "請輸入新的" + label + "里程碑天數（正整數）：", input -> {
            try {
                int days = Integer.parseInt(input.trim());
                if (days <= 0) {
                    openList(player, page);
                    return;
                }
                String path = type + "." + days;
                var cfg = coordinator.getConfigManager().getRewardsConfig();
                if (!cfg.contains(path)) {
                    cfg.set(path + ".commands", List.of());
                    cfg.set(path + ".items", List.of());
                    cfg.set(path + ".packs", List.of());
                    cfg.set(path + ".gift-boxes", List.of());
                    coordinator.getConfigManager().saveRewardsConfig();
                }
                openEdit(player, path);
            } catch (NumberFormatException e) {
                openList(player, page);
            }
        }, () -> openList(player, page));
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

    private String formatSectionTitle(String path) {
        if ("daily".equals(path)) return "<yellow><bold>每日基礎簽到獎勵</bold></yellow>";
        if (path.startsWith("streak.")) return "<gold><bold>連續簽到第 " + path.substring(7) + " 天</bold></gold>";
        if (path.startsWith("cumulative.")) return "<aqua><bold>累積簽到第 " + path.substring(11) + " 天</bold></aqua>";
        return "<white>" + path + "</white>";
    }
}
