package dev.avery.acheckin.gui.shop;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfirmPreferenceTest {

    @Test
    void fromNullableParsesThreeStatesAndFallbacksToFollowGlobal() {
        assertEquals(ConfirmPreference.FOLLOW_GLOBAL, ConfirmPreference.fromNullable(null));
        assertEquals(ConfirmPreference.FOLLOW_GLOBAL, ConfirmPreference.fromNullable(""));
        assertEquals(ConfirmPreference.FOLLOW_GLOBAL, ConfirmPreference.fromNullable("   "));
        assertEquals(ConfirmPreference.FOLLOW_GLOBAL, ConfirmPreference.fromNullable("FOLLOW_GLOBAL"));
        assertEquals(ConfirmPreference.FOLLOW_GLOBAL, ConfirmPreference.fromNullable("unknown"));
        assertEquals(ConfirmPreference.ENABLED, ConfirmPreference.fromNullable("ENABLED"));
        assertEquals(ConfirmPreference.ENABLED, ConfirmPreference.fromNullable("on"));
        assertEquals(ConfirmPreference.DISABLED, ConfirmPreference.fromNullable("DISABLED"));
        assertEquals(ConfirmPreference.DISABLED, ConfirmPreference.fromNullable("off"));
    }

    @Test
    void nextCycleRotatesThroughAllThreeStates() {
        assertEquals(ConfirmPreference.ENABLED, ConfirmPreference.FOLLOW_GLOBAL.nextCycle());
        assertEquals(ConfirmPreference.DISABLED, ConfirmPreference.ENABLED.nextCycle());
        assertEquals(ConfirmPreference.FOLLOW_GLOBAL, ConfirmPreference.DISABLED.nextCycle());
    }

    @Test
    void effectiveStateRespectsPersonalOverrideAndGlobalDefault() {
        assertTrue(ConfirmPreference.FOLLOW_GLOBAL.isEffectiveEnabled(true));
        assertFalse(ConfirmPreference.FOLLOW_GLOBAL.isEffectiveEnabled(false));

        assertTrue(ConfirmPreference.ENABLED.isEffectiveEnabled(true));
        assertTrue(ConfirmPreference.ENABLED.isEffectiveEnabled(false));

        assertFalse(ConfirmPreference.DISABLED.isEffectiveEnabled(true));
        assertFalse(ConfirmPreference.DISABLED.isEffectiveEnabled(false));
    }

    @Test
    void toDbValueStoresNullOnlyForFollowGlobal() {
        assertNull(ConfirmPreference.FOLLOW_GLOBAL.toDbValue());
        assertEquals("ENABLED", ConfirmPreference.ENABLED.toDbValue());
        assertEquals("DISABLED", ConfirmPreference.DISABLED.toDbValue());
    }
}
