package com.minecraft.gancity.ml;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import ai.djl.ndarray.NDManager;
import java.io.IOException;
import java.io.ObjectOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.GZIPOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ModelPersistenceTest {
    @Test
    void acceptsLegacyMetadataOnlyReplayFile(@TempDir Path directory) throws IOException {
        ModelPersistence persistence = new ModelPersistence(directory);
        Path legacyReplayFile = directory.resolve("prioritized_replay.dat");
        try (ObjectOutputStream output = new ObjectOutputStream(
                new GZIPOutputStream(Files.newOutputStream(legacyReplayFile)))) {
            output.writeInt(7);
        }

        PrioritizedReplayBuffer replay = new PrioritizedReplayBuffer(8);
        persistence.loadReplayBuffer(replay);

        assertEquals(0, replay.size());
    }

    @Test
    void savesRestoresAndRecoversModelCheckpointAndReplayExperiences(@TempDir Path directory) throws IOException {
        Path persistencePath = directory.resolve("models");
        float[] state = new float[DoubleDQN.INPUT_SIZE];
        state[0] = 0.75f;
        PrioritizedReplayBuffer replay = new PrioritizedReplayBuffer(8);
        replay.add(state, 2, 1.5f, state, true);

        try (DoubleDQN model = new DoubleDQN();
             NDManager manager = NDManager.newBaseManager()) {
            float[] expected = model.predictQValues(manager, state).toFloatArray();
            ModelPersistence persistence = new ModelPersistence(persistencePath);
            persistence.saveAll(model, replay, null);
            persistence.saveAll(model, replay, null);
            try (var artifacts = Files.list(persistencePath.resolve("double_dqn"))) {
                Files.delete(artifacts.filter(path -> path.getFileName().toString().startsWith("policy-"))
                        .findFirst().orElseThrow());
            }

            PrioritizedReplayBuffer restoredReplay = new PrioritizedReplayBuffer(8);
            try (DoubleDQN restoredModel = new DoubleDQN();
                 NDManager restoredManager = NDManager.newBaseManager()) {
                new ModelPersistence(persistencePath).loadAll(restoredModel, restoredReplay, null);
                assertArrayEquals(expected, restoredModel.predictQValues(restoredManager, state).toFloatArray(), 0.0f);
            }
            assertEquals(1, restoredReplay.size());
            List<PrioritizedReplayBuffer.Experience> experiences = restoredReplay.snapshot();
            assertEquals(2, experiences.get(0).action());
            assertEquals(1.5f, experiences.get(0).reward(), 0.0f);
            assertArrayEquals(state, experiences.get(0).state(), 0.0f);
        }
    }
}
