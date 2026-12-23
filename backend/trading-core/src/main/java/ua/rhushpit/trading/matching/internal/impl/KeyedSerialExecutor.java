package ua.rhushpit.trading.matching.internal.impl;

import jakarta.annotation.PreDestroy;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;
import org.springframework.stereotype.Component;

@Component
public class KeyedSerialExecutor {

    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final ConcurrentHashMap<String, ReentrantLock> locks = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, AtomicBoolean> dirtyFlags = new ConcurrentHashMap<>();

    /**
     * Schedules work for the given key. Guarantees that at most one worker runs for a given key
     * at a time, while coalescing burst notifications into a follow-up pass.
     */
    public void submit(String key, Consumer<String> task) {
        AtomicBoolean dirty = dirtyFlags.computeIfAbsent(key, _ -> new AtomicBoolean(false));
        if (!dirty.compareAndSet(false, true)) {
            return;
        }

        executor.submit(() -> runDraining(key, dirty, task));
    }

    private void runDraining(String key, AtomicBoolean dirty, Consumer<String> task) {
        ReentrantLock lock = locks.computeIfAbsent(key, _ -> new ReentrantLock());
        lock.lock();
        try {
            while (dirty.getAndSet(false)) {
                task.accept(key);
            }
        } finally {
            lock.unlock();
        }
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdown();
    }
}
