package com.hybridac.violation;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SanctionServiceTest {

    @Test
    void incrementsFlagsRespectsCooldownAndResets() {
        SanctionService.FlagTracker tracker = new SanctionService.FlagTracker();
        UUID id = UUID.randomUUID();

        assertEquals(1, tracker.recordFlag(id, 1_000L, 60L, 5L));
        assertEquals(0, tracker.recordFlag(id, 3_000L, 60L, 5L));
        assertEquals(2, tracker.recordFlag(id, 6_000L, 60L, 5L));
        assertEquals(3, tracker.recordFlag(id, 12_000L, 60L, 5L));
        assertEquals(1, tracker.recordFlag(id, 80_000L, 60L, 5L));

        tracker.clear(id);
        assertEquals(1, tracker.recordFlag(id, 81_000L, 60L, 5L));
    }

    @Test
    void formatsCommandPlaceholdersAndSanitizesInput() {
        String command = SanctionService.formatCommand(
                "/kick %player% HybridAC #%flag% (%probability%%)",
                "Evil;Player\n",
                2,
                92.345D
        );
        assertEquals("kick EvilPlayer HybridAC #2 (92.35%)", command);

        String legacy = SanctionService.formatCommand(
                "ban %player% %progress%%",
                "Steve",
                1,
                90.0D
        );
        assertEquals("ban Steve 90%", legacy);
    }

    @Test
    void zeroCooldownAndZeroResetAllowImmediateSequentialFlags() {
        SanctionService.FlagTracker tracker = new SanctionService.FlagTracker();
        UUID id = UUID.randomUUID();

        assertEquals(1, tracker.recordFlag(id, 1_000L, 0L, 0L));
        assertEquals(2, tracker.recordFlag(id, 1_000L, 0L, 0L));
        assertEquals(3, tracker.recordFlag(id, 1_000_000L, 0L, 0L));
    }
}
