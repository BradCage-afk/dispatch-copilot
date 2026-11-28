package com.example.dispatch.pipeline;

import com.example.dispatch.DispatchSystem;
import com.example.dispatch.SystemConfig;
import com.example.dispatch.persistence.DbConfig;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PipelineIT {
    @Test
    void endToEndIdempotentAndPreviewsCreateNothing() {
        try (DispatchSystem sys = new DispatchSystem(SystemConfig.offlineTest(DbConfig.h2Memory("p-" + UUID.randomUUID())))) {
            long before = sys.daos.tx().<Long>read(c -> sys.daos.incidents().count(c));
            for (String partial : new String[]{"fire", "fire near silk", "fire near silk board, people trapped"}) {
                MessagePipeline.Preview p = sys.pipeline.preview(partial);
                assertNotNull(p.priority());
            }
            assertEquals((long) before, (long) sys.daos.tx().<Long>read(c -> sys.daos.incidents().count(c)), "previews persist nothing");

            MessagePipeline.Result a = sys.pipeline.process("fire near silk board, people trapped", "session-1");
            MessagePipeline.Result b = sys.pipeline.process("fire near silk board, people trapped", "session-1");
            assertTrue(b.replayed());
            assertEquals(a.incident().id, b.incident().id);
            assertEquals(before + 1, (long) sys.daos.tx().<Long>read(c -> sys.daos.incidents().count(c)));

            assertEquals("silk_board", a.incident().placeId);
            assertFalse(sys.daos.tx().read(c -> sys.daos.incidents().findFactors(c, a.incident().id)).isEmpty());
            assertTrue(a.stageMs().get("total") >= 0);
            assertThrows(IllegalArgumentException.class, () -> sys.pipeline.process("x".repeat(1001), null));
            assertThrows(IllegalArgumentException.class, () -> sys.pipeline.process("   ", null));
        }
    }
}
