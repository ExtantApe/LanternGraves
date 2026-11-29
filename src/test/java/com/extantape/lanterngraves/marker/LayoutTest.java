package com.extantape.lanterngraves.marker;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LayoutTest {
    @Test
    void withRoomTheLanternStandsOnAPostThatReachesIt() {
        Layout l = Layout.choose(true, true);
        assertTrue(l.hasPost());
        assertTrue(l.post() >= l.lift(), "the post touches the lantern's base");
        assertTrue(l.post() < l.lift() + Layout.LANTERN_HEIGHT, "the post doesn't poke out of the lantern's top");
        assertTrue(l.hitbox() >= l.lift() + Layout.LANTERN_HEIGHT, "the click box covers the whole lantern");
        assertTrue(l.label() > l.hitbox(), "the label floats above what you click");
    }

    @Test
    void aCrawlSpaceGetsTheLowLanternWithNoPost() {
        Layout l = Layout.choose(true, false);
        assertFalse(l.hasPost());
        assertEquals(Layout.LOW_LIFT, l.lift());
    }

    @Test
    void withThePostOffItIsExactlyTheOldLantern() {
        Layout l = Layout.choose(false, true);
        assertFalse(l.hasPost());
        assertEquals(0.15f, l.lift());
        assertEquals(1.1f, l.hitbox(), 1e-6);
        assertEquals(1.15, l.label(), 1e-6);
    }

    @Test
    void theRaisedLanternFitsUnderAPlayerHighCeiling() {
        // A player stands in two blocks; the raised lantern must fit in the same space.
        assertTrue(Layout.reach() < 2.0);
        assertTrue(Layout.choose(true, true).label() < 2.0 + 0.5);
    }
}
