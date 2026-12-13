package dev.avery.acheckin.gui.admin;

import dev.avery.acheckin.checkin.HolidayEvent;
import dev.avery.acheckin.gui.GuiUtils;
import dev.avery.acheckin.i18n.MessageManager;
import dev.avery.acheckin.pack.PackEntry;
import dev.avery.acheckin.pack.RandomPack;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 通用指令獎勵清單編輯面板（支援 reward:&lt;path&gt;、holiday:&lt;id&gt; 與 packentry:&lt;packId&gt;:&lt;entryId&gt;，含分頁與刪除確認）。
 */
public class AdminCommandMenu {
    private static final int PAGE_SIZE = 45;
    private final AdminPanelCoordinator coordinator;

    public AdminCommandMenu(AdminPanelCoordinator coordinator) {
        this.coordinator = coordinator;
    }

    public void open(Player player, String targetId) {
        open(player, targetId, 0, 0);
    }

    public void open(Player player, String targetId, int page, int returnListPage) {
        MessageManager mm = coordinator.getMessageManager();
        List<String> commands = readCommands(targetId);
        int totalPages = Math.max(1, (int) Math.ceil(commands.size() / (double) PAGE_SIZE));
        int safePage = Math.max(0, Math.min(page, totalPages - 1));

        AdminGuiHolder holder = new AdminGuiHolder(AdminGuiHolder.PageType.COMMAND_LIST, targetId, "",
                safePage, AdminGuiHolder.ContentEditMode.WEIGHT, returnListPage, "");
        Inventory inv = Bukkit.createInventory(holder, 54,
                mm.get("admin-gui.command-list-title", Map.of("%target%", formatTargetLabel(targetId))));
        holder.setInventory(inv);

        int start = safePage * PAGE_SIZE;
        for (int i = 0; i < PAGE_SIZE && start + i < commands.size(); i++) {
            int cmdIdx = start + i;
            String cmd = commands.get(cmdIdx);
            Component title = mm.get("admin-gui.cmd-item-name", Map.of("%index%", String.valueOf(cmdIdx + 1)));
            List<Component> lore = GuiUtils.parseLoreList(mm, "admin-gui.cmd-item-lore", Map.of(),
                    Map.of("%cmd%", Component.text(cmd)));
            inv.setItem(i, GuiUtils.button(Material.COMMAND_BLOCK, title, lore));
        }

        GuiUtils.fillRow(inv, 45, Material.GRAY_STAINED_GLASS_PANE);
        if (safePage > 0) {
            inv.setItem(45, GuiUtils.button(Material.ARROW, mm.get("admin-gui.prev-page"), List.of()));
        }
        inv.setItem(47, GuiUtils.button(Material.OAK_DOOR, mm.get("admin-gui.back"), List.of()));
        inv.setItem(49, GuiUtils.langButton(mm, Material.PAPER,
                "admin-gui.page-info", Map.of("%page%", String.valueOf(safePage + 1), "%total%", String.valueOf(totalPages)),
                "admin-gui.page-info-lore", Map.of("%count%", String.valueOf(commands.size()))));
        inv.setItem(51, GuiUtils.langButton(mm, Material.EMERALD,
                "admin-gui.cmd-add-name", Map.of(),
                "admin-gui.cmd-add-lore", Map.of()));
        if (start + PAGE_SIZE < commands.size()) {
            inv.setItem(53, GuiUtils.button(Material.ARROW, mm.get("admin-gui.next-page"), List.of()));
        }
        player.openInventory(inv);
    }

