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
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 簽到獎勵發放引擎（含每日基礎、連續里程碑、累積里程碑與節日特殊簽到）。
 */
public class RewardManager {
    private static final Pattern VALID_PLAYER_NAME = Pattern.compile("^[a-zA-Z0-9_]{3,16}$");
    private final JavaPlugin plugin;
    private final ConfigManager configManager;
    private final MessageManager messageManager;
    private final PackManager packManager;
    private final DatabaseManager databaseManager;
    private final HolidayManager holidayManager;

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

        ConfigurationSection streakSec = rewards.getConfigurationSection("streak." + streak);
        if (streakSec != null) {
            messageManager.send(player, "checkin.milestone-streak", Map.of("%streak%", String.valueOf(streak)));
            executeRewardSection(player, streakSec, streak, totalDays);
        }

        ConfigurationSection cumulativeSec = rewards.getConfigurationSection("cumulative." + totalDays);
        if (cumulativeSec != null) {
            messageManager.send(player, "checkin.milestone-cumulative", Map.of("%total%", String.valueOf(totalDays)));
            executeRewardSection(player, cumulativeSec, streak, totalDays);
        }

        grantHolidayRewards(player, streak, totalDays);
    }

    private void grantHolidayRewards(Player player, int streak, int totalDays) {
        LocalDate today = LocalDate.now();
        List<HolidayEvent> activeHolidays = holidayManager.getActiveHolidays(today);
        if (activeHolidays.isEmpty()) return;

        for (HolidayEvent holiday : activeHolidays) {
            String cycleKey = holiday.resolveCycleKey(today);
            databaseManager.claimHolidayIfAbsent(player.getUniqueId(), holiday.id(), cycleKey)
                    .thenAccept(claimedNow -> {
                        if (!Boolean.TRUE.equals(claimedNow)) return;
                        Bukkit.getGlobalRegionScheduler().run(plugin, task -> {
                            if (!player.isOnline()) return;
                            messageManager.send(player, "checkin.holiday-bonus", Map.of("%holiday%", holiday.displayName()));
                            deliverRewardBundle(
                                    player,
                                    holiday.commands(),
                                    holiday.itemsBase64(),
                                    holiday.packs(),
                                    holiday.giftBoxes(),
                                    streak,
                                    totalDays
                            );
                        });
                    })
                    .exceptionally(ex -> {
                        plugin.getLogger().warning("Skipped holiday reward for " + player.getName() + " due to DB error: " + ex.getMessage());
                        return null;
                    });
        }
    }

    private void executeRewardSection(Player player, ConfigurationSection sec, int streak, int totalDays) {
        deliverRewardBundle(
                player,
                sec.getStringList("commands"),
                sec.getStringList("items"),
                sec.getStringList("packs"),
                sec.getStringList("gift-boxes"),
                streak,
                totalDays
        );
    }

    private void deliverRewardBundle(Player player, List<String> commands, List<String> itemsBase64,
                                     List<String> packs, List<String> giftBoxes, int streak, int totalDays) {
        if (!commands.isEmpty()) {
            if (!VALID_PLAYER_NAME.matcher(player.getName()).matches()) {
                plugin.getLogger().warning("Blocked reward console commands for invalid player name: " + player.getName());
            } else {
                for (String cmd : commands) {
                    String parsed = cmd.replace("%player%", player.getName())
                            .replace("%streak%", String.valueOf(streak))
                            .replace("%total%", String.valueOf(totalDays));
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), parsed);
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
            packManager.openPackDirect(player, packId, false);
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
