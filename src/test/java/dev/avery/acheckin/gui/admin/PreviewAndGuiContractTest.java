package dev.avery.acheckin.gui.admin;

import dev.avery.acheckin.pack.PackPreviewHolder;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class PreviewAndGuiContractTest {

    @Test
    void previewHolderWithoutBoxHasNoOpenSlot() {
        PackPreviewHolder holder = new PackPreviewHolder("starter_pack");
        assertNull(holder.getBoxUuid());
        assertEquals(-1, holder.getOpenSlot());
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
    void adminGuiEnumsContainFullConfigAndPackPages() {
        assertNotNull(AdminGuiHolder.PageType.valueOf("CONFIG_MENU"));
        assertNotNull(AdminGuiHolder.PageType.valueOf("PACK_APPEARANCE"));
        assertNotNull(AdminGuiHolder.PageType.valueOf("PACK_ENTRY_EDIT"));
        assertNotNull(AdminGuiHolder.PageType.valueOf("COMMAND_LIST"));

        assertNotNull(AdminGuiHolder.ContentEditMode.valueOf("DETAILS"));
        assertNotNull(AdminGuiHolder.ContentEditMode.valueOf("DELETE"));
    }

    @Test
    void languageFilesIncludeQuickOpenAndPreviewButtonKeys() throws IOException {
        String zhContent = Files.readString(Path.of("src/main/resources/lang/zh_TW.yml"));
        assertTrue(zhContent.contains("Shift + 右鍵"), "zh_TW.yml 應包含 Shift + 右鍵 快速開啟提示");
        assertTrue(zhContent.contains("preview-open:"), "zh_TW.yml 缺少 preview-open");
        assertTrue(zhContent.contains("preview-open-lore:"), "zh_TW.yml 缺少 preview-open-lore");
        assertTrue(zhContent.contains("preview-fixed:"), "zh_TW.yml 缺少 preview-fixed");

        String enContent = Files.readString(Path.of("src/main/resources/lang/en_US.yml"));
        assertTrue(enContent.contains("Shift + Right-click"), "en_US.yml should mention Shift + Right-click quick-open");
        assertTrue(enContent.contains("preview-open:"), "en_US.yml missing preview-open");
        assertTrue(enContent.contains("preview-open-lore:"), "en_US.yml missing preview-open-lore");
        assertTrue(enContent.contains("preview-fixed:"), "en_US.yml missing preview-fixed");
    }
}
