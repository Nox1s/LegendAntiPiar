package ru.legendmine.antipiar.chat;

import org.junit.jupiter.api.Test;
import ru.legendmine.antipiar.api.ModerationReason;
import ru.legendmine.antipiar.api.ModerationResult;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ChatDeduplicatorTest {

    @Test
    void deduplicatesIdenticalMessageWithinWindowAndExpiresAfterwards() {
        ChatDeduplicator deduplicator = new ChatDeduplicator(50_000_000L); // 50 мс
        UUID player = UUID.randomUUID();
        ModerationResult decision = ModerationResult.blocked(ModerationReason.LINK);

        deduplicator.remember(player, "заходи на server.ru", decision, 1_000_000L);

        assertEquals(decision, deduplicator.findRecent(player, "заходи на server.ru", 10_000_000L));
        assertNull(deduplicator.findRecent(player, "другое сообщение", 10_000_000L));
        assertNull(deduplicator.findRecent(player, "заходи на server.ru", 60_000_000L));
    }
}
