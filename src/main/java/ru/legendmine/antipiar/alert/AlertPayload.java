package ru.legendmine.antipiar.alert;

import ru.legendmine.antipiar.api.ChannelType;
import ru.legendmine.antipiar.api.ModerationReason;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Событие потенциального пиара для рассылки уведомлений администраторам и в Discord. */
public record AlertPayload(
        UUID playerId,
        String playerName,
        ChannelType channelType,
        String channelDisplayName,
        ModerationReason reason,
        String matchedFragment,
        String rawMessage,
        Instant timestamp
) {
    public AlertPayload {
        Objects.requireNonNull(playerId, "playerId");
        playerName = playerName == null || playerName.isBlank() ? "unknown" : playerName;
        channelType = channelType == null ? ChannelType.PUBLIC_CHAT : channelType;
        channelDisplayName = channelDisplayName == null || channelDisplayName.isBlank()
                ? channelType.defaultDisplayName()
                : channelDisplayName;
        Objects.requireNonNull(reason, "reason");
        matchedFragment = matchedFragment == null ? "" : matchedFragment;
        rawMessage = rawMessage == null ? "" : rawMessage;
        timestamp = timestamp == null ? Instant.now() : timestamp;
    }

    /** Обратно совместимое перечисление для существующих вызовов/тестов. */
    public enum ModerationSource {
        PUBLIC_CHAT(ChannelType.PUBLIC_CHAT),
        PRIVATE_MESSAGE(ChannelType.PRIVATE_MESSAGE);

        private final ChannelType channelType;

        ModerationSource(ChannelType channelType) {
            this.channelType = channelType;
        }

        public String displayName() {
            return channelType.defaultDisplayName();
        }

        public ChannelType toChannelType() {
            return channelType;
        }
    }

    public AlertPayload(UUID playerId,
                        String playerName,
                        ModerationSource source,
                        ModerationReason reason,
                        String rawMessage,
                        Instant timestamp) {
        this(
                playerId,
                playerName,
                source == null ? ChannelType.PUBLIC_CHAT : source.toChannelType(),
                source == null ? ChannelType.PUBLIC_CHAT.defaultDisplayName() : source.displayName(),
                reason,
                "",
                rawMessage,
                timestamp
        );
    }
}
