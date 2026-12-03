package dev.avery.acheckin.gui.admin;

import dev.avery.acheckin.checkin.HolidayEvent;
import dev.avery.acheckin.gui.GuiUtils;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;

import java.util.ArrayList;
import java.util.List;

/**
 * 通用指令獎勵清單編輯面板（支援 reward:&lt;path&gt; 與 holiday:&lt;id&gt;）。
 */
public class AdminCommandMenu {
    private final AdminPanelCoordinator coordinator;

    public AdminCommandMenu(AdminPanelCoordinator coordinator) {
        this.coordinator = coordinator;
    }

    public void open(Player player, String targetId) {
        AdminGuiHolder holder = new AdminGuiHolder(AdminGuiHolder.PageType.COMMAND_LIST, targetId, "", 0, AdminGuiHolder.ContentEditMode.WEIGHT);
        Inventory inv = Bukkit.createInventory(holder, 54, GuiUtils.MM.deserialize("<gold><bold>指令獎勵編輯：" + targetId + "</bold></gold>"));
        holder.setInventory(inv);

        List<String> commands = readCommands(targetId);
        for (int i = 0; i < 45 && i < commands.size(); i++) {
            String cmd = commands.get(i);
            inv.setItem(i, GuiUtils.button(Material.COMMAND_BLOCK,
                    "<yellow>#" + (i + 1) + "</yellow>",
                    List.of(
                            "<white>/" + cmd + "</white>",
                            "",
                            "<aqua>左鍵</aqua> <gray>修改此指令</gray>",
                            "<red>右鍵</red> <gray>移除此指令</gray>"
                    )));
        }

        GuiUtils.fillRow(inv, 45, Material.GRAY_STAINED_GLASS_PANE);
        inv.setItem(45, GuiUtils.button(Material.OAK_DOOR, "<yellow>返回上一頁</yellow>", List.of()));
        inv.setItem(49, GuiUtils.button(Material.EMERALD, "<green><bold>+ 新增指令</bold></green>",
                List.of("<gray>可用佔位符：%player%、%streak%、%total%", "<gray>不需要加開頭的 /")));
        player.openInventory(inv);
    }

    public void handleClick(Player player, AdminGuiHolder holder, InventoryClickEvent event) {
        event.setCancelled(true);
        String targetId = holder.getTargetId();
        int slot = event.getRawSlot();

        if (slot == 45) {
            if (targetId.startsWith("reward:")) {
                coordinator.openRewardEdit(player, targetId.substring(7));
            } else if (targetId.startsWith("holiday:")) {
                coordinator.openHolidayEdit(player, targetId.substring(8));
            } else {
                coordinator.openMain(player);
            }
            return;
        }

        if (slot == 49) {
            coordinator.getPromptManager().prompt(player, "請輸入要執行的指令（免加 /，可用 %player%）：", input -> {
                List<String> cmds = new ArrayList<>(readCommands(targetId));
                String clean = input.trim();
                if (clean.startsWith("/")) clean = clean.substring(1).trim();
                if (!clean.isEmpty()) {
                    cmds.add(clean);
                    writeCommands(targetId, cmds);
                }
                open(player, targetId);
            }, () -> open(player, targetId));
            return;
        }

        if (slot >= 0 && slot < 45) {
            List<String> cmds = new ArrayList<>(readCommands(targetId));
            if (slot >= cmds.size()) return;
            if (event.isRightClick()) {
                cmds.remove(slot);
                writeCommands(targetId, cmds);
                open(player, targetId);
            } else if (event.isLeftClick()) {
                coordinator.getPromptManager().prompt(player, "請輸入新的指令內容（免加 /）：", input -> {
                    List<String> latest = new ArrayList<>(readCommands(targetId));
                    String clean = input.trim();
                    if (clean.startsWith("/")) clean = clean.substring(1).trim();
                    if (slot < latest.size() && !clean.isEmpty()) {
                        latest.set(slot, clean);
                        writeCommands(targetId, latest);
                    }
                    open(player, targetId);
                }, () -> open(player, targetId));
            }
        }
    }

    private List<String> readCommands(String targetId) {
        if (targetId.startsWith("reward:")) {
            String path = targetId.substring(7);
            return coordinator.getConfigManager().getRewardsConfig().getStringList(path + ".commands");
        }
        if (targetId.startsWith("holiday:")) {
            HolidayEvent h = coordinator.getHolidayManager().getHoliday(targetId.substring(8));
            return h != null ? h.commands() : List.of();
        }
        return List.of();
    }

    private void writeCommands(String targetId, List<String> commands) {
        if (targetId.startsWith("reward:")) {
            String path = targetId.substring(7);
            coordinator.getConfigManager().getRewardsConfig().set(path + ".commands", commands);
            coordinator.getConfigManager().saveRewardsConfig();
        } else if (targetId.startsWith("holiday:")) {
            HolidayEvent h = coordinator.getHolidayManager().getHoliday(targetId.substring(8));
            if (h != null) {
                coordinator.getHolidayManager().saveHoliday(new HolidayEvent(
                        h.id(), h.enabled(), h.displayName(), h.startDate(), h.endDate(), h.oncePerEvent(),
                        h.itemsBase64(), h.packs(), h.giftBoxes(), commands
                ));
            }
        }
    }
}
