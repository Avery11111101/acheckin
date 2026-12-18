package dev.avery.acheckin.gui.calendar;

import dev.avery.acheckin.checkin.CheckInManager;
import dev.avery.acheckin.checkin.HolidayEvent;
import dev.avery.acheckin.checkin.HolidayManager;
import dev.avery.acheckin.checkin.MakeupCardService;
import dev.avery.acheckin.checkin.MilestoneHelper;
import dev.avery.acheckin.config.ConfigManager;
import dev.avery.acheckin.gui.GuiUtils;
import dev.avery.acheckin.gui.shop.PackShopMenu;
import dev.avery.acheckin.i18n.MessageManager;
import dev.avery.acheckin.pack.PackManager;
import dev.avery.acheckin.pack.RandomPack;
import dev.avery.acheckin.storage.DatabaseManager;
import dev.avery.acheckin.storage.PlayerCheckInData;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 玩家簽到進度與 UTC 當月日曆箱子介面（含今日快速簽到、里程碑預覽、節日提示與商店入口）。
 */
public class CheckInCalendarMenu implements Listener {
    private static final DateTimeFormatter MONTH_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM");
    private static final int CALENDAR_AREA_END = 36;
    private static final int SUMMARY_SLOT = 45;
    private static final int HOLIDAY_SLOT = 47;
    private static final int CLOSE_SLOT = 49;
    private static final int SHOP_SLOT = 51;

    private final JavaPlugin plugin;
    private final ConfigManager configManager;
    private final MessageManager messageManager;
    private final DatabaseManager databaseManager;
    private final CheckInManager checkInManager;
    private final HolidayManager holidayManager;
    private final PackManager packManager;
    private final PackShopMenu packShopMenu;
    private MakeupCardService makeupCardService;

    public void setMakeupCardService(MakeupCardService makeupCardService) {
        this.makeupCardService = makeupCardService;
    }

    public CheckInCalendarMenu(JavaPlugin plugin, ConfigManager configManager, MessageManager messageManager,
                               DatabaseManager databaseManager, CheckInManager checkInManager,
                               HolidayManager holidayManager, PackManager packManager, PackShopMenu packShopMenu) {
        this.plugin = plugin;
        this.configManager = configManager;
        this.messageManager = messageManager;
        this.databaseManager = databaseManager;
        this.checkInManager = checkInManager;
        this.holidayManager = holidayManager;
        this.packManager = packManager;
        this.packShopMenu = packShopMenu;
    }

    public void open(Player player) {
        databaseManager.loadPlayer(player.getUniqueId(), player.getName())
                .thenCombine(databaseManager.loadCheckInHistory(player.getUniqueId()), (data, history) -> new Object[]{data, history})
                .whenComplete((pair, ex) -> {
                    if (!plugin.isEnabled()) return;
                    if (ex != null || pair == null || pair[0] == null) {
                        plugin.getLogger().warning("Failed to load check-in calendar data for " + player.getName() + ": "
                                + (ex != null ? ex.getMessage() : "null"));
                        player.getScheduler().run(plugin, task -> {
                            if (player.isOnline()) {
                                messageManager.send(player, "shop.db-error");
                            }
                        }, null);
                        return;
                    }
                    PlayerCheckInData data = (PlayerCheckInData) pair[0];
                    @SuppressWarnings("unchecked")
                    Map<LocalDate, Boolean> history = (Map<LocalDate, Boolean>) pair[1];
                    player.getScheduler().run(plugin, task -> {
                        if (!player.isOnline() || !plugin.isEnabled()) return;
                        openWithData(player, data, history);
                    }, null);
                });
    }

