package com.bigbangcraft.regions.repository;

import com.bigbangcraft.regions.allocation.AllocationRequest;
import com.bigbangcraft.regions.allocation.AllocationRequestPreparation;
import com.bigbangcraft.regions.allocation.AllocationRequestState;
import com.bigbangcraft.regions.allocation.AllocationSearchCursor;
import com.bigbangcraft.regions.storage.DatabaseManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class AllocationRequestRepositoryTest {
    @TempDir
    Path tempDir;

    @Test
    void savingRequestPreservesPreparationAndSearchCursorChildren() throws Exception {
        DatabaseManager databaseManager = new DatabaseManager(tempDir.resolve("allocation.db"));
        databaseManager.initialize();

        try {
            String requestId = UUID.randomUUID().toString();
            AllocationRequest request = new AllocationRequest(
                requestId,
                UUID.randomUUID(),
                "manual_location",
                "minecraft:overworld",
                AllocationRequestState.PENDING,
                "TEST",
                null,
                null,
                "slot-1",
                null,
                0,
                System.currentTimeMillis(),
                System.currentTimeMillis(),
                null,
                null
            );

            AllocationRequestRepository requestRepository = new AllocationRequestRepository(databaseManager);
            AllocationRequestPreparationRepository preparationRepository = new AllocationRequestPreparationRepository(databaseManager);
            AllocationSearchCursorRepository cursorRepository = new AllocationSearchCursorRepository(databaseManager);
            requestRepository.save(request);

            preparationRepository.save(new AllocationRequestPreparation(
                requestId, 1, 10L, 20L, "slot-1", "PHYSICAL_VALIDATION|45|1,2", null, null,
                "REQUESTED", true, 10L
            ));
            cursorRepository.save(new AllocationSearchCursor(requestId));

            request.forceTransitionTo(AllocationRequestState.WAITING_FOR_CHUNKS);
            requestRepository.save(request);

            AllocationRequestPreparation preparation = preparationRepository.get(requestId);
            assertNotNull(preparation);
            assertEquals("PHYSICAL_VALIDATION|45|1,2", preparation.getChunkPlanJson());
            assertNotNull(cursorRepository.get(requestId));
        } finally {
            databaseManager.close();
        }
    }
}
