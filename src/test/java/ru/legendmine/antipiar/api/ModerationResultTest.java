package ru.legendmine.antipiar.api;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModerationResultTest {

    @Test
    void passResultHasNoBlockingReason() {
        ModerationResult result = ModerationResult.pass();
        assertTrue(result.allowed());
        assertEquals(ModerationReason.NONE, result.reason());
    }

    @Test
    void blockedResultMustHaveReason() {
        ModerationResult result = ModerationResult.blocked(ModerationReason.LINK);
        assertFalse(result.allowed());
        assertEquals(ModerationReason.LINK, result.reason());
        assertThrows(IllegalArgumentException.class,
                () -> ModerationResult.blocked(ModerationReason.NONE));
    }

    @Test
    void invalidResultCombinationsAreRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> new ModerationResult(true, ModerationReason.LINK));
        assertThrows(IllegalArgumentException.class,
                () -> new ModerationResult(false, ModerationReason.NONE));
    }
}