    private void openWithData(Player player, PlayerCheckInData data, Map<LocalDate, Boolean> history) {
        long nowMillis = System.currentTimeMillis();
        LocalDate today = checkInManager.getCurrentUtcDate();
        YearMonth yearMonth = YearMonth.from(today);
        int daysInMonth = yearMonth.lengthOfMonth();
        int todayDay = today.getDayOfMonth();
        boolean canCheckInToday = configManager.isCheckInEnabled() && checkInManager.canCheckIn(data, nowMillis);
        boolean isZh = messageManager.isZh();
        boolean makeupEnabled = configManager.isMakeupEnabled() && makeupCardService != null;
        int maxMakeupDays = configManager.getMaxMakeupDays();

        Set<LocalDate> makeupDates = new HashSet<>();
        if (history != null) {
            for (Map.Entry<LocalDate, Boolean> entry : history.entrySet()) {
                if (Boolean.TRUE.equals(entry.getValue())) {
                    makeupDates.add(entry.getKey());
                }
            }
        }

        int todaySlot = todayDay - 1;
        Map<Integer, LocalDate> makeupSlots = new HashMap<>();
        ItemStack[] dayIcons = new ItemStack[daysInMonth];
        for (int day = 1; day <= daysInMonth; day++) {
            LocalDate date = yearMonth.atDay(day);
            List<HolidayEvent> dayHolidays = holidayManager != null
                    ? holidayManager.getActiveHolidays(date)
                    : List.of();
            boolean pastChecked = day < todayDay && CheckInManager.isDateAlreadyCheckedIn(data, history, date);
            boolean pastMadeUp = pastChecked && history != null && Boolean.TRUE.equals(history.get(date));
            boolean canMakeupThisDay = false;
            int makeupCost = 0;
            if (day < todayDay && !pastChecked && makeupEnabled) {
                long daysAgo = ChronoUnit.DAYS.between(date, today);
                if (maxMakeupDays <= 0 || daysAgo <= maxMakeupDays) {
                    canMakeupThisDay = true;
                    int adj = MakeupCardService.countAdjacentMakeupDays(makeupDates, date);
                    makeupCost = MakeupCardService.computeMakeupCost(
                            configManager.getMakeupCostFormula(), adj, data.streak(), data.totalDays()
                    );
                    makeupSlots.put(day - 1, date);
                }
            }
            dayIcons[day - 1] = buildDayIcon(
                    day, todayDay, canCheckInToday, pastChecked, pastMadeUp, canMakeupThisDay, makeupCost, dayHolidays, isZh
            );
        }

        CheckInCalendarHolder holder = new CheckInCalendarHolder(todaySlot, canCheckInToday, SHOP_SLOT, CLOSE_SLOT, makeupSlots);
        Component title = messageManager.get("calendar.title", Map.of("%month%", yearMonth.format(MONTH_FORMAT)));
        Inventory inv = Bukkit.createInventory(holder, 54, title);
        holder.setInventory(inv);

        for (int day = 1; day <= daysInMonth; day++) {
            inv.setItem(day - 1, dayIcons[day - 1]);
        }

        ItemStack paddingPane = GuiUtils.button(Material.BLACK_STAINED_GLASS_PANE, " ", List.of());
        for (int slot = daysInMonth; slot < CALENDAR_AREA_END; slot++) {
            inv.setItem(slot, paddingPane);
        }

        GuiUtils.fillRow(inv, 36, Material.GRAY_STAINED_GLASS_PANE);
        GuiUtils.fillRow(inv, 45, Material.GRAY_STAINED_GLASS_PANE);

        inv.setItem(SUMMARY_SLOT, buildSummaryItem(player, data, canCheckInToday, nowMillis, isZh));
        inv.setItem(HOLIDAY_SLOT, buildHolidayItem(today, isZh));
        inv.setItem(CLOSE_SLOT, buildLocalizedButton(Material.BARRIER, messageManager.get("calendar.close"), List.of()));
        inv.setItem(SHOP_SLOT, buildLocalizedButton(Material.ENDER_CHEST, messageManager.get("calendar.shop-button"), List.of()));

        player.openInventory(inv);
    }

