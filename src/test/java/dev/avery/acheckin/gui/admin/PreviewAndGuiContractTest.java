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
    void languageFilesDoNotRequireShiftRightClickAndHaveOpenButtonKeys() throws IOException {
        for (String lang : new String[]{"zh_TW.yml", "en_US.yml"}) {
            String content = Files.readString(Path.of("src/main/resources/lang", lang));
            assertFalse(content.contains("Shift + 右鍵"), lang + " 不應包含 Shift + 右鍵");
            assertFalse(content.contains("Shift + Right-click"), lang + " should not mention Shift + Right-click");
            assertTrue(content.contains("preview-open:"), lang + " 缺少 preview-open");
            assertTrue(content.contains("preview-open-lore:"), lang + " 缺少 preview-open-lore");
            assertTrue(content.contains("preview-fixed:"), lang + " 缺少 preview-fixed");
        }
    }
}
