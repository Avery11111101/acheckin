package dev.avery.acheckin.pack;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DrawAnimationModeTest {

    @Test
    void parsesConfigAndNullableValuesCorrectly() {
        assertEquals(DrawAnimationMode.PSEUDO_RANDOM, DrawAnimationMode.fromConfig(null));
        assertEquals(DrawAnimationMode.PSEUDO_RANDOM, DrawAnimationMode.fromConfig(""));
        assertEquals(DrawAnimationMode.PSEUDO_RANDOM, DrawAnimationMode.fromConfig("unknown"));
        assertEquals(DrawAnimationMode.PSEUDO_RANDOM, DrawAnimationMode.fromConfig("pseudo"));
        assertEquals(DrawAnimationMode.PSEUDO_RANDOM, DrawAnimationMode.fromConfig("roulette"));
        assertEquals(DrawAnimationMode.TRUE_RANDOM, DrawAnimationMode.fromConfig("TRUE_RANDOM"));
        assertEquals(DrawAnimationMode.TRUE_RANDOM, DrawAnimationMode.fromConfig("true"));
        assertEquals(DrawAnimationMode.TRUE_RANDOM, DrawAnimationMode.fromConfig("random"));

        assertNull(DrawAnimationMode.fromNullable(null));
        assertNull(DrawAnimationMode.fromNullable("   "));
        assertNull(DrawAnimationMode.fromNullable("invalid"));
        assertEquals(DrawAnimationMode.TRUE_RANDOM, DrawAnimationMode.PSEUDO_RANDOM.toggle());
        assertEquals(DrawAnimationMode.PSEUDO_RANDOM, DrawAnimationMode.TRUE_RANDOM.toggle());
    }

    @Test
    void rouletteStepsLandExactlyOnTargetIndex() {
        int ringSize = PackDrawAnimationMenu.ROULETTE_RING_SLOTS.length;
        assertEquals(18, ringSize);

        for (int target = 0; target < ringSize; target++) {
            int totalSteps = PackDrawAnimationMenu.computeTotalRouletteSteps(target, 2);
            assertTrue(totalSteps >= ringSize * 2);
            assertEquals(target, Math.floorMod(totalSteps, ringSize));
        }
    }

    @Test
    void rouletteTickDelaySlowsDownOverProgress() {
        int total = 40;
        int early = PackDrawAnimationMenu.computeRouletteTickDelay(5, total);
        int mid = PackDrawAnimationMenu.computeRouletteTickDelay(26, total);
        int late = PackDrawAnimationMenu.computeRouletteTickDelay(34, total);
        int finalStretch = PackDrawAnimationMenu.computeRouletteTickDelay(39, total);

        assertTrue(early <= mid);
        assertTrue(mid <= late);
        assertTrue(late <= finalStretch);
    }
}
