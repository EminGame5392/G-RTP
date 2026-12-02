// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only
// gortex | https://g-world.fun

package xyz.gortex.gmcplugins.rtp.internal;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

public final class ChunkPreparation {
    public enum Result { READY, WAITING, UNAVAILABLE }

    public interface Chunks {
        boolean loaded(int x, int z);
        CompletableFuture<?> loadExisting(int x, int z);
    }

    private final int limit;
    private final Set<CompletableFuture<?>> outstanding = new HashSet<>();

    public ChunkPreparation(int limit) {
        this.limit = limit;
    }

    public void prune() {
        outstanding.removeIf(CompletableFuture::isDone);
    }

    public Result advance(Chunks world, Column column) {
        if (column.load != null) {
            if (!column.load.isDone()) {
                return Result.WAITING;
            }
            if (column.load.isCompletedExceptionally() || column.load.getNow(null) == null) {
                return Result.UNAVAILABLE;
            }
            column.load = null;
        }
        int maxX = (column.x + 1) >> 4;
        int maxZ = (column.z + 1) >> 4;
        for (int x = (column.x - 1) >> 4; x <= maxX; x++) {
            for (int z = (column.z - 1) >> 4; z <= maxZ; z++) {
                if (!world.loaded(x, z)) {
                    if (outstanding.size() >= limit || column.requested++ >= 4) {
                        return Result.UNAVAILABLE;
                    }
                    try {
                        column.load = Objects.requireNonNull(world.loadExisting(x, z));
                    } catch (RuntimeException rejected) {
                        return Result.UNAVAILABLE;
                    }
                    outstanding.add(column.load);
                    return Result.WAITING;
                }
            }
        }
        return Result.READY;
    }

    public static final class Column {
        public final int x;
        public final int z;
        private CompletableFuture<?> load;
        private int requested;

        public Column(int x, int z) {
            this.x = x;
            this.z = z;
        }

        public boolean waiting() {
            return load != null && !load.isDone();
        }
    }
}
