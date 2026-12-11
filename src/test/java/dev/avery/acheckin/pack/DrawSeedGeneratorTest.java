package dev.avery.acheckin.pack;

import dev.avery.acheckin.config.ConfigManager;
import dev.avery.acheckin.economy.CurrencyType;
import dev.avery.acheckin.i18n.MessageManager;
import dev.avery.acheckin.webhook.DiscordWebhookService;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Random;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DrawSeedGeneratorTest {

    @Test
    void buildSeedCombinesAllFourComponentsDeterministically() {
        Instant time = Instant.parse("2026-12-11T12:49:55.123Z");
        PackDrawSeed seed1 = DrawSeedGenerator.buildSeed("新手禮包", time, 842103L, 492817364, true);
        PackDrawSeed seed2 = DrawSeedGenerator.buildSeed("新手禮包", time, 842103L, 492817364, true);
        PackDrawSeed fallbackSeed = DrawSeedGenerator.buildSeed("新手禮包", time, 842103L, 492817364, false);

        assertEquals("新手禮包_2026-12-11T12:49:55.123Z_842103ms_492817364", seed1.rawSeedString());
        assertEquals(seed1.numericSeed(), seed2.numericSeed());
        assertTrue(seed1.fromRandomOrg());
        assertFalse(fallbackSeed.fromRandomOrg());
        assertTrue(fallbackSeed.rawSeedString().endsWith("(fallback)"));
    }

    @Test
    void parseRandomOrgResponseValidatesRangeAndFormat() {
        assertEquals(123456, DrawSeedGenerator.parseRandomOrgResponse("123456\n"));
        assertEquals(1, DrawSeedGenerator.parseRandomOrgResponse("1"));
        assertEquals(1_000_000_000, DrawSeedGenerator.parseRandomOrgResponse("1000000000"));
        assertNull(DrawSeedGenerator.parseRandomOrgResponse("0"));
        assertNull(DrawSeedGenerator.parseRandomOrgResponse("1000000001"));
        assertNull(DrawSeedGenerator.parseRandomOrgResponse("Error: quota exceeded"));
        assertNull(DrawSeedGenerator.parseRandomOrgResponse("   "));
    }

    @Test
    void deterministicSeedProducesReproduciblePackRoll() {
        JavaPlugin plugin = mock(JavaPlugin.class);
        when(plugin.getName()).thenReturn("acheckin");
        when(plugin.namespace()).thenReturn("acheckin");
        when(plugin.getLogger()).thenReturn(Logger.getLogger("DrawSeedGeneratorTest"));

        ConfigManager configManager = mock(ConfigManager.class);
        when(configManager.getConfig()).thenReturn(new YamlConfiguration());
        when(configManager.getPacksConfig()).thenReturn(new YamlConfiguration());
        when(configManager.getDefaultGiftBoxExpireHours()).thenReturn(24L);

        PackManager packManager = new PackManager(
                plugin,
                configManager,
                mock(MessageManager.class),
                mock(DiscordWebhookService.class)
        );

        RandomPack pack = new RandomPack(
                "starter",
                "新手禮包",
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
                        new PackEntry("e1", 10.0, Material.IRON_INGOT, 1, "IRON_INGOT", List.of(), List.of(), ""),
                        new PackEntry("e2", 20.0, Material.GOLD_INGOT, 1, "GOLD_INGOT", List.of(), List.of(), ""),
                        new PackEntry("e3", 30.0, Material.DIAMOND, 1, "DIAMOND", List.of(), List.of(), ""),
                        new PackEntry("e4", 40.0, Material.EMERALD, 1, "EMERALD", List.of(), List.of(), "")
                ),
                100.0
        );

        PackDrawSeed seed = DrawSeedGenerator.buildSeed(
                "新手禮包",
                Instant.parse("2026-12-11T12:49:55Z"),
                12345L,
                987654321,
                true
        );

        PackEntry first = packManager.rollEntry(pack, new Random(seed.numericSeed()));
        PackEntry second = packManager.rollEntry(pack, new Random(seed.numericSeed()));
        assertNotNull(first);
        assertEquals(first.id(), second.id());
    }
}
