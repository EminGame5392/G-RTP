// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only
// gortex | https://g-world.fun

package xyz.gortex.gmcplugins.rtp.internal;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChunkPreparationTest {
    @Test
    void waitsForExistingNeighborAndRechecksLoadedArea() {
        WorldStub stub = new WorldStub();
        stub.loaded.add("0:0");
        ChunkPreparation preparation = new ChunkPreparation(1);
        ChunkPreparation.Column column = new ChunkPreparation.Column(15, 8);

        assertEquals(ChunkPreparation.Result.WAITING, preparation.advance(stub, column));
        assertEquals("1:0", stub.requested);
        assertTrue(column.waiting());
        assertEquals(ChunkPreparation.Result.WAITING, preparation.advance(stub, column));
        assertEquals(1, stub.requests);

        stub.completeLoad();
        preparation.prune();
        assertFalse(column.waiting());
        assertEquals(ChunkPreparation.Result.READY, preparation.advance(stub, column));
    }

    @Test
    void keepsCancelledSearchLoadInBudgetUntilPaperFinishesIt() {
        WorldStub stub = new WorldStub();
        ChunkPreparation preparation = new ChunkPreparation(1);
        assertEquals(ChunkPreparation.Result.WAITING,
                preparation.advance(stub, new ChunkPreparation.Column(8, 8)));
        assertEquals(ChunkPreparation.Result.UNAVAILABLE,
                preparation.advance(stub, new ChunkPreparation.Column(40, 8)));
        assertEquals(1, stub.requests);
        stub.load.complete(null);
        preparation.prune();
        assertEquals(ChunkPreparation.Result.WAITING,
                preparation.advance(stub, new ChunkPreparation.Column(40, 8)));
        assertEquals("2:0", stub.requested);
    }

    @Test
    void preservesLoadedOnlyModeAndRejectsMissingGeneratedData() {
        WorldStub stub = new WorldStub();
        assertEquals(ChunkPreparation.Result.UNAVAILABLE,
                new ChunkPreparation(0).advance(stub, new ChunkPreparation.Column(8, 8)));
        assertEquals(0, stub.requests);

        ChunkPreparation preparation = new ChunkPreparation(1);
        ChunkPreparation.Column column = new ChunkPreparation.Column(8, 8);
        assertEquals(ChunkPreparation.Result.WAITING, preparation.advance(stub, column));
        stub.load.complete(null);
        preparation.prune();
        assertEquals(ChunkPreparation.Result.UNAVAILABLE, preparation.advance(stub, column));
    }

    private static final class WorldStub implements ChunkPreparation.Chunks {
        private final Set<String> loaded = new HashSet<>();
        private String requested;
        private int requests;
        private CompletableFuture<Object> load;

        @Override
        public boolean loaded(int x, int z) {
            return loaded.contains(x + ":" + z);
        }

        @Override
        public CompletableFuture<?> loadExisting(int x, int z) {
            requested = x + ":" + z;
            requests++;
            load = new CompletableFuture<>();
            return load;
        }

        private void completeLoad() {
            loaded.add(requested);
            load.complete(new Object());
        }
    }
}
