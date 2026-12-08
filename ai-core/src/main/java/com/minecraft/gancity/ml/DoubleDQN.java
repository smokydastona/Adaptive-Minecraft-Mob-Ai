package com.minecraft.gancity.ml;

import ai.djl.Model;
import ai.djl.MalformedModelException;
import ai.djl.ndarray.NDArray;
import ai.djl.ndarray.NDList;
import ai.djl.ndarray.NDManager;
import ai.djl.ndarray.types.Shape;
import ai.djl.nn.Block;
import ai.djl.nn.SequentialBlock;
import ai.djl.nn.core.Linear;
import ai.djl.training.DefaultTrainingConfig;
import ai.djl.training.GradientCollector;
import ai.djl.training.ParameterStore;
import ai.djl.training.Trainer;
import ai.djl.training.loss.Loss;
import ai.djl.training.optimizer.Optimizer;
import ai.djl.training.tracker.Tracker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * Shared Double DQN model. Training updates only the selected action's target;
 * policy inference and target snapshots are isolated from optimizer updates.
 */
public final class DoubleDQN implements AutoCloseable {
    public static final int INPUT_SIZE = 22;
    public static final int ACTION_COUNT = 10;
    public static final List<String> ACTION_NAMES = List.of(
            "straight_charge",
            "circle_strafe",
            "kite_backward",
            "retreat",
            "ambush",
            "group_rush",
            "find_cover",
            "strafe_shoot",
            "leap_attack",
            "fake_retreat");

    private static final Logger LOGGER = LoggerFactory.getLogger(DoubleDQN.class);
    private static final int HIDDEN_SIZE = 64;
    private static final float LEARNING_RATE = 0.001f;
    private static final float DISCOUNT = 0.99f;
    private static final int TARGET_UPDATE_FREQUENCY = 100;

    private final Object initializationLock = new Object();
    private final ReentrantReadWriteLock modelLock = new ReentrantReadWriteLock();
    private Model policyNetwork;
    private Model targetNetwork;
    private Trainer trainer;
    private volatile boolean initialized;
    private volatile boolean closed;
    private int updateCounter;

    private void ensureInitialized() {
        if (initialized) return;
        synchronized (initializationLock) {
            if (closed) throw new IllegalStateException("DoubleDQN is closed");
            if (initialized) return;
            try {
                createNetworks();
                initialized = true;
            } catch (IOException | MalformedModelException e) {
                closeResources();
                throw new IllegalStateException("Failed to initialize DoubleDQN", e);
            } catch (RuntimeException e) {
                closeResources();
                throw e;
            }
        }
    }

    private void createNetworks() throws IOException, MalformedModelException {
        policyNetwork = Model.newInstance("policy-network");
        policyNetwork.setBlock(buildNetwork());
        targetNetwork = Model.newInstance("target-network");
        targetNetwork.setBlock(buildNetwork());

        DefaultTrainingConfig config = new DefaultTrainingConfig(Loss.l2Loss())
                .optOptimizer(Optimizer.adam()
                        .optLearningRateTracker(Tracker.fixed(LEARNING_RATE))
                        .build());
        trainer = policyNetwork.newTrainer(config);
        Shape inputShape = new Shape(1, INPUT_SIZE);
        trainer.initialize(inputShape);
        targetNetwork.getBlock().initialize(
                targetNetwork.getNDManager(), targetNetwork.getDataType(), inputShape);
        synchronizeTargetNetwork();
        LOGGER.info("Double DQN initialized: {} inputs, {} actions", INPUT_SIZE, ACTION_COUNT);
    }

    private Block buildNetwork() {
        return new SequentialBlock()
                .add(Linear.builder().setUnits(HIDDEN_SIZE).build())
                .add(ai.djl.nn.Activation::relu)
                .add(Linear.builder().setUnits(HIDDEN_SIZE).build())
                .add(ai.djl.nn.Activation::relu)
                .add(Linear.builder().setUnits(ACTION_COUNT).build());
    }

