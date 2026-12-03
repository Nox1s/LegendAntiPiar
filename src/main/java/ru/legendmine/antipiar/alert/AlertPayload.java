package ru.legendmine.antipiar.alert;

import ru.legendmine.antipiar.api.ModerationReason;

import java.time.Instant;
import java.util.UUID;

/** Событие потенциального пиара для рассылки уведомлений администраторам. */
public record AlertPayload(
        UUID playerId,
        String playerName,
        ModerationSource source,
        ModerationReason reason,
        String rawMessage,
        Instant timestamp
) {
    public enum ModerationSource {
        PUBLIC_CHAT("Публичный чат"),
        PRIVATE_MESSAGE("Личные сообщения");

        private final String displayName;

        ModerationSource(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() {
            return displayName;
        }
    }
}
