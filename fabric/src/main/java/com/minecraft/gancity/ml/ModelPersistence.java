package com.minecraft.gancity.ml;

import ai.djl.MalformedModelException;
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** Persists neural-network checkpoints, replay experiences, and tactic statistics. */
public class ModelPersistence {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String MODEL_DIR = "models/ai_enhanced";
    private static final String CHECKPOINT_DIR = "double_dqn";
    private static final String REPLAY_BUFFER_FILE = "prioritized_replay.dat";
    private static final String KNOWLEDGE_BASE_FILE = "tactic_knowledge.dat";
    private static final String METADATA_FILE = "model_metadata.properties";
    private static final int REPLAY_MAGIC = 0x414D4152;
    private static final int REPLAY_VERSION = 1;
    private static final int MAX_PERSISTED_REPLAY_CAPACITY = 100_000;
    private static final int MAX_BACKUPS = 5;
    private static final long AUTO_SAVE_INTERVAL = 600_000L;

    private final Path modelDirectory;
    private final Path backupDirectory;
    private long lastSaveTime;

    public ModelPersistence() {
        this(detectModelPath());
    }

    public ModelPersistence(Path modelDirectory) {
        this.modelDirectory = modelDirectory.toAbsolutePath().normalize();
        this.backupDirectory = this.modelDirectory.resolve("backups");
        try {
            Files.createDirectories(this.backupDirectory);
            LOGGER.info("Model persistence initialized at: {}", this.modelDirectory);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to create model directories", e);
        }
    }

    private static Path detectModelPath() {
        String userHome = System.getProperty("user.home");
        Path[] possiblePaths = {
                Path.of(userHome, ".minecraft", MODEL_DIR),
                Path.of(userHome, ".modrinth", "profiles", "default", MODEL_DIR),
                Path.of(userHome, ".local", "share", "PrismLauncher", "instances", MODEL_DIR),
                Path.of(userHome, ".multimc", "instances", MODEL_DIR),
                Path.of(userHome, "curseforge", "minecraft", "Instances", MODEL_DIR),
                Path.of(userHome, "ATLauncher", "instances", MODEL_DIR),
                Path.of(MODEL_DIR)
        };
        for (Path path : possiblePaths) {
            if (Files.exists(path)) {
                LOGGER.info("Found existing model directory: {}", path);
                return path;
            }
        }
        LOGGER.info("Using default model directory: {}", possiblePaths[0]);
        return possiblePaths[0];
    }

    public Path getModelPath() {
        return modelDirectory;
    }

    public Path getModelDirectory() {
        return modelDirectory;
    }

    public void saveDoubleDQN(DoubleDQN dqn) {
        if (dqn == null) return;
        Path checkpoint = modelDirectory.resolve(CHECKPOINT_DIR);
        Path staging = modelDirectory.resolve(CHECKPOINT_DIR + ".staging");
        Path previous = modelDirectory.resolve(CHECKPOINT_DIR + ".previous");
        try {
            deleteTree(staging);
            Files.createDirectories(staging);
            dqn.save(staging);
            if (!hasModelArtifacts(staging, "policy") || !hasModelArtifacts(staging, "target")) {
                throw new IOException("DJL did not produce both policy and target checkpoint artifacts");
            }
            writeCheckpointMetadata(staging);
            createBackup();
            deleteTree(previous);
            if (Files.exists(checkpoint)) move(checkpoint, previous);
            try {
                move(staging, checkpoint);
            } catch (IOException e) {
                if (!Files.exists(checkpoint) && Files.exists(previous)) move(previous, checkpoint);
                throw e;
            }
            deleteTree(previous);
            updateMetadata("double_dqn", System.currentTimeMillis());
            LOGGER.info("Saved DoubleDQN checkpoint to {}", checkpoint);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to save DoubleDQN checkpoint", e);
        } finally {
            try {
                deleteTree(staging);
            } catch (IOException e) {
                LOGGER.warn("Failed to remove staged model checkpoint {}", staging, e);
            }
        }
    }

