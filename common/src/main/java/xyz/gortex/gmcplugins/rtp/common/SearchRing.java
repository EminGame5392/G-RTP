// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only
// gortex | https://g-world.fun

package xyz.gortex.gmcplugins.rtp.common;

import java.util.Random;

public final class SearchRing {
    private final int minimum;
    private final int maximum;

    public SearchRing(int minimum, int maximum) {
        if (minimum < 0 || maximum < Math.max(1, minimum) || maximum > 100_000) {
            throw new IllegalArgumentException("Радиус должен быть в диапазоне 0–100000, максимум больше нуля.");
        }
        this.minimum = minimum;
        this.maximum = maximum;
    }

    public int bound() {
        return maximum * 2 + 1;
    }

    public boolean contains(int x, int z) {
        long distance = (long) x * x + (long) z * z;
        return distance >= (long) minimum * minimum && distance <= (long) maximum * maximum;
    }

    public int coordinate(Random random) {
        return random.nextInt(bound()) - maximum;
    }
}
