package com.misanthropy.fastchunkgen.base.common.util;

import java.util.Arrays;

public final class DensityScratch {
    private static final ThreadLocal<DensityScratch> FALLBACK = ThreadLocal.withInitial(DensityScratch::new);

    public Object[] splinePoints = new Object[8];
    public int splineDepth;
    private final double[][] arrays = new double[16][];
    private int depth;

    public static DensityScratch current() {
        return Thread.currentThread() instanceof C2MEForkJoinWorkerThreadFactory.C2MEForkJoinWorkerThread worker ? worker.densityScratch : FALLBACK.get();
    }

    public double[] borrow(int length) {
        double[] array = this.depth < this.arrays.length ? this.arrays[this.depth] : null;
        if (array != null && array.length == length) {
            Arrays.fill(array, 0.0);
        } else {
            array = new double[length];
            if (this.depth < this.arrays.length) this.arrays[this.depth] = array;
        }
        this.depth++;
        return array;
    }

    public void giveBack() {
        this.depth--;
    }
}
