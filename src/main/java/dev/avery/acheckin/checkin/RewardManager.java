package dev.avery.acheckin.checkin;

import dev.avery.acheckin.config.ConfigManager;
import dev.avery.acheckin.i18n.MessageManager;
import dev.avery.acheckin.pack.ItemSerializer;
import dev.avery.acheckin.pack.PackManager;
import dev.avery.acheckin.storage.DatabaseManager;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 簽到獎勵發放引擎（含每日基礎、連續里程碑、累積里程碑與節日特殊簽到）。
 */
public class RewardManager {
    /**
     * 僅允許合法玩家名稱（含 Geyser/Floodgate 前綴 `.` 或 `*`，但必須接續英數底線，禁止獨立 `*` 或 `-` 開頭以防萬用字元與旗標注入）。
     */
    private static final Pattern VALID_PLAYER_NAME = Pattern.compile("^(?=.{1,32}$)[.*]?[a-zA-Z0-9_][a-zA-Z0-9_.-]*$");
    private final JavaPlugin plugin;
    private final ConfigManager configManager;
    private final MessageManager messageManager;
    private final PackManager packManager;
    private final DatabaseManager databaseManager;
    private final HolidayManager holidayManager;
    private MakeupCardService makeupCardService;

    public void setMakeupCardService(MakeupCardService makeupCardService) {
        this.makeupCardService = makeupCardService;
    }

    public RewardManager(JavaPlugin plugin, ConfigManager configManager, MessageManager messageManager,
                         PackManager packManager, DatabaseManager databaseManager, HolidayManager holidayManager) {
        this.plugin = plugin;
        this.configManager = configManager;
        this.messageManager = messageManager;
        this.packManager = packManager;
        this.databaseManager = databaseManager;
        this.holidayManager = holidayManager;
    }

    public void grantRewards(Player player, int streak, int totalDays) {
        var rewards = configManager.getRewardsConfig();

        ConfigurationSection dailySec = rewards.getConfigurationSection("daily");
        if (dailySec != null && dailySec.getBoolean("enabled", true)) {
            executeRewardSection(player, dailySec, streak, totalDays);
        }

        List<MilestoneHelper.MilestoneEntry> streakMatches =
                MilestoneHelper.findMatchingMilestones(rewards, configManager, "streak", streak);
        if (!streakMatches.isEmpty()) {
            messageManager.send(player, "checkin.milestone-streak", Map.of("%streak%", String.valueOf(streak)));
            for (MilestoneHelper.MilestoneEntry entry : streakMatches) {
                executeRewardSection(player, entry.section(), streak, totalDays);
            }
        }

        List<MilestoneHelper.MilestoneEntry> cumulativeMatches =
                MilestoneHelper.findMatchingMilestones(rewards, configManager, "cumulative", totalDays);
        if (!cumulativeMatches.isEmpty()) {
            messageManager.send(player, "checkin.milestone-cumulative", Map.of("%total%", String.valueOf(totalDays)));
            for (MilestoneHelper.MilestoneEntry entry : cumulativeMatches) {
                executeRewardSection(player, entry.section(), streak, totalDays);
            }
        }

        grantHolidayRewards(player, streak, totalDays);
    }

    private void grantHolidayRewards(Player player, int streak, int totalDays) {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        List<HolidayEvent> activeHolidays = holidayManager.getActiveHolidays(today);
        if (activeHolidays.isEmpty()) return;

        UUID uuid = player.getUniqueId();
        String playerName = player.getName();
        for (HolidayEvent holiday : activeHolidays) {
            String cycleKey = holiday.resolveCycleKey(today);
            databaseManager.claimHolidayIfAbsent(uuid, holiday.id(), cycleKey)
                    .thenAccept(claimedNow -> {
                        if (!Boolean.TRUE.equals(claimedNow)) return;
                        if (!plugin.isEnabled()) {
                            rollbackHoliday(uuid, playerName, holiday.id(), cycleKey);
                            return;
                        }
                        Bukkit.getGlobalRegionScheduler().run(plugin, task -> {
                            if (!player.isOnline() || !plugin.isEnabled()) {
                                rollbackHoliday(uuid, playerName, holiday.id(), cycleKey);
                                return;
                            }
                            messageManager.send(player, "checkin.holiday-bonus", Map.of("%holiday%", holiday.displayName()));
                            deliverRewardBundle(
                                    player,
                                    holiday.commands(),
                                    holiday.itemsBase64(),
                                    holiday.packs(),
                                    holiday.giftBoxes(),
                                    0,
                                    streak,
                                    totalDays
                            );
                        });
                    })
                    .exceptionally(ex -> {
                        plugin.getLogger().warning("Skipped holiday reward for " + playerName + " due to DB error: " + ex.getMessage());
                        return null;
                    });
        }
    }

