package dev.avery.acheckin.gui.admin;

import dev.avery.acheckin.gui.calendar.CheckInCalendarHolder;
import dev.avery.acheckin.gui.shop.PackShopHolder;
import dev.avery.acheckin.pack.PackPreviewHolder;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

class PreviewAndGuiContractTest {

    private static YamlConfiguration loadLangFromClasspath(String resourcePath) {
        try (InputStream stream = PreviewAndGuiContractTest.class.getClassLoader().getResourceAsStream(resourcePath)) {
            assertNotNull(stream, "Missing classpath language resource: " + resourcePath);
            try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                return YamlConfiguration.loadConfiguration(reader);
            }
        } catch (Exception e) {
            throw new AssertionError("Failed to load language resource: " + resourcePath, e);
        }
    }

    private static Set<String> collectLeafKeys(YamlConfiguration cfg) {
        Set<String> leaves = new TreeSet<>();
        for (String key : cfg.getKeys(true)) {
            if (!cfg.isConfigurationSection(key)) {
                leaves.add(key);
            }
        }
        return leaves;
    }

    @Test
    void previewHolderWithoutBoxHasNoOpenSlotAndSupportsShopReturnContext() {
        PackPreviewHolder holder = new PackPreviewHolder("starter_pack");
        assertEquals("starter_pack", holder.getPackId());
        assertNull(holder.getBoxUuid());
        assertEquals(-1, holder.getOpenSlot());
        assertFalse(holder.isFromShop());
        assertEquals(-1, holder.getReturnShopPage());
        assertEquals(-1, holder.getReturnSlot());

        holder.setFromShop(true);
        holder.setReturnShopPage(2);
        holder.setReturnSlot(48);
        assertTrue(holder.isFromShop());
        assertEquals(2, holder.getReturnShopPage());
        assertEquals(48, holder.getReturnSlot());
    }

    @Test
    void previewHolderWithBoxHasDistinctOpenAndCloseSlots() {
        PackPreviewHolder holder = new PackPreviewHolder("starter_pack", "uuid-123", 12, 14);
        assertEquals("starter_pack", holder.getPackId());
        assertEquals("uuid-123", holder.getBoxUuid());
        assertEquals(12, holder.getOpenSlot());
        assertEquals(14, holder.getCloseSlot());
        assertNotEquals(holder.getOpenSlot(), holder.getCloseSlot());
    }

    @Test
    void adminCalendarAndShopHoldersPreserveNavigationState() {
        for (String pageName : List.of(
                "MAIN", "CONFIG_MENU", "PACK_LIST", "PACK_EDIT", "PACK_APPEARANCE",
                "PACK_CONTENTS", "PACK_ENTRY_EDIT", "PACK_ENTRY_LORE",
                "REWARD_LIST", "REWARD_EDIT", "HOLIDAY_LIST", "HOLIDAY_EDIT",
                "COMMAND_LIST", "SELECTOR"
        )) {
            assertNotNull(AdminGuiHolder.PageType.valueOf(pageName));
        }

        for (String modeName : List.of("WEIGHT", "AMOUNT", "DETAILS", "REORDER", "DELETE")) {
            assertNotNull(AdminGuiHolder.ContentEditMode.valueOf(modeName));
        }

        AdminGuiHolder adminHolder = new AdminGuiHolder(
                AdminGuiHolder.PageType.PACK_ENTRY_LORE, "starter_pack", "lore",
                1, AdminGuiHolder.ContentEditMode.DETAILS, 3, "diamond"
        );
        assertEquals(AdminGuiHolder.PageType.PACK_ENTRY_LORE, adminHolder.getPageType());
        assertEquals("starter_pack", adminHolder.getTargetId());
        assertEquals("lore", adminHolder.getSubKey());
        assertEquals(1, adminHolder.getPage());
        assertEquals(AdminGuiHolder.ContentEditMode.DETAILS, adminHolder.getContentEditMode());
        assertEquals(3, adminHolder.getReturnListPage());
        assertEquals("diamond", adminHolder.getEntryId());

        CheckInCalendarHolder calendarHolder = new CheckInCalendarHolder(4, true, 51, 49);
        assertEquals(4, calendarHolder.getTodaySlot());
        assertTrue(calendarHolder.isTodayAvailable());
        assertEquals(51, calendarHolder.getShopSlot());
        assertEquals(49, calendarHolder.getCloseSlot());

        PackShopHolder shopHolder = new PackShopHolder(0, 3);
        shopHolder.setSlotPackId(0, "starter_pack");
        shopHolder.setPackStats("starter_pack", new int[]{1, 4});
        assertEquals(3, shopHolder.getTotalPages());
        assertEquals("starter_pack", shopHolder.getPackIdAt(0));
        assertArrayEquals(new int[]{1, 4}, shopHolder.getPackStats("starter_pack"));
        assertArrayEquals(new int[]{0, 0}, shopHolder.getPackStats("missing_pack"));
    }

    @Test
    void languageFilesHaveFullKeyParityAndRequiredFeatureContracts() {
        YamlConfiguration zhCfg = loadLangFromClasspath("lang/zh_TW.yml");
        YamlConfiguration enCfg = loadLangFromClasspath("lang/en_US.yml");

        Set<String> zhKeys = collectLeafKeys(zhCfg);
        Set<String> enKeys = collectLeafKeys(enCfg);
        assertEquals(enKeys, zhKeys, "zh_TW.yml 與 en_US.yml 的語系鍵值應完全對齊");

        List<String> requiredKeys = List.of(
                "checkin.today-title",
                "checkin.today-subtitle",
                "holiday.today-title",
                "holiday.today-subtitle",
                "pack.preview-open",
                "pack.preview-open-lore",
                "pack.preview-fixed",
                "pack.preview-truncated",
                "pack.preview-truncated-lore",
                "giftbox.lore-hint-open",
                "shop.lore-confirm-buy",
                "shop.confirm-hint",
                "calendar.title",
                "calendar.summary-title",
                "calendar.shop-button",
                "admin-gui.main-title",
                "admin-gui.entry-lore-list-title",
                "admin-gui.holiday-broadcast-name",
                "admin-gui.reward-cycle-streak-on",
                "admin-gui.reward-cycle-cumulative-on",
                "admin-gui.cfg-cycle-streak",
                "admin-gui.cfg-cycle-cumulative",
                "updater.suggest-check",
                "discord.check-in.title"
        );
        for (String key : requiredKeys) {
            assertTrue(zhCfg.isSet(key), "zh_TW.yml missing key: " + key);
            assertTrue(enCfg.isSet(key), "en_US.yml missing key: " + key);
            assertFalse(zhCfg.getString(key, "").isBlank(), "zh_TW.yml blank value for: " + key);
            assertFalse(enCfg.getString(key, "").isBlank(), "en_US.yml blank value for: " + key);
        }

        assertTrue(zhCfg.getString("giftbox.lore-hint-open", "").contains("Shift"),
                "zh_TW.yml giftbox.lore-hint-open 應說明 Shift 快速開啟");
        assertTrue(enCfg.getString("giftbox.lore-hint-open", "").contains("Shift"),
                "en_US.yml giftbox.lore-hint-open should describe Shift quick-open");
    }
}
