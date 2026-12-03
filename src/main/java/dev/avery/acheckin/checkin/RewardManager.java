package dev.avery.acheckin.checkin;

import dev.avery.acheckin.config.ConfigManager;
import dev.avery.acheckin.i18n.MessageManager;
import dev.avery.acheckin.pack.PackManager;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.Map;

public class RewardManager {
    private final ConfigManager configManager;
    private final MessageManager messageManager;
    private final PackManager packManager;

    public RewardManager(ConfigManager configManager, MessageManager messageManager, PackManager packManager) {
        this.configManager = configManager;
        this.messageManager = messageManager;
        this.packManager = packManager;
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
    }

    private void executeRewardSection(Player player, ConfigurationSection sec, int streak, int totalDays) {
        for (String cmd : sec.getStringList("commands")) {
            String parsed = cmd.replace("%player%", player.getName())
                    .replace("%streak%", String.valueOf(streak))
                    .replace("%total%", String.valueOf(totalDays));
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), parsed);
        }

        for (String packId : sec.getStringList("packs")) {
            packManager.openPackDirect(player, packId, false);
        }

        if (configManager.isGiftBoxEnabled()) {
            for (String boxId : sec.getStringList("gift-boxes")) {
                ItemStack box = packManager.createGiftBox(boxId);
                if (box != null) {
                    packManager.giveItemSafe(player, box);
                }
            }
        }
    }
}
