package com.minecraft.gancity.ml;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/** Bounded prioritized replay with immutable experience data and safe updates. */
public final class PrioritizedReplayBuffer {
    private static final float PRIORITY_EPSILON = 1.0e-6f;
    private static final float MAX_PRIORITY = 1.0e6f;

    private final Entry[] entries;
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
    private int size;
    private int next;
    private float alpha = 0.6f;
    private float beta = 0.4f;
    private final float betaIncrement = 0.001f;
    private float maxPriority = 1.0f;

    public PrioritizedReplayBuffer(int capacity) {
        if (capacity <= 0) throw new IllegalArgumentException("capacity must be positive");
        entries = new Entry[capacity];
    }

    public void add(float[] state, int action, float reward, float[] nextState, boolean done) {
        Experience experience = new Experience(state, action, reward, nextState, done);
        lock.writeLock().lock();
        try {
            entries[next] = new Entry(experience, maxPriority, next);
            next = (next + 1) % entries.length;
            size = Math.min(size + 1, entries.length);
        } finally {
            lock.writeLock().unlock();
        }
    }

    public SampledBatch sample(int batchSize) {
        if (batchSize <= 0) throw new IllegalArgumentException("batchSize must be positive");
        lock.writeLock().lock();
        try {
            int sampleCount = Math.min(batchSize, size);
            if (sampleCount == 0) return new SampledBatch(this, List.of(), List.of(), List.of());

            List<Entry> remaining = new ArrayList<>(size);
            for (Entry entry : entries) if (entry != null) remaining.add(entry);
            double totalPriority = remaining.stream().mapToDouble(this::scaledPriority).sum();
            if (!Double.isFinite(totalPriority) || totalPriority <= 0) {
                throw new IllegalStateException("Replay priorities are invalid");
            }

            beta = Math.min(1.0f, beta + betaIncrement);
            List<Experience> experiences = new ArrayList<>(sampleCount);
            List<Entry> sampledEntries = new ArrayList<>(sampleCount);
            List<Float> weights = new ArrayList<>(sampleCount);
            double maxWeight = 0;
            for (int i = 0; i < sampleCount; i++) {
                double draw = ThreadLocalRandom.current().nextDouble(totalPriority);
                double cumulative = 0;
                int selected = remaining.size() - 1;
                for (int j = 0; j < remaining.size(); j++) {
                    cumulative += scaledPriority(remaining.get(j));
                    if (draw < cumulative) {
                        selected = j;
                        break;
                    }
                }
                Entry entry = remaining.remove(selected);
                double probability = scaledPriority(entry) / totalPriority;
                double weight = Math.pow(size * probability, -beta);
                experiences.add(entry.experience);
                sampledEntries.add(entry);
                weights.add((float) weight);
                maxWeight = Math.max(maxWeight, weight);
                totalPriority -= scaledPriority(entry);
            }
            if (maxWeight > 0) {
                for (int i = 0; i < weights.size(); i++) {
                    weights.set(i, (float) (weights.get(i) / maxWeight));
                }
            }
            return new SampledBatch(this, experiences, weights, sampledEntries);
        } finally {
            lock.writeLock().unlock();
        }
    }

    public void updatePriorities(SampledBatch batch, float[] tdErrors) {
        if (batch == null || batch.owner != this) {
            throw new IllegalArgumentException("Sampled batch belongs to another replay buffer");
        }
        if (tdErrors == null || tdErrors.length != batch.entries.size()) {
            throw new IllegalArgumentException("TD error count does not match sampled batch");
        }
        lock.writeLock().lock();
        try {
            for (int i = 0; i < tdErrors.length; i++) {
                float error = tdErrors[i];
                if (!Float.isFinite(error)) throw new IllegalArgumentException("TD error must be finite");
                Entry entry = batch.entries.get(i);
                if (entries[entry.slot] != entry) continue;
                entry.priority = Math.min(MAX_PRIORITY, Math.abs(error) + PRIORITY_EPSILON);
                maxPriority = Math.max(maxPriority, entry.priority);
            }
        } finally {
            lock.writeLock().unlock();
        }
    }

    public int size() {
        lock.readLock().lock();
        try {
            return size;
        } finally {
            lock.readLock().unlock();
        }
    }

    public int capacity() {
        return entries.length;
    }

    public List<Experience> snapshot() {
        lock.readLock().lock();
        try {
            List<Experience> snapshot = new ArrayList<>(size);
            int first = Math.floorMod(next - size, entries.length);
            for (int i = 0; i < size; i++) {
                snapshot.add(entries[(first + i) % entries.length].experience);
            }
            return List.copyOf(snapshot);
        } finally {
            lock.readLock().unlock();
        }
    }

    public void restore(List<Experience> experiences) {
        if (experiences == null) throw new IllegalArgumentException("experiences cannot be null");
        lock.writeLock().lock();
        try {
            java.util.Arrays.fill(entries, null);
            size = 0;
            next = 0;
            maxPriority = 1.0f;
            int start = Math.max(0, experiences.size() - entries.length);
            for (int i = start; i < experiences.size(); i++) {
                Experience experience = experiences.get(i);
                entries[next] = new Entry(
                        new Experience(experience.state, experience.action, experience.reward,
                                experience.nextState, experience.done),
                        maxPriority,
                        next);
                next = (next + 1) % entries.length;
                size++;
            }
        } finally {
            lock.writeLock().unlock();
        }
    }

    public List<Experience> getTopExperiences(int count) {
        if (count < 0) throw new IllegalArgumentException("count cannot be negative");
        lock.readLock().lock();
        try {
            List<Experience> snapshot = new ArrayList<>(size);
            for (Entry entry : entries) if (entry != null) snapshot.add(entry.experience);
            snapshot.sort(Comparator.comparingDouble((Experience exp) -> exp.reward).reversed());
            return List.copyOf(snapshot.subList(0, Math.min(count, snapshot.size())));
        } finally {
            lock.readLock().unlock();
        }
    }

    private double scaledPriority(Entry entry) {
        return Math.pow(entry.priority, alpha);
    }

    public static final class Experience {
        final float[] state;
        final int action;
        final float reward;
        final float[] nextState;
        final boolean done;

        Experience(float[] state, int action, float reward, float[] nextState, boolean done) {
            if (state == null || nextState == null) throw new IllegalArgumentException("states cannot be null");
            this.state = state.clone();
            this.action = action;
            this.reward = reward;
            this.nextState = nextState.clone();
            this.done = done;
        }

        public float[] state() { return state.clone(); }
        public int action() { return action; }
        public float reward() { return reward; }
        public float[] nextState() { return nextState.clone(); }
        public boolean done() { return done; }
    }

    private static final class Entry {
        private final Experience experience;
        private final int slot;
        private float priority;

        private Entry(Experience experience, float priority, int slot) {
            this.experience = experience;
            this.priority = priority;
            this.slot = slot;
        }
    }

    public static final class SampledBatch {
        public final List<Experience> experiences;
        public final List<Float> weights;
        private final PrioritizedReplayBuffer owner;
        private final List<Entry> entries;

        private SampledBatch(
                PrioritizedReplayBuffer owner,
                List<Experience> experiences,
                List<Float> weights,
                List<Entry> entries
        ) {
            this.owner = owner;
            this.experiences = List.copyOf(experiences);
            this.weights = List.copyOf(weights);
            this.entries = List.copyOf(entries);
        }
    }
}
