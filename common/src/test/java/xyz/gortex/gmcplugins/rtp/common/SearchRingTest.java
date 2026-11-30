// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only
// gortex | https://g-world.fun

package xyz.gortex.gmcplugins.rtp.common;

import java.util.Random;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SearchRingTest {
    @Test
    void respectsBothEdgesAndUsesWideArithmetic() {
        SearchRing ring = new SearchRing(64, 100_000);
        assertFalse(ring.contains(63, 0));
        assertTrue(ring.contains(0, -64));
        assertTrue(ring.contains(100_000, 0));
        assertFalse(ring.contains(100_000, 1));
        assertThrows(IllegalArgumentException.class, () -> new SearchRing(2, 1));
    }

    @Test
    void generatesBothInclusiveBounds() {
        SearchRing ring = new SearchRing(0, 5);
        assertEquals(-5, ring.coordinate(new Random() {
            @Override
            public int nextInt(int bound) { return 0; }
        }));
        assertEquals(5, ring.coordinate(new Random() {
            @Override
            public int nextInt(int bound) { return bound - 1; }
        }));
    }
}
