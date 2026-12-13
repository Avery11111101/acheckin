package dev.avery.acheckin.pack;

import dev.avery.acheckin.config.ConfigManager;
import dev.avery.acheckin.economy.CurrencyType;
import dev.avery.acheckin.i18n.MessageManager;
import dev.avery.acheckin.webhook.DiscordWebhookService;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PackRollAndEntryTest {

    private YamlConfiguration mainConfig;
    private YamlConfiguration packsConfig;
    private PackManager packManager;

    @BeforeEach
    void setUp() {
        JavaPlugin plugin = mock(JavaPlugin.class);
        when(plugin.getName()).thenReturn("acheckin");
        when(plugin.namespace()).thenReturn("acheckin");
        when(plugin.getLogger()).thenReturn(Logger.getLogger("PackRollAndEntryTest"));

        mainConfig = new YamlConfiguration();
        packsConfig = new YamlConfiguration();

        ConfigManager configManager = mock(ConfigManager.class);
        when(configManager.getConfig()).thenReturn(mainConfig);
        when(configManager.getPacksConfig()).thenReturn(packsConfig);
        when(configManager.getDefaultGiftBoxExpireHours()).thenReturn(24L);

        packManager = new PackManager(
                plugin,
                configManager,
                mock(MessageManager.class),
                mock(DiscordWebhookService.class)
        );
    }

    @Test
    void hasCustomDisplayNameRejectsNullBlankAndDefaultMaterialName() {
        assertFalse(new PackEntry("e1", 1.0, Material.DIAMOND, 1, null, List.of(), List.of(), "").hasCustomDisplayName());
        assertFalse(new PackEntry("e2", 1.0, Material.DIAMOND, 1, "   ", List.of(), List.of(), "").hasCustomDisplayName());
        assertFalse(new PackEntry("e3", 1.0, Material.DIAMOND, 1, "DIAMOND", List.of(), List.of(), "").hasCustomDisplayName());
        assertFalse(new PackEntry("e4", 1.0, Material.DIAMOND, 1, "diamond", List.of(), List.of(), "").hasCustomDisplayName());

        assertTrue(new PackEntry("e5", 1.0, Material.DIAMOND, 1, "<aqua>Shiny Diamond</aqua>", List.of(), List.of(), "").hasCustomDisplayName());
        assertTrue(new PackEntry("e6", 1.0, null, 1, "Command Reward", List.of(), List.of("say hi"), "").hasCustomDisplayName());
    }

    @Test
    void savePackPreservesZeroWeightEntriesWhileTotalWeightSumsOnlyPositive() {
        RandomPack input = new RandomPack(
                "mixed",
                "<gold>Mixed</gold>",
                PackMode.RANDOM,
                24L,
                "CHEST",
                "",
                0,
                "",
                "",
                0.0,
                CurrencyType.VAULT,
                0,
                0,
                List.of(
                        new PackEntry("zero", 0.0, Material.DIRT, 1, "DIRT", List.of(), List.of(), ""),
                        new PackEntry("negative", -5.0, Material.COBBLESTONE, 1, "COBBLESTONE", List.of(), List.of(), ""),
                        new PackEntry("common", 75.0, Material.IRON_INGOT, 2, "<white>Iron</white>", List.of(), List.of(), ""),
                        new PackEntry("rare", 25.0, Material.DIAMOND, 1, "<aqua>Diamond</aqua>", List.of(), List.of(), "")
                ),
                999.0
        );

        packManager.savePack(input);
        RandomPack saved = packManager.getPack("mixed");
        assertNotNull(saved);
        assertEquals(4, saved.entries().size());
        assertEquals(100.0, saved.totalWeight(), 1e-6);

        PackEntry zeroEntry = saved.entries().stream().filter(e -> e.id().equals("zero")).findFirst().orElseThrow();
        PackEntry negEntry = saved.entries().stream().filter(e -> e.id().equals("negative")).findFirst().orElseThrow();
        assertEquals(0.0, zeroEntry.weight(), 1e-6);
        assertEquals(0.0, negEntry.weight(), 1e-6);
        assertTrue(packsConfig.contains("packs.mixed.entries.zero"));
        assertEquals(0.0, packsConfig.getDouble("packs.mixed.entries.zero.weight"), 1e-6);
        assertEquals(0.0, packsConfig.getDouble("packs.mixed.entries.negative.weight"), 1e-6);
        assertEquals(75.0, packsConfig.getDouble("packs.mixed.entries.common.weight"), 1e-6);
    }

    @Test
    void rollEntryNeverSelectsNonPositiveWeightsAndFollowsDistribution() {
        assertNull(packManager.rollEntry(null));

        RandomPack emptyPack = new RandomPack(
                "empty", "Empty", PackMode.RANDOM, 24L,
                "CHEST", "", 0, "", "", 0.0, CurrencyType.VAULT, 0, 0,
                List.of(), 0.0
        );
        assertNull(packManager.rollEntry(emptyPack));

        RandomPack allZeroPack = new RandomPack(
                "all_zero", "All Zero", PackMode.RANDOM, 24L,
                "CHEST", "", 0, "", "", 0.0, CurrencyType.VAULT, 0, 0,
                List.of(
                        new PackEntry("z1", 0.0, Material.DIRT, 1, "DIRT", List.of(), List.of(), ""),
                        new PackEntry("z2", -2.0, Material.STONE, 1, "STONE", List.of(), List.of(), ""),
                        new PackEntry("z3", Double.NaN, Material.SAND, 1, "SAND", List.of(), List.of(), "")
                ),
                0.0
        );
        assertNull(packManager.rollEntry(allZeroPack));

        RandomPack weightedPack = new RandomPack(
                "weighted", "Weighted", PackMode.RANDOM, 24L,
                "CHEST", "", 0, "", "", 0.0, CurrencyType.VAULT, 0, 0,
                List.of(
                        new PackEntry("zero", 0.0, Material.DIRT, 1, "DIRT", List.of(), List.of(), ""),
                        new PackEntry("neg", -10.0, Material.GRAVEL, 1, "GRAVEL", List.of(), List.of(), ""),
                        new PackEntry("common", 80.0, Material.IRON_INGOT, 1, "IRON_INGOT", List.of(), List.of(), ""),
                        new PackEntry("rare", 20.0, Material.DIAMOND, 1, "DIAMOND", List.of(), List.of(), "")
                ),
                100.0
        );

        int commonCount = 0;
        int rareCount = 0;
        int zeroOrNegCount = 0;
        int trials = 5000;
        for (int i = 0; i < trials; i++) {
            PackEntry rolled = packManager.rollEntry(weightedPack);
            assertNotNull(rolled);
            switch (rolled.id()) {
                case "common" -> commonCount++;
                case "rare" -> rareCount++;
                default -> zeroOrNegCount++;
            }
        }

        assertEquals(0, zeroOrNegCount);
        assertEquals(trials, commonCount + rareCount);
        double commonRatio = (double) commonCount / trials;
        assertTrue(commonRatio > 0.72 && commonRatio < 0.88,
                "Expected ~80% common roll ratio, got " + commonRatio);
    }

    @Test
    void saveAndReloadPreservesDailyFormulaAndRequiredItems() {
        List<PackCostItem> costs = List.of(
                new PackCostItem("ticket", Material.PAPER, 2, "<gold>中級禮包購買券</gold>", List.of(), "", true),
                new PackCostItem("iron", Material.IRON_INGOT, 5, "IRON_INGOT", List.of(), "", false)
        );
        RandomPack pack = new RandomPack(
                "mid_pack", "<light_purple>中級禮包</light_purple>", PackMode.RANDOM, 24L,
                "CHEST", "", 0, "", "",
                0.0, CurrencyType.VAULT, 0, "({streak} - 1) + 5", 10,
                costs,
                List.of(new PackEntry("e1", 10.0, Material.DIAMOND, 1, "DIAMOND", List.of(), List.of(), "")),
                10.0
        );

        packManager.savePack(pack);
        packManager.reload();

        RandomPack reloaded = packManager.getPack("mid_pack");
        assertNotNull(reloaded);
        assertTrue(reloaded.hasShopListing());
        assertEquals("({streak} - 1) + 5", reloaded.dailyLimitFormula());
        assertEquals(2, reloaded.costItems().size());
        assertEquals(Material.PAPER, reloaded.costItems().get(0).material());
        assertTrue(reloaded.costItems().get(0).matchNbt());
        assertEquals(2, reloaded.costItems().get(0).amount());
        assertEquals(Material.IRON_INGOT, reloaded.costItems().get(1).material());
        assertFalse(reloaded.costItems().get(1).matchNbt());
        assertEquals(5, reloaded.costItems().get(1).amount());
    }
}
