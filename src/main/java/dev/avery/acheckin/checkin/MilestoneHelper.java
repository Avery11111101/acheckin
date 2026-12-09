package dev.avery.acheckin.checkin;

import dev.avery.acheckin.config.ConfigManager;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 連續簽到與累積簽到里程碑解析與循環計算共用工具。
 */
public final class MilestoneHelper {

    public record MilestoneEntry(int baseDays, int targetDays, boolean cycle, ConfigurationSection section) {}

    private MilestoneHelper() {
    }

    public static boolean isTypeCycleEnabled(ConfigManager configManager, String rootKey) {
        if (configManager == null) return false;
        if ("streak".equals(rootKey)) {
            return configManager.isStreakMilestoneCycleEnabled();
        }
        if ("cumulative".equals(rootKey)) {
            return configManager.isCumulativeMilestoneCycleEnabled();
        }
        return false;
    }

    public static boolean isMilestoneCycleEnabled(ConfigManager configManager, String rootKey, ConfigurationSection sec) {
        if (sec != null && sec.isBoolean("cycle")) {
            return sec.getBoolean("cycle");
        }
        return isTypeCycleEnabled(configManager, rootKey);
    }

    public static List<MilestoneEntry> findMatchingMilestones(FileConfiguration rewardsConfig,
                                                              ConfigManager configManager,
                                                              String rootKey,
                                                              int currentDays) {
        if (rewardsConfig == null || currentDays <= 0) return List.of();
        ConfigurationSection root = rewardsConfig.getConfigurationSection(rootKey);
        if (root == null) return List.of();

        List<MilestoneEntry> matches = new ArrayList<>();
        for (String key : root.getKeys(false)) {
            int baseDays = parsePositiveDays(key);
            if (baseDays <= 0) continue;

            ConfigurationSection sec = root.getConfigurationSection(key);
            if (sec == null) continue;

            boolean cycle = isMilestoneCycleEnabled(configManager, rootKey, sec);
            boolean matched = cycle
                    ? (currentDays % baseDays == 0)
                    : (currentDays == baseDays);
            if (matched) {
                matches.add(new MilestoneEntry(baseDays, currentDays, cycle, sec));
            }
        }
        matches.sort(Comparator.comparingInt(MilestoneEntry::baseDays));
        return matches;
    }

    public static MilestoneEntry findNextMilestone(FileConfiguration rewardsConfig,
                                                   ConfigManager configManager,
                                                   String rootKey,
                                                   int currentDays) {
        if (rewardsConfig == null) return null;
        ConfigurationSection root = rewardsConfig.getConfigurationSection(rootKey);
        if (root == null) return null;

        int safeCurrent = Math.max(0, currentDays);
        MilestoneEntry best = null;
        for (String key : root.getKeys(false)) {
            int baseDays = parsePositiveDays(key);
            if (baseDays <= 0) continue;

            ConfigurationSection sec = root.getConfigurationSection(key);
            if (sec == null) continue;

            boolean cycle = isMilestoneCycleEnabled(configManager, rootKey, sec);
            int nextTarget;
            if (!cycle) {
                if (baseDays <= safeCurrent) continue;
                nextTarget = baseDays;
            } else {
                long next = ((long) (safeCurrent / baseDays) + 1L) * baseDays;
                if (next > Integer.MAX_VALUE) continue;
                nextTarget = (int) next;
            }

            if (best == null || nextTarget < best.targetDays()
                    || (nextTarget == best.targetDays() && baseDays < best.baseDays())) {
                best = new MilestoneEntry(baseDays, nextTarget, cycle, sec);
            }
        }
        return best;
    }

    private static int parsePositiveDays(String key) {
        try {
            int days = Integer.parseInt(key);
            return days > 0 ? days : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