    public void handleClick(Player player, AdminGuiHolder holder, InventoryClickEvent event) {
        event.setCancelled(true);
        ClickType click = event.getClick();
        if (!GuiUtils.isLeftOrRight(click)) return;

        String targetId = holder.getTargetId();
        int page = holder.getPage();
        int returnListPage = holder.getReturnListPage();
        int slot = event.getRawSlot();
        MessageManager mm = coordinator.getMessageManager();
        List<String> cmds = new ArrayList<>(readCommands(targetId));

        if (slot == 45 && page > 0) {
            open(player, targetId, page - 1, returnListPage);
            return;
        }
        if (slot == 47) {
            returnToParent(player, targetId, returnListPage);
            return;
        }
        if (slot == 51) {
            coordinator.getPromptManager().promptValidated(player, mm.getPlain("admin-gui.prompt-add-command", Map.of()), input -> {
                String clean = normalizeCommand(input);
                if (clean.isEmpty()) {
                    return mm.getPlain("admin-gui.err-empty-text", Map.of());
                }
                List<String> latest = new ArrayList<>(readCommands(targetId));
                latest.add(clean);
                writeCommands(targetId, latest);
                int lastPage = Math.max(0, (latest.size() - 1) / PAGE_SIZE);
                open(player, targetId, lastPage, returnListPage);
                return null;
            }, () -> open(player, targetId, page, returnListPage));
            return;
        }
        if (slot == 53 && (page + 1) * PAGE_SIZE < cmds.size()) {
            open(player, targetId, page + 1, returnListPage);
            return;
        }

        if (slot >= 0 && slot < PAGE_SIZE) {
            int idx = page * PAGE_SIZE + slot;
            if (idx >= cmds.size()) return;
            String expectedCmd = cmds.get(idx);

            if (click == ClickType.SHIFT_LEFT && idx > 0) {
                Collections.swap(cmds, idx, idx - 1);
                writeCommands(targetId, cmds);
                open(player, targetId, page, returnListPage);
            } else if (click == ClickType.SHIFT_RIGHT && idx < cmds.size() - 1) {
                Collections.swap(cmds, idx, idx + 1);
                writeCommands(targetId, cmds);
                open(player, targetId, page, returnListPage);
            } else if (click.isRightClick()) {
                coordinator.getPromptManager().promptValidated(player,
                        mm.getPlain("admin-gui.prompt-confirm-delete-cmd", Map.of("%index%", String.valueOf(idx + 1))),
                        input -> {
                            if (!"confirm".equalsIgnoreCase(input.trim())) {
                                return mm.getPlain("admin-gui.err-confirm-required", Map.of());
                            }
                            List<String> latest = new ArrayList<>(readCommands(targetId));
                            if (idx < latest.size() && latest.get(idx).equals(expectedCmd)) {
                                latest.remove(idx);
                                writeCommands(targetId, latest);
                            }
                            int maxPage = Math.max(0, (Math.max(1, latest.size()) - 1) / PAGE_SIZE);
                            open(player, targetId, Math.min(page, maxPage), returnListPage);
                            return null;
                        }, () -> open(player, targetId, page, returnListPage));
            } else if (click.isLeftClick()) {
                coordinator.getPromptManager().promptValidated(player,
                        mm.getPlain("admin-gui.prompt-edit-command", Map.of("%index%", String.valueOf(idx + 1))),
                        input -> {
                            String clean = normalizeCommand(input);
                            if (clean.isEmpty()) {
                                return mm.getPlain("admin-gui.err-empty-text", Map.of());
                            }
                            List<String> latest = new ArrayList<>(readCommands(targetId));
                            if (idx < latest.size() && latest.get(idx).equals(expectedCmd)) {
                                latest.set(idx, clean);
                                writeCommands(targetId, latest);
                            }
                            open(player, targetId, page, returnListPage);
                            return null;
                        }, () -> open(player, targetId, page, returnListPage));
            }
        }
    }

    private void returnToParent(Player player, String targetId, int returnListPage) {
        if (targetId.startsWith("reward:")) {
            coordinator.openRewardEdit(player, targetId.substring("reward:".length()), returnListPage);
        } else if (targetId.startsWith("holiday:")) {
            coordinator.openHolidayEdit(player, targetId.substring("holiday:".length()), returnListPage);
        } else if (targetId.startsWith("packentry:")) {
            String[] parts = targetId.split(":", 3);
            if (parts.length == 3) {
                coordinator.openPackEntryEditById(player, parts[1], parts[2],
                        AdminGuiHolder.ContentEditMode.DETAILS, returnListPage);
            } else {
                coordinator.openMain(player);
            }
        } else {
            coordinator.openMain(player);
        }
    }

