package ru.legendmine.antipiar.chat;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicReference;

/** Считает короткие приглашения игрока в скользящем временном окне. */
public final class RepeatedInvitationTracker {

    private final ConcurrentMap<UUID, AtomicReference<State>> states = new ConcurrentHashMap<>();
    private volatile int threshold;
    private volatile long windowNanos;

    public RepeatedInvitationTracker(int threshold, long windowMillis) {
        configure(threshold, windowMillis);
    }

    /** Возвращает true, начиная с N-го короткого приглашения в скользящем окне. */
    public boolean record(UUID playerId, long nowNanos) {
        int currentThreshold = threshold;
        long currentWindow = windowNanos;
        AtomicReference<State> reference = states.computeIfAbsent(playerId,
                ignored -> new AtomicReference<>(new State(new long[0])));

        while (true) {
            State previous = reference.get();
            long[] timestamps = previous.timestamps();
            long effectiveNow = timestamps.length == 0
                    ? nowNanos : Math.max(nowNanos, timestamps[timestamps.length - 1]);
            int firstValid = 0;
            while (firstValid < timestamps.length
                    && effectiveNow - timestamps[firstValid] > currentWindow) {
                firstValid++;
            }

            int validCount = timestamps.length - firstValid;
            int countIncludingCurrent = validCount + 1;
            int retainedPrevious = Math.min(validCount, currentThreshold - 1);
            long[] updated = new long[retainedPrevious + 1];
            if (retainedPrevious > 0) {
                System.arraycopy(timestamps, timestamps.length - retainedPrevious,
                        updated, 0, retainedPrevious);
            }
            updated[updated.length - 1] = effectiveNow;

            if (reference.compareAndSet(previous, new State(updated))) {
                return countIncludingCurrent >= currentThreshold;
            }
        }
    }

    public void configure(int threshold, long windowMillis) {
        this.threshold = Math.max(2, Math.min(10, threshold));
        this.windowNanos = Math.max(1_000L, Math.min(300_000L, windowMillis)) * 1_000_000L;
        states.clear();
    }

    public void reset(UUID playerId) {
        states.remove(playerId);
    }

    public void cleanup(long nowNanos) {
        long currentWindow = windowNanos;
        states.forEach((uuid, reference) -> {
            State observed = reference.get();
            long[] timestamps = observed.timestamps();
            if (timestamps.length == 0 || nowNanos - timestamps[timestamps.length - 1] > currentWindow) {
                // Проверяем состояние и удаляем ключ атомарно относительно computeIfAbsent.
                states.computeIfPresent(uuid, (ignored, current) ->
                        current == reference && current.get() == observed ? null : current);
            }
        });
    }

    public void clear() {
        states.clear();
    }

    private record State(long[] timestamps) {
    }
}
