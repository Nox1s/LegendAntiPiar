package ru.legendmine.antipiar.metrics;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PluginStatisticsTest {

    @Test
    void calculatesAverageAndApproximatePercentiles() {
        PluginStatistics statistics = new PluginStatistics();
        statistics.messageChecked();
        statistics.messageChecked();
        statistics.messageChecked();
        statistics.messageChecked();

        statistics.recordProcessingTime(30_000L);
        statistics.recordProcessingTime(60_000L);
        statistics.recordProcessingTime(500_000L);
        statistics.recordProcessingTime(2_000_000L);

        PluginStatistics.Snapshot snapshot = statistics.snapshot();
        assertEquals(4L, snapshot.checkedMessages());
        assertEquals(0.6475, snapshot.averageMillis(), 0.00001);
        assertEquals(2.0, snapshot.maximumMillis(), 0.00001);
        assertEquals(0.1, snapshot.p50Millis(), 0.00001);
        assertEquals(2.0, snapshot.p95Millis(), 0.00001);
        assertEquals(2.0, snapshot.p99Millis(), 0.00001);
    }
}