    private void rollbackHoliday(UUID uuid, String playerName, String holidayId, String cycleKey) {
        databaseManager.rollbackHolidayClaim(uuid, holidayId, cycleKey).whenComplete((v, rbEx) -> {
            if (rbEx != null) {
                plugin.getLogger().severe("Failed to rollback holiday claim (" + holidayId + ") for offline player " + playerName + " (" + uuid + "): " + rbEx.getMessage());
            } else {
                plugin.getLogger().info("Rolled back holiday claim (" + holidayId + ") for offline player " + playerName + " (" + uuid + ").");
            }
        });
    }

    public static boolean isValidPlayerName(String playerName) {
        return playerName != null && VALID_PLAYER_NAME.matcher(playerName).matches();
    }

    private void executeRewardSection(Player player, ConfigurationSection sec, int streak, int totalDays) {
        deliverRewardBundle(
                player,
                sec.getStringList("commands"),
                sec.getStringList("items"),
                sec.getStringList("packs"),
                sec.getStringList("gift-boxes"),
                Math.max(0, sec.getInt("makeup-cards", 0)),
                streak,
                totalDays
        );
    }

    private void deliverRewardBundle(Player player, List<String> commands, List<String> itemsBase64,
                                     List<String> packs, List<String> giftBoxes, int makeupCards, int streak, int totalDays) {
        if (makeupCards > 0 && makeupCardService != null) {
            makeupCardService.giveMakeupCards(player, makeupCards, MakeupCardService.DeliveryMode.AUTO);
        }
        if (!commands.isEmpty()) {
            String playerName = player.getName();
            if (!isValidPlayerName(playerName)) {
                plugin.getLogger().warning("Blocked reward console commands for invalid player name: " + playerName);
            } else {
                for (String cmd : commands) {
                    if (cmd == null) continue;
                    String parsed = cmd.replace("%player%", playerName)
                            .replace("%streak%", String.valueOf(streak))
                            .replace("%total%", String.valueOf(totalDays))
                            .trim();
                    while (parsed.startsWith("/")) {
                        parsed = parsed.substring(1).trim();
                    }
                    if (parsed.isEmpty() || parsed.indexOf('\n') >= 0 || parsed.indexOf('\r') >= 0) {
                        plugin.getLogger().warning("Skipped invalid or empty reward console command for " + playerName);
                        continue;
                    }
                    boolean dispatched = Bukkit.dispatchCommand(Bukkit.getConsoleSender(), parsed);
                    if (!dispatched) {
                        plugin.getLogger().warning("Reward console command returned false for " + playerName + ": " + parsed);
                    }
                }
            }
        }

        for (String base64 : itemsBase64) {
            ItemStack item = ItemSerializer.fromBase64(base64);
            if (item != null && !item.getType().isAir()) {
                packManager.giveItemSafe(player, item);
            }
        }

        for (String packId : packs) {
            packManager.openPackAnimated(player, packId, false, streak, totalDays);
        }

        if (configManager.isGiftBoxEnabled()) {
            for (String boxId : giftBoxes) {
                ItemStack box = packManager.createGiftBox(boxId);
                if (box != null) {
                    packManager.giveItemSafe(player, box);
                }
            }
        }
    }
}
