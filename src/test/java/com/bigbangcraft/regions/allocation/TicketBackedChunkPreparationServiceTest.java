package com.bigbangcraft.regions.allocation;

import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeAll;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TicketBackedChunkPreparationServiceTest {
    @BeforeAll
    static void bootMinecraft() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    @Test
    void readyPreparationDoesNotLaterTimeout() throws InterruptedException {
        ServerLevel level = mock(ServerLevel.class);
        ServerChunkCache chunkSource = mock(ServerChunkCache.class);
        when(level.getChunkSource()).thenReturn(chunkSource);
        when(chunkSource.getChunkNow(0, 0)).thenReturn(mock(LevelChunk.class));

        RegionChunkTicketManager tickets = mock(RegionChunkTicketManager.class);
        TicketLease lease = new TicketLease(level, Set.of(new ChunkPos(0, 0)), UUID.randomUUID(), Long.MAX_VALUE);
        when(tickets.acquire(org.mockito.ArgumentMatchers.eq(level), org.mockito.ArgumentMatchers.anySet(),
            org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyLong())).thenReturn(lease);

        TicketBackedChunkPreparationService service = new TicketBackedChunkPreparationService(tickets);
        ChunkPreparationPlan plan = new ChunkPreparationPlan(Set.of(new ChunkPos(0, 0)), Duration.ofMillis(50),
            PreparationPurpose.PHYSICAL_VALIDATION);
        String requestId = UUID.randomUUID().toString();
        ReservedPlotCandidate candidate = new ReservedPlotCandidate(requestId, "slot", "__manual_location__",
            "minecraft:overworld", new PlotFootprint(0, 15, 0, 15));
        List<PreparationResult> results = new java.util.ArrayList<>();

        service.beginPreparation(level, candidate, plan, (handle, result) -> results.add(result));
        service.tick();
        Thread.sleep(100);
        service.tick();

        assertEquals(1, results.size());
        assertEquals(PreparationResultType.READY, results.getFirst().type());
        verify(tickets, never()).release(lease);
    }
}
