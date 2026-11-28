package ru.legendmine.antipiar.storage;

import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Ограниченная multi-producer/single-consumer очередь.
 * В отличие от ArrayBlockingQueue, offer/poll не используют общий lock.
 */
final class BoundedMpscQueue<E> {

    private final ConcurrentLinkedQueue<E> queue = new ConcurrentLinkedQueue<>();
    private final AtomicInteger size = new AtomicInteger();
    private final int capacity;

    BoundedMpscQueue(int capacity) {
        if (capacity < 1) {
            throw new IllegalArgumentException("capacity must be positive");
        }
        this.capacity = capacity;
    }

    boolean offer(E element) {
        if (element == null) {
            throw new NullPointerException("element");
        }

        int currentSize = size.get();
        while (currentSize < capacity) {
            if (size.compareAndSet(currentSize, currentSize + 1)) {
                queue.offer(element);
                return true;
            }
            currentSize = size.get();
        }
        return false;
    }

    E poll() {
        E element = queue.poll();
        if (element != null) {
            size.decrementAndGet();
        }
        return element;
    }

    int size() {
        return size.get();
    }

    boolean isEmpty() {
        return size.get() == 0;
    }

    int clear() {
        int removed = 0;
        while (poll() != null) {
            removed++;
        }
        return removed;
    }
}