    public NDArray predictQValues(NDManager localManager, float[] state) {
        validateState(state, "state");
        ensureInitialized();
        modelLock.readLock().lock();
        try {
            ensureOpen();
            return forward(policyNetwork, localManager, state);
        } finally {
            modelLock.readLock().unlock();
        }
    }

    public NDArray getTargetQValues(NDManager localManager, float[] state) {
        validateState(state, "state");
        ensureInitialized();
        modelLock.readLock().lock();
        try {
            ensureOpen();
            return forward(targetNetwork, localManager, state);
        } finally {
            modelLock.readLock().unlock();
        }
    }

    private NDArray forward(Model model, NDManager manager, float[] state) {
        NDArray input = manager.create(state).reshape(1, INPUT_SIZE);
        return model.getBlock().forward(
                new ParameterStore(manager, false), new NDList(input), false).singletonOrThrow();
    }

    public int selectActionIndex(float[] state) {
        ensureInitialized();
        try (NDManager localManager = NDManager.newBaseManager()) {
            return (int) predictQValues(localManager, state).argMax().getLong();
        }
    }

    /**
     * Computes Double DQN targets and applies one Adam update to the policy
     * network. The target network synchronizes only after successful updates.
     */
    public float[] trainBatch(List<PrioritizedReplayBuffer.Experience> experiences) {
        float[] weights = new float[experiences == null ? 0 : experiences.size()];
        java.util.Arrays.fill(weights, 1.0f);
        return trainBatch(experiences, weights);
    }

    public float[] trainBatch(
            List<PrioritizedReplayBuffer.Experience> experiences,
            float[] importanceWeights
    ) {
        if (experiences == null) throw new IllegalArgumentException("experiences cannot be null");
        if (experiences.isEmpty()) return new float[0];
        if (importanceWeights == null || importanceWeights.length != experiences.size()) {
            throw new IllegalArgumentException("Importance weights must match the experience batch");
        }
        for (float weight : importanceWeights) {
            if (!Float.isFinite(weight) || weight <= 0 || weight > 1) {
                throw new IllegalArgumentException("Importance weights must be in (0, 1]");
            }
        }
        ensureInitialized();
        modelLock.writeLock().lock();
        try {
            ensureOpen();
            int batchSize = experiences.size();
            float[] currentStates = new float[batchSize * INPUT_SIZE];
            float[] nextStates = new float[batchSize * INPUT_SIZE];
            int[] actions = new int[batchSize];
            float[] rewards = new float[batchSize];
            boolean[] terminal = new boolean[batchSize];
            for (int i = 0; i < batchSize; i++) {
                PrioritizedReplayBuffer.Experience experience = experiences.get(i);
                validateExperience(experience, i);
                System.arraycopy(experience.state, 0, currentStates, i * INPUT_SIZE, INPUT_SIZE);
                System.arraycopy(experience.nextState, 0, nextStates, i * INPUT_SIZE, INPUT_SIZE);
                actions[i] = experience.action;
                rewards[i] = experience.reward;
                terminal[i] = experience.done;
            }

            try (NDManager localManager = NDManager.newBaseManager()) {
                NDArray currentQ = forwardBatch(policyNetwork, localManager, currentStates, batchSize);
                NDArray policyNextQ = forwardBatch(policyNetwork, localManager, nextStates, batchSize);
                NDArray targetNextQ = forwardBatch(targetNetwork, localManager, nextStates, batchSize);
                DoubleDqnMath.Targets targets = DoubleDqnMath.calculateTargets(
                        currentQ.toFloatArray(), policyNextQ.toFloatArray(), targetNextQ.toFloatArray(),
                        actions, rewards, terminal, ACTION_COUNT, DISCOUNT);

                NDArray stateBatch = localManager.create(currentStates).reshape(batchSize, INPUT_SIZE);
                NDArray targetBatch = localManager.create(targets.labels).reshape(batchSize, ACTION_COUNT);
                NDArray weightBatch = localManager.create(importanceWeights).reshape(batchSize, 1);
                try (GradientCollector collector = trainer.newGradientCollector()) {
                    NDArray prediction = trainer.forward(new NDList(stateBatch)).singletonOrThrow();
                    NDArray loss = trainer.getLoss()
                            .evaluate(new NDList(targetBatch), new NDList(prediction))
                            .mul(weightBatch)
                            .mean();
                    collector.backward(loss);
                }
                trainer.step();
                updateCounter++;
                if (updateCounter % TARGET_UPDATE_FREQUENCY == 0) {
                    synchronizeTargetNetwork();
                }
                return targets.tdErrors;
            }
        } catch (IOException | MalformedModelException e) {
            throw new IllegalStateException("Double DQN training or target synchronization failed", e);
        } finally {
            modelLock.writeLock().unlock();
        }
    }

