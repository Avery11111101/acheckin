package dev.avery.acheckin.checkin;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RewardManagerTest {

    @Test
    void acceptsStandardAndGeyserPrefixedPlayerNames() {
        assertTrue(RewardManager.isValidPlayerName("Steve"));
        assertTrue(RewardManager.isValidPlayerName("Player_123"));
        assertTrue(RewardManager.isValidPlayerName("A_b-c.d"));
        assertTrue(RewardManager.isValidPlayerName(".BedrockUser"));
        assertTrue(RewardManager.isValidPlayerName("*BedrockUser"));
        assertTrue(RewardManager.isValidPlayerName("a".repeat(32)));
        assertTrue(RewardManager.isValidPlayerName("." + "a".repeat(31)));
    }

    @Test
    void rejectsWildcardLeadingDashAndInjectionPlayerNames() {
        assertFalse(RewardManager.isValidPlayerName(null));
        assertFalse(RewardManager.isValidPlayerName(""));
        assertFalse(RewardManager.isValidPlayerName("*"));
        assertFalse(RewardManager.isValidPlayerName("**"));
        assertFalse(RewardManager.isValidPlayerName(".*"));
        assertFalse(RewardManager.isValidPlayerName("."));
        assertFalse(RewardManager.isValidPlayerName("-f"));
        assertFalse(RewardManager.isValidPlayerName("--all"));
        assertFalse(RewardManager.isValidPlayerName("a*b"));
        assertFalse(RewardManager.isValidPlayerName("@a"));
        assertFalse(RewardManager.isValidPlayerName("Steve op"));
        assertFalse(RewardManager.isValidPlayerName("Steve\nop"));
        assertFalse(RewardManager.isValidPlayerName("a".repeat(33)));
    }
}
