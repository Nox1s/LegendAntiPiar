package ru.legendmine.antipiar.api;

import net.kyori.adventure.text.Component;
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
        assertFalse(result.isBlocked());
        assertEquals(ModerationReason.NONE, result.reason());
    }

    @Test
    void blockedResultMustHaveReasonAndMetadata() {
        Component denial = Component.text("Blocked");
        ModerationResult result = ModerationResult.blocked(
                ModerationReason.LINK, "evil.example", denial, 12_345L
        );
        assertFalse(result.allowed());
        assertTrue(result.isBlocked());
        assertEquals(ModerationReason.LINK, result.reason());
        assertEquals("evil.example", result.matchedFragmentOptional().orElseThrow());
        assertEquals(denial, result.denialMessageOptional().orElseThrow());
        assertEquals(12_345L, result.durationNanos());
        assertThrows(IllegalArgumentException.class,
                () -> ModerationResult.blocked(ModerationReason.NONE));
    }

    @Test
    void invalidResultCombinationsAreRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> new ModerationResult(true, ModerationReason.LINK));
        assertThrows(IllegalArgumentException.class,
                () -> new ModerationResult(false, ModerationReason.NONE));
        assertThrows(IllegalArgumentException.class,
                () -> new ModerationResult(false, ModerationReason.LINK, null, null, true, 0L));
    }

    @Test
    void contextBuilderAppliesCustomDisplayNameAndFlags() {
        ModerationContext ctx = ModerationContext.builder(ChannelType.CLAN_CHAT)
                .channelDisplayName("Клан Alpha")
                .checkNewPlayerDelay(false)
                .triggerAlerts(false)
                .build();

        assertEquals(ChannelType.CLAN_CHAT, ctx.channelType());
        assertEquals("Клан Alpha", ctx.channelDisplayName());
        assertFalse(ctx.checkNewPlayerDelay());
        assertFalse(ctx.triggerAlerts());
        assertTrue(ctx.notifyPlayer());
    }
}
