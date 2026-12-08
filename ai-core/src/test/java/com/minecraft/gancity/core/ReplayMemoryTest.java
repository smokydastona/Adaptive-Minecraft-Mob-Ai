package com.minecraft.gancity.core;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class ReplayMemoryTest {
    @Test
    void samplesExactlyWithoutDuplicatesAtBoundarySizes() {
        for (int size : new int[]{0, 1, 2, 15, 31, 32, 33, 63, 64, 65, 127, 128}) {
            ReplayMemory memory = new ReplayMemory(128);
            for (int i = 0; i < size; i++) memory.add(new float[]{i}, i, 0, new float[]{i}, false);
            List<ReplayMemory.Experience> batch = memory.sample(32, new Random(7));
            assertEquals(size < 32 ? 0 : 32, batch.size(), "size " + size);
            assertEquals(batch.size(), batch.stream().map(ReplayMemory.Experience::action).distinct().count());
        }
    }

    @Test
    void seededSamplingIsRepeatableAndIncludesAllPositions() {
        ReplayMemory memory = new ReplayMemory(65);
        for (int i = 0; i < 65; i++) memory.add(new float[]{i}, i, 0, new float[]{i}, false);
        assertEquals(memory.sample(32, new Random(42)).stream().map(ReplayMemory.Experience::action).toList(),
                memory.sample(32, new Random(42)).stream().map(ReplayMemory.Experience::action).toList());
        var observed = new HashSet<Integer>();
        Random random = new Random(12);
        for (int i = 0; i < 100; i++) {
            memory.sample(32, random).forEach(exp -> observed.add(exp.action()));
        }
        assertEquals(65, observed.size());
    }

    @Test
    void sampledExperiencesSurviveEvictionAndArrayMutation() {
        ReplayMemory memory = new ReplayMemory(1);
        float[] state = {1};
        float[] nextState = {2};
        memory.add(state, 1, 3, nextState, true);
        var experience = memory.sample(1, new Random(1)).get(0);
        state[0] = 9;
        nextState[0] = 9;
        memory.add(new float[]{4}, 2, 0, new float[]{5}, false);
        float[] result = experience.state();
        result[0] = 8;
        assertArrayEquals(new float[]{1}, experience.state());
        assertArrayEquals(new float[]{2}, experience.nextState());
    }

    @Test
    void concurrentInsertionAndSamplingRemainBounded() throws Exception {
        ReplayMemory memory = new ReplayMemory(64);
        for (int i = 0; i < 64; i++) memory.add(new float[]{i}, i, 0, new float[]{i}, false);
        var executor = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            Future<?> writer = executor.submit(() -> {
                start.await();
                for (int i = 0; i < 5000; i++) memory.add(new float[]{i}, i, 0, new float[]{i}, false);
                return null;
            });
            Future<?> reader = executor.submit(() -> {
                start.await();
                Random random = new Random(1);
                for (int i = 0; i < 1000; i++) {
                    var batch = memory.sample(32, random);
                    assertEquals(32, batch.size());
                    for (var exp : batch) assertEquals((float) exp.action(), exp.state()[0]);
                }
                return null;
            });
            start.countDown();
            writer.get(10, TimeUnit.SECONDS);
            reader.get(10, TimeUnit.SECONDS);
            assertEquals(64, memory.size());
        } finally {
            executor.shutdownNow();
        }
    }
}
