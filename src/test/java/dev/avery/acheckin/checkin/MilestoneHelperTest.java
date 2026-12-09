package dev.avery.acheckin.checkin;

import dev.avery.acheckin.config.ConfigManager;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MilestoneHelperTest {

    private static YamlConfiguration createRewards(String yaml) {
        YamlConfiguration cfg = new YamlConfiguration();
        try {
            cfg.loadFromString(yaml);
        } catch (Exception e) {
            throw new AssertionError(e);
        }
        return cfg;
    }

    @Test
    void cycleEnabledMatchesMultiplesForStreak7AndCumulative30() {
        YamlConfiguration rewards = createRewards("""
                streak:
                  "7":
                    commands: ["give %player% minecraft:diamond 1"]
                cumulative:
                  "30":
                    commands: ["give %player% minecraft:netherite_ingot 1"]
                """);
        ConfigManager cfgMgr = mock(ConfigManager.class);
        when(cfgMgr.isStreakMilestoneCycleEnabled()).thenReturn(true);
        when(cfgMgr.isCumulativeMilestoneCycleEnabled()).thenReturn(true);

        List<Integer> triggeredDays = new ArrayList<>();
        for (int day = 1; day <= 65; day++) {
            boolean streakHit = !MilestoneHelper.findMatchingMilestones(rewards, cfgMgr, "streak", day).isEmpty();
            boolean cumulativeHit = !MilestoneHelper.findMatchingMilestones(rewards, cfgMgr, "cumulative", day).isEmpty();
            if (streakHit || cumulativeHit) {
                triggeredDays.add(day);
            }
        }
        assertEquals(List.of(7, 14, 21, 28, 30, 35, 42, 49, 56, 60, 63), triggeredDays);
    }

    @Test
    void cycleDisabledMatchesOnlyExactDays() {
        YamlConfiguration rewards = createRewards("""
                streak:
                  "7":
                    commands: ["give %player% minecraft:diamond 1"]
                cumulative:
                  "30":
                    commands: ["give %player% minecraft:netherite_ingot 1"]
                """);
        ConfigManager cfgMgr = mock(ConfigManager.class);
        when(cfgMgr.isStreakMilestoneCycleEnabled()).thenReturn(false);
        when(cfgMgr.isCumulativeMilestoneCycleEnabled()).thenReturn(false);

        List<Integer> triggeredDays = new ArrayList<>();
        for (int day = 1; day <= 65; day++) {
            boolean streakHit = !MilestoneHelper.findMatchingMilestones(rewards, cfgMgr, "streak", day).isEmpty();
            boolean cumulativeHit = !MilestoneHelper.findMatchingMilestones(rewards, cfgMgr, "cumulative", day).isEmpty();
            if (streakHit || cumulativeHit) {
                triggeredDays.add(day);
            }
        }
        assertEquals(List.of(7, 30), triggeredDays);
    }

    @Test
    void perMilestoneOverrideAndMultipleMatchesWorkCorrectly() {
        YamlConfiguration rewards = createRewards("""
                streak:
                  "3":
                    cycle: false
                    commands: ["say 3"]
                  "7":
                    commands: ["say 7"]
                  "21":
                    cycle: false
                    commands: ["say 21"]
                """);
        ConfigManager cfgMgr = mock(ConfigManager.class);
        when(cfgMgr.isStreakMilestoneCycleEnabled()).thenReturn(true);

        assertEquals(List.of(3), MilestoneHelper.findMatchingMilestones(rewards, cfgMgr, "streak", 3)
                .stream().map(MilestoneHelper.MilestoneEntry::baseDays).toList());
        assertTrue(MilestoneHelper.findMatchingMilestones(rewards, cfgMgr, "streak", 6).isEmpty());
        assertEquals(List.of(7), MilestoneHelper.findMatchingMilestones(rewards, cfgMgr, "streak", 14)
                .stream().map(MilestoneHelper.MilestoneEntry::baseDays).toList());
        assertEquals(List.of(7, 21), MilestoneHelper.findMatchingMilestones(rewards, cfgMgr, "streak", 21)
                .stream().map(MilestoneHelper.MilestoneEntry::baseDays).toList());
    }

    @Test
    void findNextMilestoneAccountsForCycleState() {
        YamlConfiguration rewards = createRewards("""
                streak:
                  "7":
                    commands: ["say 7"]
                cumulative:
                  "30":
                    commands: ["say 30"]
                """);
        ConfigManager cfgMgr = mock(ConfigManager.class);
        when(cfgMgr.isStreakMilestoneCycleEnabled()).thenReturn(true);
        when(cfgMgr.isCumulativeMilestoneCycleEnabled()).thenReturn(false);

        MilestoneHelper.MilestoneEntry nextStreakAt7 = MilestoneHelper.findNextMilestone(rewards, cfgMgr, "streak", 7);
        assertNotNull(nextStreakAt7);
        assertEquals(14, nextStreakAt7.targetDays());

        MilestoneHelper.MilestoneEntry nextStreakAt13 = MilestoneHelper.findNextMilestone(rewards, cfgMgr, "streak", 13);
        assertNotNull(nextStreakAt13);
        assertEquals(14, nextStreakAt13.targetDays());

        MilestoneHelper.MilestoneEntry nextCumAt29 = MilestoneHelper.findNextMilestone(rewards, cfgMgr, "cumulative", 29);
        assertNotNull(nextCumAt29);
        assertEquals(30, nextCumAt29.targetDays());

        MilestoneHelper.MilestoneEntry nextCumAt30 = MilestoneHelper.findNextMilestone(rewards, cfgMgr, "cumulative", 30);
        assertNull(nextCumAt30);
    }
}