    public void loadDoubleDQN(DoubleDQN dqn) {
        if (dqn == null) return;
        Path checkpoint = modelDirectory.resolve(CHECKPOINT_DIR);
        if (!Files.exists(checkpoint)) {
            LOGGER.info("No saved DoubleDQN checkpoint found, starting fresh");
            return;
        }
        try {
            dqn.load(checkpoint);
            LOGGER.info("Loaded DoubleDQN checkpoint from {}", checkpoint);
        } catch (IOException | MalformedModelException currentError) {
            LOGGER.error("Current DoubleDQN checkpoint is invalid; trying backups", currentError);
            for (Path backup : listBackups()) {
                Path backupCheckpoint = backup.resolve(CHECKPOINT_DIR);
                if (!Files.isDirectory(backupCheckpoint)) continue;
                try {
                    dqn.load(backupCheckpoint);
                    LOGGER.warn("Recovered DoubleDQN checkpoint from {}", backupCheckpoint);
                    return;
                } catch (IOException | MalformedModelException backupError) {
                    LOGGER.warn("Skipping invalid model backup {}", backupCheckpoint, backupError);
                }
            }
            throw new IllegalStateException("No valid DoubleDQN checkpoint or backup could be loaded", currentError);
        }
    }

    public void saveReplayBuffer(PrioritizedReplayBuffer buffer) {
        if (buffer == null) return;
        Path destination = modelDirectory.resolve(REPLAY_BUFFER_FILE);
        Path staging = destination.resolveSibling(destination.getFileName() + ".tmp");
        List<PrioritizedReplayBuffer.Experience> experiences = buffer.snapshot();
        try {
            Files.createDirectories(modelDirectory);
            try (DataOutputStream output = new DataOutputStream(new BufferedOutputStream(
                    new GZIPOutputStream(Files.newOutputStream(staging))))) {
                output.writeInt(REPLAY_MAGIC);
                output.writeInt(REPLAY_VERSION);
                output.writeInt(buffer.capacity());
                output.writeInt(experiences.size());
                for (PrioritizedReplayBuffer.Experience experience : experiences) {
                    float[] state = experience.state();
                    float[] nextState = experience.nextState();
                    output.writeInt(state.length);
                    for (float value : state) output.writeFloat(value);
                    output.writeInt(experience.action());
                    output.writeFloat(experience.reward());
                    output.writeInt(nextState.length);
                    for (float value : nextState) output.writeFloat(value);
                    output.writeBoolean(experience.done());
                }
            }
            move(staging, destination);
            updateMetadata("replay_buffer", System.currentTimeMillis());
            LOGGER.info("Saved {} replay experiences", experiences.size());
        } catch (IOException e) {
            throw new IllegalStateException("Failed to save replay buffer", e);
        } finally {
            try {
                Files.deleteIfExists(staging);
            } catch (IOException e) {
                LOGGER.warn("Failed to remove staged replay file {}", staging, e);
            }
        }
    }

    public void loadReplayBuffer(PrioritizedReplayBuffer buffer) {
        if (buffer == null) return;
        Path path = modelDirectory.resolve(REPLAY_BUFFER_FILE);
        if (!Files.exists(path)) {
            restoreReplayBufferFromBackup(buffer);
            return;
        }
        try {
            buffer.restore(readReplayBuffer(path));
            LOGGER.info("Loaded {} replay experiences", buffer.size());
        } catch (IOException | RuntimeException currentError) {
            LOGGER.error("Current replay buffer is invalid; trying backups", currentError);
            if (!restoreReplayBufferFromBackup(buffer)) {
                if (isLegacyReplayMetadata(path)) {
                    LOGGER.warn("Legacy replay file contains only a count; starting with an empty replay buffer");
                    return;
                }
                throw new IllegalStateException("No valid replay buffer or backup could be loaded", currentError);
            }
        }
    }

    private boolean restoreReplayBufferFromBackup(PrioritizedReplayBuffer buffer) {
        for (Path backup : listBackups()) {
            Path backupReplay = backup.resolve(REPLAY_BUFFER_FILE);
            if (!Files.isRegularFile(backupReplay)) continue;
            try {
                buffer.restore(readReplayBuffer(backupReplay));
                LOGGER.warn("Recovered replay buffer from {}", backupReplay);
                return true;
            } catch (IOException | RuntimeException backupError) {
                LOGGER.warn("Skipping invalid replay backup {}", backupReplay, backupError);
            }
        }
        return false;
    }