    private NDArray forwardBatch(Model model, NDManager manager, float[] states, int batchSize) {
        NDArray input = manager.create(states).reshape(batchSize, INPUT_SIZE);
        return model.getBlock().forward(
                new ParameterStore(manager, false), new NDList(input), false).singletonOrThrow();
    }

    private void validateExperience(PrioritizedReplayBuffer.Experience experience, int index) {
        if (experience == null || experience.action < 0 || experience.action >= ACTION_COUNT ||
                !Float.isFinite(experience.reward)) {
            throw new IllegalArgumentException("Invalid replay experience at index " + index);
        }
        validateState(experience.state, "experience state at index " + index);
        validateState(experience.nextState, "experience next state at index " + index);
    }

    private static void validateState(float[] state, String name) {
        if (state == null || state.length != INPUT_SIZE) {
            throw new IllegalArgumentException(name + " must contain exactly " + INPUT_SIZE + " values");
        }
        for (float value : state) {
            if (!Float.isFinite(value)) throw new IllegalArgumentException(name + " contains a non-finite value");
        }
    }

    private void synchronizeTargetNetwork() throws IOException, MalformedModelException {
        Path snapshot = Files.createTempDirectory("mob-ai-target-");
        try {
            policyNetwork.save(snapshot, "policy-snapshot");
            targetNetwork.load(snapshot, "policy-snapshot");
        } finally {
            try (var paths = Files.walk(snapshot)) {
                paths.sorted((left, right) -> right.compareTo(left)).forEach(path -> {
                    try {
                        Files.deleteIfExists(path);
                    } catch (IOException e) {
                        throw new SnapshotCleanupException(e);
                    }
                });
            } catch (SnapshotCleanupException e) {
                throw e.ioException;
            }
        }
    }

    public void save(Path path) throws IOException {
        ensureInitialized();
        modelLock.readLock().lock();
        try {
            ensureOpen();
            policyNetwork.save(path, "policy");
            targetNetwork.save(path, "target");
        } finally {
            modelLock.readLock().unlock();
        }
    }

    public void load(Path path) throws IOException, MalformedModelException {
        ensureInitialized();
        modelLock.writeLock().lock();
        try {
            ensureOpen();
            policyNetwork.load(path, "policy");
            targetNetwork.load(path, "target");
        } finally {
            modelLock.writeLock().unlock();
        }
    }

    public int getUpdateCounter() {
        modelLock.readLock().lock();
        try {
            return updateCounter;
        } finally {
            modelLock.readLock().unlock();
        }
    }

    private void ensureOpen() {
        if (closed) throw new IllegalStateException("DoubleDQN is closed");
    }

    @Override
    public void close() {
        synchronized (initializationLock) {
            modelLock.writeLock().lock();
            try {
                if (closed) return;
                closed = true;
                closeResources();
            } finally {
                modelLock.writeLock().unlock();
            }
        }
    }

    private void closeResources() {
        if (trainer != null) trainer.close();
        if (policyNetwork != null) policyNetwork.close();
        if (targetNetwork != null) targetNetwork.close();
        trainer = null;
        policyNetwork = null;
        targetNetwork = null;
    }

    private static final class SnapshotCleanupException extends RuntimeException {
        private final IOException ioException;

        private SnapshotCleanupException(IOException cause) {
            super(cause);
            ioException = cause;
        }
    }
}