    private ItemStack buildDayIcon(int day, int todayDay, boolean canCheckInToday,
                                   boolean pastChecked, boolean pastMadeUp,
                                   boolean canMakeupThisDay, int makeupCost,
                                   List<HolidayEvent> dayHolidays, boolean isZh) {
        Material material;
        Component displayName;
        List<Component> lore = new ArrayList<>();
        boolean glint = false;

        if (day == todayDay) {
            if (canCheckInToday) {
                material = Material.GOLD_BLOCK;
                displayName = messageManager.get("calendar.day-today-available", Map.of("%day%", String.valueOf(day)));
                lore.add(messageManager.get("calendar.day-click-checkin", Map.of()).decoration(TextDecoration.ITALIC, false));
                glint = true;
            } else {
                material = Material.EMERALD_BLOCK;
                displayName = messageManager.get("calendar.day-today-checked", Map.of("%day%", String.valueOf(day)));
            }
        } else if (day < todayDay) {
            if (pastChecked) {
                material = Material.LIME_STAINED_GLASS_PANE;
                displayName = messageManager.get(pastMadeUp ? "calendar.day-makeup-checked" : "calendar.day-checked",
                        Map.of("%day%", String.valueOf(day)));
                if (pastMadeUp) {
                    glint = true;
                }
            } else if (canMakeupThisDay) {
                material = Material.ORANGE_STAINED_GLASS_PANE;
                displayName = messageManager.get("calendar.day-missed", Map.of("%day%", String.valueOf(day)));
                lore.add(messageManager.get("calendar.day-click-makeup", Map.of("%cost%", String.valueOf(makeupCost)))
                        .decoration(TextDecoration.ITALIC, false));
            } else {
                material = Material.RED_STAINED_GLASS_PANE;
                displayName = messageManager.get("calendar.day-missed", Map.of("%day%", String.valueOf(day)));
            }
        } else {
            material = Material.GRAY_STAINED_GLASS_PANE;
            displayName = messageManager.get("calendar.day-future", Map.of("%day%", String.valueOf(day)));
        }

        if (!dayHolidays.isEmpty()) {
            lore.add(Component.empty());
            Component labelPrefix = GuiUtils.MM.deserialize(isZh ? "<red>★ 節日：</red>" : "<red>★ Holiday: </red>");
            for (HolidayEvent holiday : dayHolidays) {
                lore.add(labelPrefix.append(GuiUtils.MM.deserialize(holiday.displayName())).decoration(TextDecoration.ITALIC, false));
            }
        }

        ItemStack item = new ItemStack(material, Math.max(1, Math.min(64, day)));
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(displayName.decoration(TextDecoration.ITALIC, false));
            if (!lore.isEmpty()) {
                meta.lore(lore);
            }
            if (glint) {
                meta.setEnchantmentGlintOverride(true);
            }
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack buildSummaryItem(Player player, PlayerCheckInData data, boolean canCheckInToday, long nowMillis, boolean isZh) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        ItemMeta rawMeta = head.getItemMeta();
        if (rawMeta instanceof SkullMeta skullMeta) {
            skullMeta.setOwningPlayer(player);
            skullMeta.displayName(messageManager.get("calendar.summary-title", Map.of()).decoration(TextDecoration.ITALIC, false));

            List<Component> lore = new ArrayList<>();
            lore.add(messageManager.get("calendar.summary-streak", Map.of("%streak%", String.valueOf(data.streak())))
                    .decoration(TextDecoration.ITALIC, false));
            lore.add(messageManager.get("calendar.summary-total", Map.of("%total%", String.valueOf(data.totalDays())))
                    .decoration(TextDecoration.ITALIC, false));
            if (configManager.isMakeupEnabled()) {
                int sysCards = data.makeupCards();
                int invCards = makeupCardService != null ? makeupCardService.countInventoryCards(player) : 0;
                lore.add(messageManager.get("calendar.summary-makeup-cards", Map.of(
                        "%system%", String.valueOf(sysCards),
                        "%item%", String.valueOf(invCards),
                        "%total_cards%", String.valueOf(sysCards + invCards)
                )).decoration(TextDecoration.ITALIC, false));
            }

            String statusRaw;
            if (!configManager.isCheckInEnabled()) {
                statusRaw = messageManager.getRaw("checkin.disabled");
            } else if (canCheckInToday) {
                statusRaw = messageManager.getRaw("checkin.status-available");
            } else {
                statusRaw = messageManager.getRaw("checkin.status-cooldown")
                        .replace("%remaining%", checkInManager.getRemainingFormatted(data, nowMillis));
            }
            lore.add(messageManager.get("calendar.summary-status", Map.of("%status%", statusRaw))
                    .decoration(TextDecoration.ITALIC, false));

            MilestoneHelper.MilestoneEntry nextStreak = MilestoneHelper.findNextMilestone(
                    configManager.getRewardsConfig(), configManager, "streak", data.streak());
            MilestoneHelper.MilestoneEntry nextCumulative = MilestoneHelper.findNextMilestone(
                    configManager.getRewardsConfig(), configManager, "cumulative", data.totalDays());
            String milestoneText = formatNextMilestoneText(nextStreak, nextCumulative, isZh);
            lore.add(messageManager.get("calendar.milestone-next", Map.of("%milestone%", milestoneText))
                    .decoration(TextDecoration.ITALIC, false));

            appendMilestonePreviewLines(lore, nextStreak, true, isZh);
            appendMilestonePreviewLines(lore, nextCumulative, false, isZh);

            skullMeta.lore(lore);
            head.setItemMeta(skullMeta);
        }
        return head;
    }

