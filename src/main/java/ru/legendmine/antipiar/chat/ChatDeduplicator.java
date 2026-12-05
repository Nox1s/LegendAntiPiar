package ru.legendmine.antipiar.chat;

import ru.legendmine.antipiar.api.ModerationResult;

import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Предотвращает двойную обработку одного и того же сообщения, когда Paper вызывает
 * одновременно AsyncChatEvent и устаревший AsyncPlayerChatEvent для совместимости со старыми плагинами.
 */
public final class ChatDeduplicator {

    private static final long DEFAULT_WINDOW_NANOS = 80_000_000L; // 80 мс

    private final long windowNanos;
    private final ConcurrentMap<UUID, RecentEntry> recent = new ConcurrentHashMap<>();

    public ChatDeduplicator() {
        this(DEFAULT_WINDOW_NANOS);
    }

    public ChatDeduplicator(long windowNanos) {
        this.windowNanos = Math.max(1_000_000L, windowNanos);
    }

    public ModerationResult findRecent(UUID senderId, String plainMessage, long nowNanos) {
        RecentEntry entry = recent.get(senderId);
        if (entry == null) {
            return null;
        }
        if (nowNanos - entry.timestampNanos() <= windowNanos
                && Objects.equals(entry.plainMessage(), plainMessage)) {
            return entry.result();
        }
        return null;
    }

    public void remember(UUID senderId, String plainMessage, ModerationResult result, long nowNanos) {
        recent.put(senderId, new RecentEntry(plainMessage, result, nowNanos));
    }

    public void cleanup(long nowNanos) {
        long expireBefore = nowNanos - (windowNanos * 10L);
        recent.forEach((uuid, entry) -> {
            if (entry.timestampNanos() < expireBefore) {
                recent.remove(uuid, entry);
            }
        });
    }

    public void remove(UUID senderId) {
        recent.remove(senderId);
    }

    public void clear() {
        recent.clear();
    }

    private record RecentEntry(
            String plainMessage,
            ModerationResult result,
            long timestampNanos
    ) {
    }
}
