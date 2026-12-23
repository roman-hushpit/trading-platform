package ua.rhushpit.trading.matching.internal.impl;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class KeyedSerialExecutorTest {

    private static final long TIMEOUT_SECONDS = 5;

    private KeyedSerialExecutor executor;

    @BeforeEach
    void setUp() {
        executor = new KeyedSerialExecutor();
    }

    @AfterEach
    void tearDown() {
        executor.shutdown();
    }

    @Test
    void shouldSerializeTasksForSameKeyAndCoalesceSubmissionsWhileRunning() throws InterruptedException {
        CountDownLatch firstTaskStarted = new CountDownLatch(1);
        CountDownLatch releaseFirstTask = new CountDownLatch(1);
        CountDownLatch followUpTaskStarted = new CountDownLatch(1);
        AtomicInteger invocationCount = new AtomicInteger();
        AtomicInteger activeTasks = new AtomicInteger();
        AtomicInteger maxConcurrentTasks = new AtomicInteger();

        Consumer<String> task = key -> {
            int invocation = invocationCount.incrementAndGet();
            int active = activeTasks.incrementAndGet();
            maxConcurrentTasks.accumulateAndGet(active, Math::max);
            try {
                if (invocation == 1) {
                    firstTaskStarted.countDown();
                    await(releaseFirstTask);
                } else if (invocation == 2) {
                    followUpTaskStarted.countDown();
                }
            } finally {
                activeTasks.decrementAndGet();
            }
        };

        executor.submit("AAPL", task);

        try {
            assertThat(firstTaskStarted.await(TIMEOUT_SECONDS, TimeUnit.SECONDS))
                    .isTrue();

            executor.submit("AAPL", task);
            executor.submit("AAPL", task);
            executor.submit("AAPL", task);

            assertThat(invocationCount).hasValue(1);
        } finally {
            releaseFirstTask.countDown();
        }

        assertThat(followUpTaskStarted.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
        assertThat(invocationCount).hasValue(2);
        assertThat(maxConcurrentTasks).hasValue(1);
    }

    @Test
    void shouldRunTasksForDifferentKeysConcurrently() throws InterruptedException {
        CountDownLatch bothTasksStarted = new CountDownLatch(2);
        CountDownLatch releaseTasks = new CountDownLatch(1);
        Set<String> executedKeys = ConcurrentHashMap.newKeySet();

        executor.submit("AAPL", key -> awaitTask(key, executedKeys, bothTasksStarted, releaseTasks));
        executor.submit("MSFT", key -> awaitTask(key, executedKeys, bothTasksStarted, releaseTasks));

        try {
            assertThat(bothTasksStarted.await(TIMEOUT_SECONDS, TimeUnit.SECONDS))
                    .isTrue();
        } finally {
            releaseTasks.countDown();
        }

        assertThat(executedKeys).containsExactlyInAnyOrder("AAPL", "MSFT");
    }

    private static void awaitTask(
            String key, Set<String> executedKeys, CountDownLatch started, CountDownLatch release) {
        executedKeys.add(key);
        started.countDown();
        await(release);
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                throw new AssertionError("Timed out waiting for task release");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AssertionError("Interrupted while waiting for task release", exception);
        }
    }
}
