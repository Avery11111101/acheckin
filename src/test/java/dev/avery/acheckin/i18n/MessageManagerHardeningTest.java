package dev.avery.acheckin.i18n;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MessageManagerHardeningTest {

    @Test
    void sanitizeLanguageCodeRejectsPathTraversal() {
        assertEquals("zh_TW", MessageManager.sanitizeLanguageCode("zh_TW"));
        assertEquals("en-US", MessageManager.sanitizeLanguageCode("en-US"));
        assertEquals("en_US", MessageManager.sanitizeLanguageCode("../../config"));
        assertEquals("en_US", MessageManager.sanitizeLanguageCode("zh_TW/../../secret"));
        assertEquals("en_US", MessageManager.sanitizeLanguageCode(null));
    }
}