    private ItemStack buildHolidayItem(LocalDate today, boolean isZh) {
        List<HolidayEvent> activeToday = holidayManager != null
                ? holidayManager.getActiveHolidays(today)
                : List.of();
        if (activeToday.isEmpty()) {
            return GuiUtils.button(
                    Material.CLOCK,
                    isZh ? "<aqua><bold>今日 UTC 日期</bold></aqua>" : "<aqua><bold>Current UTC Date</bold></aqua>",
                    List.of(
                            "<gray>" + today + " (UTC)</gray>",
                            isZh ? "<dark_gray>目前無進行中的節日活動</dark_gray>" : "<dark_gray>No active holiday events today</dark_gray>"
                    )
            );
        }

        ItemStack item = new ItemStack(Material.FIREWORK_ROCKET);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(GuiUtils.MM.deserialize(
                    isZh ? "<red><bold>節日特別活動進行中</bold></red>" : "<red><bold>Active Holiday Event</bold></red>"
            ).decoration(TextDecoration.ITALIC, false));
            List<Component> lore = new ArrayList<>();
            for (HolidayEvent holiday : activeToday) {
                lore.add(GuiUtils.MM.deserialize("<yellow>• </yellow>")
                        .append(GuiUtils.MM.deserialize(holiday.displayName()))
                        .append(GuiUtils.MM.deserialize(" <gray>(" + holiday.startDate() + " ~ " + holiday.endDate() + ")</gray>"))
                        .decoration(TextDecoration.ITALIC, false));
            }
            lore.add(Component.empty());
            lore.add(GuiUtils.MM.deserialize(
                    isZh ? "<gold>簽到即可領取節日限定加碼獎勵！</gold>" : "<gold>Check in to claim bonus holiday rewards!</gold>"
            ).decoration(TextDecoration.ITALIC, false));
            meta.lore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack buildLocalizedButton(Material material, Component name, List<Component> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(name.decoration(TextDecoration.ITALIC, false));
            if (lore != null && !lore.isEmpty()) {
                meta.lore(lore);
            }
            item.setItemMeta(meta);
        }
        return item;
    }

    private String formatNextMilestoneText(MilestoneHelper.MilestoneEntry nextStreak,
                                            MilestoneHelper.MilestoneEntry nextCumulative,
                                            boolean isZh) {
        List<String> parts = new ArrayList<>(2);
        if (nextStreak != null) {
            parts.add(isZh ? "連續 " + nextStreak.targetDays() + " 天" : nextStreak.targetDays() + "-day streak");
        }
        if (nextCumulative != null) {
            parts.add(isZh ? "累積 " + nextCumulative.targetDays() + " 天" : nextCumulative.targetDays() + " total");
        }
        if (parts.isEmpty()) {
            return isZh ? "已達成全部里程碑" : "All milestones reached";
        }
        return String.join(isZh ? " ｜ " : " | ", parts);
    }

