package ru.legendmine.antipiar.metrics;

import java.util.concurrent.atomic.LongAccumulator;
import java.util.concurrent.atomic.LongAdder;

/** Потокобезопасные счётчики и фиксированная гистограмма времени Fast Path. */
public final class PluginStatistics {

    private static final long[] HISTOGRAM_UPPER_BOUNDS_NANOS = {
            50_000L, 100_000L, 250_000L, 500_000L,
            1_000_000L, 2_000_000L, 5_000_000L, 10_000_000L,
            25_000_000L, 50_000_000L
    };

    private final LongAdder checkedMessages = new LongAdder();
    private final LongAdder blockedMessages = new LongAdder();
    private final LongAdder handlerErrors = new LongAdder();
    private final LongAdder totalProcessingNanos = new LongAdder();
    private final LongAccumulator maximumProcessingNanos = new LongAccumulator(Long::max, 0L);
    private final LongAdder[] processingHistogram = createHistogram();

    public void messageChecked() {
        checkedMessages.increment();
    }

    public void messageBlocked() {
        blockedMessages.increment();
    }

    public void handlerError() {
        handlerErrors.increment();
    }

    public void recordProcessingTime(long nanos) {
        long safeNanos = Math.max(0L, nanos);
        totalProcessingNanos.add(safeNanos);
        maximumProcessingNanos.accumulate(safeNanos);
        processingHistogram[findBucket(safeNanos)].increment();
    }

    public Snapshot snapshot() {
        long checked = checkedMessages.sum();
        long totalNanos = totalProcessingNanos.sum();
        long samples = 0L;
        long[] bucketCounts = new long[processingHistogram.length];
        for (int i = 0; i < processingHistogram.length; i++) {
            bucketCounts[i] = processingHistogram[i].sum();
            samples += bucketCounts[i];
        }

        return new Snapshot(
                checked,
                blockedMessages.sum(),
                handlerErrors.sum(),
                samples == 0 ? 0.0 : (double) totalNanos / samples / 1_000_000.0,
                maximumProcessingNanos.get() / 1_000_000.0,
                percentileMillis(bucketCounts, samples, 0.50),
                percentileMillis(bucketCounts, samples, 0.95),
                percentileMillis(bucketCounts, samples, 0.99)
        );
    }

    private double percentileMillis(long[] bucketCounts, long sampleCount, double percentile) {
        if (sampleCount == 0L) {
            return 0.0;
        }

        long target = Math.max(1L, (long) Math.ceil(sampleCount * percentile));
        long cumulative = 0L;
        for (int i = 0; i < bucketCounts.length; i++) {
            cumulative += bucketCounts[i];
            if (cumulative >= target) {
                // Последняя корзина открытая: показываем фактический максимум, а не нижнюю границу.
                return i == bucketCounts.length - 1
                        ? maximumProcessingNanos.get() / 1_000_000.0
                        : HISTOGRAM_UPPER_BOUNDS_NANOS[i] / 1_000_000.0;
            }
        }
        return maximumProcessingNanos.get() / 1_000_000.0;
    }

    private static int findBucket(long nanos) {
        for (int i = 0; i < HISTOGRAM_UPPER_BOUNDS_NANOS.length; i++) {
            if (nanos <= HISTOGRAM_UPPER_BOUNDS_NANOS[i]) {
                return i;
            }
        }
        return HISTOGRAM_UPPER_BOUNDS_NANOS.length - 1;
    }

    private static LongAdder[] createHistogram() {
        LongAdder[] buckets = new LongAdder[HISTOGRAM_UPPER_BOUNDS_NANOS.length];
        for (int i = 0; i < buckets.length; i++) {
            buckets[i] = new LongAdder();
        }
        return buckets;
    }

    public record Snapshot(
            long checkedMessages,
            long blockedMessages,
            long handlerErrors,
            double averageMillis,
            double maximumMillis,
            double p50Millis,
            double p95Millis,
            double p99Millis
    ) {
    }
}
