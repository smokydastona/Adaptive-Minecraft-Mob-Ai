package com.minecraft.gancity.ml;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class DoubleDqnMathTest {
    @Test
    void selectsNextActionWithPolicyAndEvaluatesItWithTarget() {
        DoubleDqnMath.Targets result = DoubleDqnMath.calculateTargets(
                new float[]{1, 2},
                new float[]{0, 9},
                new float[]{100, 4},
                new int[]{0},
                new float[]{1},
                new boolean[]{false},
                2,
                0.5f);

        assertArrayEquals(new float[]{3, 2}, result.labels, 0.0001f);
        assertArrayEquals(new float[]{2}, result.tdErrors, 0.0001f);
    }

    @Test
    void terminalTransitionsDoNotBootstrapFromNextState() {
        DoubleDqnMath.Targets result = DoubleDqnMath.calculateTargets(
                new float[]{0, 0},
                new float[]{1, 9},
                new float[]{100, 200},
                new int[]{1},
                new float[]{-3},
                new boolean[]{true},
                2,
                0.99f);

        assertArrayEquals(new float[]{0, -3}, result.labels, 0.0001f);
        assertArrayEquals(new float[]{3}, result.tdErrors, 0.0001f);
    }

    @Test
    void rejectsMismatchedBatchesAndInvalidActions() {
        assertThrows(IllegalArgumentException.class, () -> DoubleDqnMath.calculateTargets(
                new float[]{0}, new float[]{0}, new float[]{0}, new int[]{0, 1},
                new float[]{0, 0}, new boolean[]{false, false}, 1, 0.9f));
        assertThrows(IllegalArgumentException.class, () -> DoubleDqnMath.calculateTargets(
                new float[]{0, 0}, new float[]{0, 0}, new float[]{0, 0}, new int[]{2},
                new float[]{0}, new boolean[]{false}, 2, 0.9f));
    }
}
