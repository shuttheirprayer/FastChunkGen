package com.misanthropy.fastchunkgen.opts.math.common;

public final class Gradients {

    private static final double[] DIRECTIONS = {
            1, 1, 0, 0, -1, 1, 0, 0, 1, -1, 0, 0, -1, -1, 0, 0,
            1, 0, 1, 0, -1, 0, 1, 0, 1, 0, -1, 0, -1, 0, -1, 0,
            0, 1, 1, 0, 0, -1, 1, 0, 0, 1, -1, 0, 0, -1, -1, 0,
            1, 1, 0, 0, 0, -1, 1, 0, -1, 1, 0, 0, 0, -1, -1, 0,
    };

    private Gradients() {
    }

    public static double dot(int hash, double x, double y, double z) {
        final int i = (hash & 15) << 2;
        return DIRECTIONS[i] * x + DIRECTIONS[i | 1] * y + DIRECTIONS[i | 2] * z;
    }
}
