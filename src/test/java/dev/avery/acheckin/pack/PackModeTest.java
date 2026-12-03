package dev.avery.acheckin.pack;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PackModeTest {

    @Test
    void parseDefaultsToRandomForNullOrUnknown() {
        assertEquals(PackMode.RANDOM, PackMode.parse(null));
        assertEquals(PackMode.RANDOM, PackMode.parse(""));
        assertEquals(PackMode.RANDOM, PackMode.parse("random"));
        assertEquals(PackMode.RANDOM, PackMode.parse("UNKNOWN"));
    }

    @Test
    void parseRecognizesAllAndFixedAliases() {
        assertEquals(PackMode.ALL, PackMode.parse("ALL"));
        assertEquals(PackMode.ALL, PackMode.parse("all"));
        assertEquals(PackMode.ALL, PackMode.parse("FIXED"));
        assertEquals(PackMode.ALL, PackMode.parse("exact"));
    }

    @Test
    void nextTogglesBetweenRandomAndAll() {
        assertEquals(PackMode.ALL, PackMode.RANDOM.next());
        assertEquals(PackMode.RANDOM, PackMode.ALL.next());
    }
}
