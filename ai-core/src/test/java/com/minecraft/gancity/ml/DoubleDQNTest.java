package com.minecraft.gancity.ml;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ai.djl.ndarray.NDManager;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DoubleDQNTest {
    @Test
    void trainingChangesPolicyAndTargetSyncsOnConfiguredInterval(@TempDir Path directory) throws Exception {
        try (DoubleDQN model = new DoubleDQN(); NDManager manager = NDManager.newBaseManager()) {
            float[] state = new float[DoubleDQN.INPUT_SIZE];
            state[0] = 0.5f;
            float[] initialPolicy = model.predictQValues(manager, state).toFloatArray();
            float[] initialTarget = model.getTargetQValues(manager, state).toFloatArray();
            var experience = new PrioritizedReplayBuffer.Experience(state, 0, 5, state, true);

            assertTrue(model.trainBatch(List.of(experience))[0] > 0);
            float[] updatedPolicy = model.predictQValues(manager, state).toFloatArray();
            float[] unchangedTarget = model.getTargetQValues(manager, state).toFloatArray();
            assertFalse(Arrays.equals(initialPolicy, updatedPolicy), "optimizer step must update policy weights");
            assertArrayEquals(initialTarget, unchangedTarget, 0.0f,
                    "target parameters must not change before the synchronization interval");

            for (int i = 1; i < 100; i++) model.trainBatch(List.of(experience));
            assertEqualsPolicyAndTarget(model, manager, state);
            float learnedValue = model.predictQValues(manager, state).toFloatArray()[0];
            assertTrue(Math.abs(5.0f - learnedValue) < Math.abs(5.0f - initialPolicy[0]),
                    "repeated terminal transitions should move the selected Q-value toward their reward");

            float[] beforeSave = model.predictQValues(manager, state).toFloatArray();
            model.save(directory);
            try (DoubleDQN restored = new DoubleDQN(); NDManager restoredManager = NDManager.newBaseManager()) {
                restored.load(directory);
                assertArrayEquals(beforeSave, restored.predictQValues(restoredManager, state).toFloatArray(), 0.0f);
            }
        }
    }

    @Test
    void inferenceRemainsValidDuringConcurrentTraining() throws Exception {
        try (DoubleDQN model = new DoubleDQN()) {
            var executor = Executors.newFixedThreadPool(2);
            CountDownLatch start = new CountDownLatch(1);
            float[] state = new float[DoubleDQN.INPUT_SIZE];
            var experience = new PrioritizedReplayBuffer.Experience(state, 1, 1, state, true);
            try {
                var training = executor.submit(() -> {
                    start.await();
                    for (int i = 0; i < 20; i++) model.trainBatch(List.of(experience));
                    return true;
                });
                var inference = executor.submit(() -> {
                    try (NDManager manager = NDManager.newBaseManager()) {
                        start.await();
                        for (int i = 0; i < 50; i++) {
                            float[] values = model.predictQValues(manager, state).toFloatArray();
                            if (values.length != DoubleDQN.ACTION_COUNT) return false;
                            for (float value : values) if (!Float.isFinite(value)) return false;
                        }
                        return true;
                    }
                });
                start.countDown();
                assertTrue(training.get(60, TimeUnit.SECONDS));
                assertTrue(inference.get(60, TimeUnit.SECONDS));
            } finally {
                executor.shutdownNow();
            }
        }
    }

    private static void assertEqualsPolicyAndTarget(DoubleDQN model, NDManager manager, float[] state) {
        assertArrayEquals(
                model.predictQValues(manager, state).toFloatArray(),
                model.getTargetQValues(manager, state).toFloatArray(),
                0.0f);
    }
}