    private void appendMilestonePreviewLines(List<Component> lore, MilestoneHelper.MilestoneEntry info, boolean isStreak, boolean isZh) {
        if (info == null) return;
        ConfigurationSection sec = info.section();
        int itemsCount = sec.getStringList("items").size();
        int cmdsCount = sec.getStringList("commands").size();
        int makeupCards = Math.max(0, sec.getInt("makeup-cards", 0));
        List<String> packs = sec.getStringList("packs");
        List<String> boxes = sec.getStringList("gift-boxes");

        String header = isStreak
                ? (isZh ? "<gold>▸ 連續 " + info.targetDays() + " 天獎勵：</gold>" : "<gold>▸ " + info.targetDays() + "-Day Streak Reward:</gold>")
                : (isZh ? "<aqua>▸ 累積 " + info.targetDays() + " 天獎勵：</aqua>" : "<aqua>▸ " + info.targetDays() + "-Day Total Reward:</aqua>");
        lore.add(GuiUtils.MM.deserialize(header).decoration(TextDecoration.ITALIC, false));

        if (makeupCards > 0) {
            lore.add(GuiUtils.MM.deserialize(isZh
                    ? "  <gray>補簽卡：<gold>" + makeupCards + "</gold> 張</gray>"
                    : "  <gray>Makeup Cards: <gold>" + makeupCards + "</gold></gray>").decoration(TextDecoration.ITALIC, false));
        }

        if (itemsCount > 0) {
            lore.add(GuiUtils.MM.deserialize(isZh
                    ? "  <gray>物品獎勵：<white>" + itemsCount + "</white> 項</gray>"
                    : "  <gray>Items: <white>" + itemsCount + "</white></gray>").decoration(TextDecoration.ITALIC, false));
        }
        if (cmdsCount > 0) {
            lore.add(GuiUtils.MM.deserialize(isZh
                    ? "  <gray>指令獎勵：<white>" + cmdsCount + "</white> 條</gray>"
                    : "  <gray>Commands: <white>" + cmdsCount + "</white></gray>").decoration(TextDecoration.ITALIC, false));
        }
        for (String packId : packs) {
            lore.add(buildPackPreviewLine(isZh ? "  <gray>禮包：</gray>" : "  <gray>Pack: </gray>", packId));
        }
        for (String boxId : boxes) {
            lore.add(buildPackPreviewLine(isZh ? "  <gray>禮物盒：</gray>" : "  <gray>Gift Box: </gray>", boxId));
        }
    }

    private Component buildPackPreviewLine(String prefixMm, String packId) {
        RandomPack pack = packManager != null ? packManager.getPack(packId) : null;
        Component packName = pack != null
                ? GuiUtils.MM.deserialize(pack.displayName())
                : Component.text(packId);
        return GuiUtils.MM.deserialize(prefixMm).append(packName).decoration(TextDecoration.ITALIC, false);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof CheckInCalendarHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;

        ClickType click = event.getClick();
        if (click != ClickType.LEFT && click != ClickType.SHIFT_LEFT && click != ClickType.RIGHT) {
            return;
        }

        int slot = event.getRawSlot();
        if (slot == holder.getCloseSlot()) {
            player.closeInventory();
            return;
        }
        if (slot == holder.getShopSlot()) {
            if (!player.hasPermission("acheckin.shop") && !player.hasPermission("acheckin.admin")) {
                messageManager.send(player, "admin.no-permission");
                player.closeInventory();
                return;
            }
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.1f);
            packShopMenu.open(player, 0);
            return;
        }
        if (slot == holder.getTodaySlot() && holder.isTodayAvailable()) {
            if (!player.hasPermission("acheckin.use")) {
                messageManager.send(player, "admin.no-permission");
                player.closeInventory();
                return;
            }
            player.closeInventory();
            checkInManager.attemptCheckIn(player);
            return;
        }
        LocalDate makeupDate = holder.getMakeupDateAt(slot);
        if (makeupDate != null) {
            if (!player.hasPermission("acheckin.use")) {
                messageManager.send(player, "admin.no-permission");
                player.closeInventory();
                return;
            }
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.1f);
            checkInManager.attemptPlayerMakeup(player, makeupDate, () -> {
                if (player.isOnline()) {
                    open(player);
                }
            });
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof CheckInCalendarHolder) {
            event.setCancelled(true);
        }
    }
}
