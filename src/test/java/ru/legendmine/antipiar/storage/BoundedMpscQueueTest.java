package ru.legendmine.antipiar.storage;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BoundedMpscQueueTest {

    @Test
    void enforcesCapacityAndReleasesSlotsAfterPoll() {
        BoundedMpscQueue<String> queue = new BoundedMpscQueue<>(2);

        assertTrue(queue.offer("one"));
        assertTrue(queue.offer("two"));
        assertFalse(queue.offer("three"));
        assertEquals(2, queue.size());

        assertEquals("one", queue.poll());
        assertTrue(queue.offer("three"));
        assertEquals("two", queue.poll());
        assertEquals("three", queue.poll());
        assertTrue(queue.isEmpty());
    }

    @Test
    void clearReturnsNumberOfRemovedElements() {
        BoundedMpscQueue<Integer> queue = new BoundedMpscQueue<>(4);
        queue.offer(1);
        queue.offer(2);
        queue.offer(3);

        assertEquals(3, queue.clear());
        assertEquals(0, queue.size());
    }
}
