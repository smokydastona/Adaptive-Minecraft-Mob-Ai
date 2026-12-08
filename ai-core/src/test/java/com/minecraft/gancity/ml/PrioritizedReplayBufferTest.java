package com.minecraft.gancity.ml;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PrioritizedReplayBufferTest {
    @Test
    void samplesWithoutReplacementAndKeepsExperienceArraysOwned() {
        PrioritizedReplayBuffer buffer = new PrioritizedReplayBuffer(3);
        float[] state = {1};
        buffer.add(state, 1, 0, new float[]{2}, false);
        buffer.add(new float[]{2}, 2, 0, new float[]{3}, false);
        buffer.add(new float[]{3}, 3, 0, new float[]{4}, false);
        state[0] = 9;

        PrioritizedReplayBuffer.SampledBatch batch = buffer.sample(3);
        assertEquals(3, batch.experiences.size());
        assertEquals(3, batch.experiences.stream().map(PrioritizedReplayBuffer.Experience::action).distinct().count());
        assertEquals(1, batch.experiences.stream()
                .filter(experience -> experience.action() == 1)
                .findFirst().orElseThrow().state()[0]);
        assertTrue(batch.weights.stream().allMatch(weight -> weight > 0 && weight <= 1));
    }

    @Test
    void capsCapacityAndIgnoresPriorityUpdatesAfterEviction() {
        PrioritizedReplayBuffer buffer = new PrioritizedReplayBuffer(1);
        buffer.add(new float[]{1}, 1, 0, new float[]{1}, false);
        PrioritizedReplayBuffer.SampledBatch oldBatch = buffer.sample(1);
        buffer.add(new float[]{2}, 2, 0, new float[]{2}, false);
        buffer.updatePriorities(oldBatch, new float[]{10});
        assertEquals(1, buffer.size());
        assertEquals(2, buffer.sample(1).experiences.get(0).action());
    }

    @Test
    void rejectsPriorityUpdatesFromAnotherBufferAndMismatchedErrors() {
        PrioritizedReplayBuffer first = new PrioritizedReplayBuffer(2);
        PrioritizedReplayBuffer second = new PrioritizedReplayBuffer(2);
        first.add(new float[]{1}, 1, 0, new float[]{1}, false);
        PrioritizedReplayBuffer.SampledBatch batch = first.sample(1);
        assertThrows(IllegalArgumentException.class, () -> second.updatePriorities(batch, new float[]{1}));
        assertThrows(IllegalArgumentException.class, () -> first.updatePriorities(batch, new float[0]));
    }

    @Test
    void snapshotAndRestorePreserveNewestExperiencesWithinCapacity() {
        PrioritizedReplayBuffer source = new PrioritizedReplayBuffer(3);
        source.add(new float[]{1}, 1, 1, new float[]{2}, false);
        source.add(new float[]{2}, 2, 2, new float[]{3}, false);
        source.add(new float[]{3}, 3, 3, new float[]{4}, true);

        PrioritizedReplayBuffer restored = new PrioritizedReplayBuffer(2);
        restored.restore(source.snapshot());

        assertEquals(2, restored.size());
        assertEquals(2, restored.getTopExperiences(2).size());
        assertEquals(3, restored.getTopExperiences(2).get(0).action());
    }
}
