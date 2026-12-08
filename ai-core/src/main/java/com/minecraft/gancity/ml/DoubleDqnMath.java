package com.minecraft.gancity.ml;

import java.util.Objects;

final class DoubleDqnMath {
    private DoubleDqnMath() {}

    static Targets calculateTargets(
            float[] currentQValues,
            float[] policyNextQValues,
            float[] targetNextQValues,
            int[] actions,
            float[] rewards,
            boolean[] terminal,
            int actionCount,
            float discount
    ) {
        Objects.requireNonNull(currentQValues, "currentQValues");
        Objects.requireNonNull(policyNextQValues, "policyNextQValues");
        Objects.requireNonNull(targetNextQValues, "targetNextQValues");
        Objects.requireNonNull(actions, "actions");
        Objects.requireNonNull(rewards, "rewards");
        Objects.requireNonNull(terminal, "terminal");
        if (actionCount <= 0 || !Float.isFinite(discount) || discount < 0 || discount > 1) {
            throw new IllegalArgumentException("Invalid action count or discount");
        }
        int batchSize = actions.length;
        int valueCount = Math.multiplyExact(batchSize, actionCount);
        if (currentQValues.length != valueCount ||
                policyNextQValues.length != valueCount ||
                targetNextQValues.length != valueCount ||
                rewards.length != batchSize ||
                terminal.length != batchSize) {
            throw new IllegalArgumentException("Q-value and batch dimensions do not match");
        }
        requireFinite(currentQValues);
        requireFinite(policyNextQValues);
        requireFinite(targetNextQValues);

        float[] labels = currentQValues.clone();
        float[] tdErrors = new float[batchSize];
        for (int i = 0; i < batchSize; i++) {
            int action = actions[i];
            if (action < 0 || action >= actionCount || !Float.isFinite(rewards[i])) {
                throw new IllegalArgumentException("Invalid action or reward at batch index " + i);
            }
            int offset = i * actionCount;
            int bestNextAction = 0;
            for (int candidate = 1; candidate < actionCount; candidate++) {
                if (policyNextQValues[offset + candidate] > policyNextQValues[offset + bestNextAction]) {
                    bestNextAction = candidate;
                }
            }
            float target = rewards[i];
            if (!terminal[i]) {
                target += discount * targetNextQValues[offset + bestNextAction];
            }
            int chosen = offset + action;
            tdErrors[i] = Math.abs(target - currentQValues[chosen]);
            labels[chosen] = target;
        }
        return new Targets(labels, tdErrors);
    }

    private static void requireFinite(float[] values) {
        for (float value : values) {
            if (!Float.isFinite(value)) throw new IllegalArgumentException("Q-values must be finite");
        }
    }

    static final class Targets {
        final float[] labels;
        final float[] tdErrors;

        private Targets(float[] labels, float[] tdErrors) {
            this.labels = labels;
            this.tdErrors = tdErrors;
        }
    }
}
