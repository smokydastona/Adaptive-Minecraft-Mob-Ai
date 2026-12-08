package com.minecraft.gancity.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Random;

/** Bounded replay storage; experiences and sampled batches own their arrays. */
public final class ReplayMemory {
    public static final class Experience {
        private final float[] state;
        private final int action;
        private final float reward;
        private final float[] nextState;
        private final boolean done;

        private Experience(float[] state, int action, float reward, float[] nextState, boolean done) {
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

    private final Experience[] entries;
    private int size;
    private int next;

    public ReplayMemory(int capacity) {
        if (capacity <= 0) throw new IllegalArgumentException("capacity must be positive");
        entries = new Experience[capacity];
    }

    public synchronized void add(float[] state, int action, float reward, float[] nextState, boolean done) {
        entries[next] = new Experience(state, action, reward, nextState, done);
        next = (next + 1) % entries.length;
        if (size < entries.length) size++;
    }

    public synchronized int size() {
        return size;
    }

    /**
     * Uniformly samples without replacement. Returns an empty batch if fewer
     * than {@code batchSize} entries are available.
     */
    public synchronized List<Experience> sample(int batchSize, Random random) {
        if (batchSize <= 0) throw new IllegalArgumentException("batchSize must be positive");
        Objects.requireNonNull(random, "random");
        if (size < batchSize) return List.of();
        List<Experience> snapshot = new ArrayList<>(size);
        for (int i = 0; i < size; i++) snapshot.add(entries[i]);
        for (int i = 0; i < batchSize; i++) {
            Collections.swap(snapshot, i, i + random.nextInt(size - i));
        }
        return List.copyOf(snapshot.subList(0, batchSize));
    }
}
