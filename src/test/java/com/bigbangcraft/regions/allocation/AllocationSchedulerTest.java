package com.bigbangcraft.regions.allocation;

import com.bigbangcraft.regions.config.ConfigManager;
import net.minecraft.server.MinecraftServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.mockito.Mockito.*;

class AllocationSchedulerTest {
    @Test
    void pollsChunkPreparationsEveryTickButProcessesRequestsEveryFiveTicks(@TempDir Path configDir) {
        TerrainAllocationCoordinator coordinator = mock(TerrainAllocationCoordinator.class);
        AllocationScheduler scheduler = new AllocationScheduler(coordinator, new ConfigManager(configDir));
        MinecraftServer server = mock(MinecraftServer.class);

        for (int tick = 0; tick < 5; tick++) {
            scheduler.tick(server);
        }

        verify(coordinator, times(5)).tickChunkPreparations();
        verify(coordinator, times(5)).processCreationWork(server);
        verify(coordinator, times(1)).processNextRequest(server);
        verify(coordinator, never()).releaseExpiredReservations();
    }

    @Test
    void skipsSlowAllocationStepWhenCreationWorkIsActive(@TempDir Path configDir) {
        TerrainAllocationCoordinator coordinator = mock(TerrainAllocationCoordinator.class);
        when(coordinator.processCreationWork(any())).thenReturn(1);
        AllocationScheduler scheduler = new AllocationScheduler(coordinator, new ConfigManager(configDir));
        MinecraftServer server = mock(MinecraftServer.class);

        for (int tick = 0; tick < 5; tick++) {
            scheduler.tick(server);
        }

        verify(coordinator, never()).processNextRequest(server);
    }
}