    private static boolean isLegacyReplayMetadata(Path path) {
        try (ObjectInputStream input = new ObjectInputStream(new GZIPInputStream(Files.newInputStream(path)))) {
            int count = input.readInt();
            return count >= 0 && count <= 1_000_000 && input.read() == -1;
        } catch (IOException e) {
            return false;
        }
    }

    private static List<PrioritizedReplayBuffer.Experience> readReplayBuffer(Path path) throws IOException {
        try (DataInputStream input = new DataInputStream(new BufferedInputStream(
                new GZIPInputStream(Files.newInputStream(path))))) {
            if (input.readInt() != REPLAY_MAGIC || input.readInt() != REPLAY_VERSION) {
                throw new IOException("Unsupported replay buffer format");
            }
            int savedCapacity = input.readInt();
            if (savedCapacity <= 0 || savedCapacity > MAX_PERSISTED_REPLAY_CAPACITY) {
                throw new IOException("Invalid replay buffer capacity");
            }
            int count = input.readInt();
            if (count < 0 || count > savedCapacity) throw new IOException("Invalid replay experience count");
            List<PrioritizedReplayBuffer.Experience> experiences = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                float[] state = readState(input);
                int action = input.readInt();
                float reward = input.readFloat();
                float[] nextState = readState(input);
                boolean done = input.readBoolean();
                if (state.length != DoubleDQN.INPUT_SIZE || nextState.length != DoubleDQN.INPUT_SIZE ||
                        action < 0 || action >= DoubleDQN.ACTION_COUNT || !Float.isFinite(reward)) {
                    throw new IOException("Invalid replay experience at index " + i);
                }
                experiences.add(new PrioritizedReplayBuffer.Experience(state, action, reward, nextState, done));
            }
            if (input.read() != -1) throw new IOException("Replay file contains trailing data");
            return experiences;
        }
    }

    private static float[] readState(DataInputStream input) throws IOException {
        int length = input.readInt();
        if (length != DoubleDQN.INPUT_SIZE) throw new IOException("Invalid state vector length");
        float[] state = new float[length];
        for (int i = 0; i < length; i++) {
            state[i] = input.readFloat();
            if (!Float.isFinite(state[i])) throw new IOException("State vector contains a non-finite value");
        }
        return state;
    }

    public void saveKnowledgeBase(TacticKnowledgeBase kb) {
        if (kb == null) return;
        Path path = modelDirectory.resolve(KNOWLEDGE_BASE_FILE);
        try {
            Files.createDirectories(modelDirectory);
            try (ObjectOutputStream output = createOutputStream(path)) {
                Map<String, Object> stats = kb.getStats();
                output.writeObject(stats);
                LOGGER.info("Saved knowledge base with {} tactics", stats.get("total_tactics"));
            }
            updateMetadata("knowledge_base", System.currentTimeMillis());
        } catch (IOException e) {
            throw new IllegalStateException("Failed to save tactic knowledge base", e);
        }
    }

    public boolean shouldAutoSave() {
        return System.currentTimeMillis() - lastSaveTime >= AUTO_SAVE_INTERVAL;
    }

    public void saveAll(DoubleDQN dqn, PrioritizedReplayBuffer buffer, TacticKnowledgeBase kb) {
        LOGGER.info("Starting full model save");
        saveDoubleDQN(dqn);
        saveReplayBuffer(buffer);
        saveKnowledgeBase(kb);
        lastSaveTime = System.currentTimeMillis();
        LOGGER.info("Model save completed");
    }

    public void loadAll(DoubleDQN dqn, PrioritizedReplayBuffer buffer, TacticKnowledgeBase kb) {
        LOGGER.info("Loading saved models");
        loadDoubleDQN(dqn);
        loadReplayBuffer(buffer);
        LOGGER.info("Model load completed");
    }

    public void restoreFromBackup() {
        Path current = modelDirectory.resolve(CHECKPOINT_DIR);
        Path staging = modelDirectory.resolve(CHECKPOINT_DIR + ".restore");
        Path previous = modelDirectory.resolve(CHECKPOINT_DIR + ".previous");
        for (Path backup : listBackups()) {
            Path backupCheckpoint = backup.resolve(CHECKPOINT_DIR);
            if (!Files.isDirectory(backupCheckpoint)) continue;
            try {
                deleteTree(staging);
                copyTree(backupCheckpoint, staging);
                deleteTree(previous);
                if (Files.exists(current)) move(current, previous);
                move(staging, current);
                deleteTree(previous);
                LOGGER.info("Restored model checkpoint from {}", backupCheckpoint);
                return;
            } catch (IOException e) {
                if (!Files.exists(current) && Files.exists(previous)) {
                    try {
                        move(previous, current);
                    } catch (IOException restoreError) {
                        e.addSuppressed(restoreError);
                    }
                }
                LOGGER.warn("Failed to restore model checkpoint from {}", backupCheckpoint, e);
            }
        }
        LOGGER.warn("No valid model checkpoint backups were found");
    }

    private void createBackup() throws IOException {
        Path checkpoint = modelDirectory.resolve(CHECKPOINT_DIR);
        if (!Files.isDirectory(checkpoint)) return;
        Files.createDirectories(backupDirectory);
        Path backup = Files.createTempDirectory(
                backupDirectory, "backup_" + System.currentTimeMillis() + "_");
        copyTree(checkpoint, backup.resolve(CHECKPOINT_DIR));
        for (String file : List.of(REPLAY_BUFFER_FILE, KNOWLEDGE_BASE_FILE, METADATA_FILE)) {
            Path source = modelDirectory.resolve(file);
            if (Files.isRegularFile(source)) Files.copy(source, backup.resolve(file));
        }
        cleanupOldBackups();
    }

    private List<Path> listBackups() {
        try (var paths = Files.list(backupDirectory)) {
            return paths.filter(Files::isDirectory)
                    .filter(path -> path.getFileName().toString().startsWith("backup_"))
                    .sorted(Comparator.comparingLong(ModelPersistence::lastModified).reversed())
                    .toList();
        } catch (IOException e) {
            LOGGER.warn("Failed to list model backups", e);
            return List.of();
        }
    }

    private void cleanupOldBackups() throws IOException {
        List<Path> backups = listBackups();
        for (int i = MAX_BACKUPS; i < backups.size(); i++) deleteTree(backups.get(i));
    }

    private static long lastModified(Path path) {
        try {
            return Files.getLastModifiedTime(path).toMillis();
        } catch (IOException e) {
            return Long.MIN_VALUE;
        }
    }

    private void updateMetadata(String component, long timestamp) throws IOException {
        Path metadata = modelDirectory.resolve(METADATA_FILE);
        Properties properties = new Properties();
        if (Files.exists(metadata)) {
            try (InputStream input = Files.newInputStream(metadata)) {
                properties.load(input);
            }
        }
        properties.setProperty(component + ".last_save", Long.toString(timestamp));
        properties.setProperty("version", "1.1");
        Path staging = metadata.resolveSibling(metadata.getFileName() + ".tmp");
        try (OutputStream output = Files.newOutputStream(staging)) {
            properties.store(output, "Adaptive Mob AI model metadata");
        }
        move(staging, metadata);
    }

    private static void writeCheckpointMetadata(Path checkpoint) throws IOException {
        Properties properties = new Properties();
        properties.setProperty("format_version", "1");
        properties.setProperty("saved_at", Long.toString(System.currentTimeMillis()));
        try (OutputStream output = Files.newOutputStream(checkpoint.resolve("checkpoint.properties"))) {
            properties.store(output, "Adaptive Mob AI Double DQN checkpoint");
        }
    }

    private static boolean hasModelArtifacts(Path directory, String prefix) throws IOException {
        try (var paths = Files.list(directory)) {
            return paths.anyMatch(path -> Files.isRegularFile(path) &&
                    path.getFileName().toString().startsWith(prefix + "-"));
        }
    }

    private static ObjectOutputStream createOutputStream(Path path) throws IOException {
        return new ObjectOutputStream(new GZIPOutputStream(Files.newOutputStream(path)));
    }

    private static void copyTree(Path source, Path destination) throws IOException {
        try (var paths = Files.walk(source)) {
            for (Path path : paths.toList()) {
                Path target = destination.resolve(source.relativize(path));
                if (Files.isDirectory(path)) Files.createDirectories(target);
                else Files.copy(path, target, StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    private static void move(Path source, Path destination) throws IOException {
        try {
            Files.move(source, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(source, destination, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void deleteTree(Path path) throws IOException {
        if (!Files.exists(path)) return;
        try (var paths = Files.walk(path)) {
            for (Path item : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(item);
        }
    }
}
