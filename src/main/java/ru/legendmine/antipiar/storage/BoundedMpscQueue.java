package ru.legendmine.antipiar.storage;

import java.util.Objects;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Ограниченная multi-producer/single-consumer очередь.
 * Счётчик зарезервированных слотов отделён от фактической проверки queue.isEmpty(),
 * что исключает рассинхронизацию при вытеснении producer-потока между CAS и queue.offer().
 */
final class BoundedMpscQueue<E> {

    private final ConcurrentLinkedQueue<E> queue = new ConcurrentLinkedQueue<>();
    private final AtomicInteger reservedSlots = new AtomicInteger();
    private final int capacity;

    BoundedMpscQueue(int capacity) {
        if (capacity < 1) {
            throw new IllegalArgumentException("capacity must be positive");
        }
        this.capacity = capacity;
    }

    boolean offer(E element) {
        Objects.requireNonNull(element, "element");

        while (true) {
            int current = reservedSlots.get();
            if (current >= capacity) {
                return false;
            }
            if (reservedSlots.compareAndSet(current, current + 1)) {
                queue.offer(element);
                return true;
            }
        }
    }

    E poll() {
        E element = queue.poll();
        if (element != null) {
            reservedSlots.decrementAndGet();
        }
        return element;
    }

    int size() {
        return Math.max(0, reservedSlots.get());
    }

    boolean isEmpty() {
        return queue.isEmpty() && reservedSlots.get() <= 0;
    }

    int clear() {
        int removed = 0;
        while (poll() != null) {
            removed++;
        }
        return removed;
    }
}
