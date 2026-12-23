package com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

public final class ShortcutVerify {

    public static final boolean ENABLED = Boolean.getBoolean("fastchunkgen.verifyShortcuts");
    private static final Logger LOGGER = LoggerFactory.getLogger("FastChunkGen Verify");
    private static final int CHECK_EVERY = 4096;

    private final String name;
    private final AtomicInteger canaries;
    private final AtomicLong checked = new AtomicLong();
    private final AtomicLong mismatches = new AtomicLong();
    private volatile boolean broken;

    public static final ShortcutVerify FLUID = new ShortcutVerify("still fluid");
    public static final ShortcutVerify CLIMATE = new ShortcutVerify("flat climate");
    public static final ShortcutVerify COLUMN = new ShortcutVerify("column climate");
    public static final ShortcutVerify COLUMN_NOISE = new ShortcutVerify("column noise");
    public static final ShortcutVerify SKIPPED_CELLS = new ShortcutVerify("skipped cells");
    public static final ShortcutVerify PROBED_CELLS = new ShortcutVerify("probed cells");
    public static final ShortcutVerify SHAPES = new ShortcutVerify("static shapes");
    public static final ShortcutVerify SET_BLOCK = new ShortcutVerify("redundant setBlock");
    public static final ShortcutVerify FLAT_COLUMNS = new ShortcutVerify("flat cache columns");
    public static final ShortcutVerify SURFACE_FOLD = new ShortcutVerify("surface rule fold");
    public static final ShortcutVerify SURFACE_TAIL = new ShortcutVerify("deep surface rules", 256);
    public static final ShortcutVerify BLOCK_STATES = new ShortcutVerify("direct block states", 200);
    public static final ShortcutVerify BIOME_ZOOM = new ShortcutVerify("mixed cell biomes");

    public static final ShortcutVerify SPREAD = new ShortcutVerify("structure spread");
    public static final ShortcutVerify STEPS = new ShortcutVerify("structure steps");
    public static final ShortcutVerify JIGSAW = new ShortcutVerify("jigsaw repeats", 300);

    private ShortcutVerify(String name) {
        this(name, 0);
    }

    private ShortcutVerify(String name, int canaries) {
        this.name = name;
        this.canaries = new AtomicInteger(canaries);
    }

    public static int start() {
        return ThreadLocalRandom.current().nextInt(CHECK_EVERY);
    }

    public static boolean due() {
        return due(start());
    }

    public static boolean due(int count) {
        return ENABLED || (count & CHECK_EVERY - 1) == 0;
    }

    public boolean firstOrDue() {
        return this.canaries.get() > 0 && this.canaries.decrementAndGet() >= 0 || due();
    }

    public boolean check(boolean same, Object detail) {
        if (ENABLED) this.record(same, detail);
        else if (!same) this.broke(detail);
        return same;
    }

    public boolean check(Object result, Object expected, Object where) {
        final boolean same = result == expected;
        return this.check(same, same ? "" : where + ": " + result + " vs " + expected);
    }

    public boolean check(double result, double expected, int x, int y, int z) {
        final boolean same = Double.doubleToRawLongBits(result) == Double.doubleToRawLongBits(expected);
        return this.check(same, same ? "" : x + "," + y + "," + z + ": " + result + " vs " + expected);
    }

    public boolean broken() {
        return this.broken;
    }

    public void broke(Object detail) {
        if (!this.broken) {
            this.broken = true;
            LOGGER.error("[{}] switched off for the rest of this run, it differs from the original: {}", this.name, detail);
        }
    }

    private void record(boolean ok, Object detail) {
        final long n = this.checked.incrementAndGet();
        if (!ok && this.mismatches.incrementAndGet() <= 20) {
            LOGGER.error("[{}] MISMATCH {}", this.name, detail);
        }
        if ((n & (n - 1)) == 0 || (n & ((1 << 20) - 1)) == 0) {
            LOGGER.info("[{}] checked={} mismatches={}", this.name, n, this.mismatches.get());
        }
    }
}