    private String formatTargetLabel(String targetId) {
        if (targetId.startsWith("packentry:")) {
            String[] parts = targetId.split(":", 3);
            if (parts.length == 3) {
                return parts[1] + "/" + parts[2];
            }
        }
        return targetId;
    }

    private String normalizeCommand(String raw) {
        String clean = raw != null ? raw.trim() : "";
        while (clean.startsWith("/")) {
            clean = clean.substring(1).trim();
        }
        return clean;
    }

    private List<String> readCommands(String targetId) {
        if (targetId.startsWith("reward:")) {
            String path = targetId.substring("reward:".length());
            return coordinator.getConfigManager().getRewardsConfig().getStringList(path + ".commands");
        }
        if (targetId.startsWith("holiday:")) {
            HolidayEvent h = coordinator.getHolidayManager().getHoliday(targetId.substring("holiday:".length()));
            return h != null ? h.commands() : List.of();
        }
        if (targetId.startsWith("packentry:")) {
            String[] parts = targetId.split(":", 3);
            if (parts.length == 3) {
                RandomPack pack = coordinator.getPackManager().getPack(parts[1]);
                if (pack != null) {
                    for (PackEntry e : pack.entries()) {
                        if (e.id().equals(parts[2])) {
                            return e.commands();
                        }
                    }
                }
            }
        }
        return List.of();
    }

    private void writeCommands(String targetId, List<String> commands) {
        if (targetId.startsWith("reward:")) {
            String path = targetId.substring("reward:".length());
            coordinator.getConfigManager().getRewardsConfig().set(path + ".commands", commands);
            coordinator.getConfigManager().saveRewardsConfig();
        } else if (targetId.startsWith("holiday:")) {
            HolidayEvent h = coordinator.getHolidayManager().getHoliday(targetId.substring("holiday:".length()));
            if (h != null) {
                HolidayEvent updated = new HolidayEvent(
                        h.id(), h.enabled(), h.displayName(), h.startDate(), h.endDate(), h.oncePerEvent(),
                        h.itemsBase64(), h.packs(), h.giftBoxes(), commands
                );
                coordinator.getHolidayManager().saveHoliday(updated);
                coordinator.notifyHolidayIfActiveToday(updated);
            }
        } else if (targetId.startsWith("packentry:")) {
            String[] parts = targetId.split(":", 3);
            if (parts.length == 3) {
                RandomPack pack = coordinator.getPackManager().getPack(parts[1]);
                if (pack != null) {
                    List<PackEntry> updatedEntries = new ArrayList<>(pack.entries());
                    for (int i = 0; i < updatedEntries.size(); i++) {
                        PackEntry e = updatedEntries.get(i);
                        if (e.id().equals(parts[2])) {
                            updatedEntries.set(i, new PackEntry(e.id(), e.weight(), e.material(), e.amount(),
                                    e.displayName(), e.lore(), List.copyOf(commands), e.serializedItem()));
                            double totalWeight = updatedEntries.stream().mapToDouble(PackEntry::weight).sum();
                            coordinator.getPackManager().savePack(new RandomPack(
                                    pack.id(), pack.displayName(), pack.mode(), pack.expireHours(),
                                    pack.appearanceMaterial(), pack.skullTexture(), pack.customModelData(), pack.itemModel(),
                                    pack.appearanceItemBase64(), pack.price(), pack.currency(), pack.dailyLimit(),
                                    pack.dailyLimitFormula(), pack.totalLimit(), pack.costItems(),
                                    updatedEntries, totalWeight
                            ));
                            break;
                        }
                    }
                }
            }
        }
    }
}
