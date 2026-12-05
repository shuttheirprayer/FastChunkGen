package com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common;

import com.misanthropy.fastchunkgen.base.common.compat.ModCompat;
import com.misanthropy.fastchunkgen.base.common.util.Log;
import com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.surface_fold.ISurfaceContext;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.SurfaceRules;
import net.minecraft.world.level.levelgen.WorldGenerationContext;
import net.minecraft.world.level.levelgen.placement.CaveSurface;

import java.util.List;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.function.Predicate;

public final class SurfaceFold {

    private static final int MAX_DEPTH = 48;
    private static final int CANARY_CALLS = 64;
    private static final int CHECK_EVERY = 4096;
    private static final int FLOOR = 1;
    private static final int CEILING = 2;
    private static final int PRELIMINARY = 4;
    private static final int MASKS = 8;
    private static final int BIOME_SLOTS = 8;
    private static final Dead NONE = new Dead(Long.MIN_VALUE, Long.MAX_VALUE);
    private static final Dead ALL = new Dead(Long.MAX_VALUE, Long.MIN_VALUE);
    private static final boolean BIOME_GATES = !ModCompat.isModernFixFeatureEnabled("mixin.perf.optimize_surface_rules");
    private static volatile boolean off;

    private record Dead(long below, long from) {

        Dead union(Dead other) {
            return new Dead(Math.max(this.below, other.below), Math.min(this.from, other.from));
        }

        Dead intersect(Dead other) {
            return new Dead(Math.min(this.below, other.below), Math.max(this.from, other.from));
        }

        boolean trivial() {
            return this.below == Long.MIN_VALUE && this.from == Long.MAX_VALUE;
        }
    }

    private static final class Depths {
        final IntArrayList floor = new IntArrayList();
        final IntArrayList ceiling = new IntArrayList();
        boolean tooDeep;
    }

    private SurfaceFold() {
    }

    public static Plan planFor(List<SurfaceRules.RuleSource> sources, SurfaceRules.Context context, Plan known) {
        if (off || sources.size() < 2) return null;
        try {
            final WorldGenerationContext generation = ((ISurfaceContext) (Object) context).fcg$getGenerationContext();
            if (generation == null) return null;
            final int minY = generation.getMinGenY();
            final int height = generation.getGenDepth();
            if (known != null && known.minY == minY && known.height == height) return known;
            final int size = sources.size();
            final long[] below = new long[size];
            final long[] from = new long[size];
            final int[] deadMasks = new int[size];
            boolean skippable = false;
            final Depths depths = new Depths();
            for (SurfaceRules.RuleSource source : sources) collect(source, depths, 0);
            for (int i = 0; i < size; i++) {
                final Dead dead = dead(sources.get(i), generation, 0);
                below[i] = dead.below;
                from[i] = dead.from;
                skippable |= !dead.trivial();
                if (!depths.tooDeep) {
                    for (int mask = 1; mask < MASKS; mask++) {
                        if (deadUnder(sources.get(i), mask, 0)) deadMasks[i] |= 1 << mask;
                    }
                }
                skippable |= deadMasks[i] != 0;
            }
            return new Plan(minY, height, skippable, below, from, deadMasks, depths.floor.toIntArray(), depths.ceiling.toIntArray(), biomeTests(sources));
        } catch (RuntimeException | LinkageError e) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private static Predicate<ResourceKey<Biome>>[] biomeTests(List<SurfaceRules.RuleSource> sources) {
        if (!BIOME_GATES) return null;
        final Predicate<ResourceKey<Biome>>[] tests = new Predicate[sources.size()];
        int gated = 0;
        for (int i = 0; i < tests.length; i++) {
            final SurfaceRules.RuleSource source = sources.get(i);
            if (source.getClass() != SurfaceRules.TestRuleSource.class) continue;
            final SurfaceRules.ConditionSource condition = ((SurfaceRules.TestRuleSource) source).ifTrue();
            if (condition.getClass() != SurfaceRules.BiomeConditionSource.class) continue;
            tests[i] = ((SurfaceRules.BiomeConditionSource) condition).biomeNameTest;
            gated++;
        }
        return gated >= 2 ? tests : null;
    }

    private static void collect(SurfaceRules.RuleSource source, Depths depths, int depth) {
        if (depth > MAX_DEPTH) {
            depths.tooDeep = true;
            return;
        }
        final Class<?> type = source.getClass();
        if (type == SurfaceRules.TestRuleSource.class) {
            final SurfaceRules.TestRuleSource test = (SurfaceRules.TestRuleSource) source;
            if (test.ifTrue().getClass() == SurfaceRules.StoneDepthCheck.class) {
                final SurfaceRules.StoneDepthCheck check = (SurfaceRules.StoneDepthCheck) test.ifTrue();
                final IntArrayList into = check.surfaceType() == CaveSurface.CEILING ? depths.ceiling : depths.floor;
                into.add(check.offset());
                into.add(check.addSurfaceDepth() ? 1 : 0);
                into.add(check.secondaryDepthRange());
            }
            collect(test.thenRun(), depths, depth + 1);
        } else if (type == SurfaceRules.SequenceRuleSource.class) {
            for (SurfaceRules.RuleSource element : ((SurfaceRules.SequenceRuleSource) source).sequence()) collect(element, depths, depth + 1);
        }
    }

    private static boolean deadUnder(SurfaceRules.RuleSource source, int mask, int depth) {
        if (depth > MAX_DEPTH) return false;
        final Class<?> type = source.getClass();
        if (type == SurfaceRules.TestRuleSource.class) {
            final SurfaceRules.TestRuleSource test = (SurfaceRules.TestRuleSource) source;
            return falseUnder(test.ifTrue(), mask) || deadUnder(test.thenRun(), mask, depth + 1);
        }
        if (type == SurfaceRules.SequenceRuleSource.class) {
            for (SurfaceRules.RuleSource element : ((SurfaceRules.SequenceRuleSource) source).sequence()) {
                if (!deadUnder(element, mask, depth + 1)) return false;
            }
            return true;
        }
        return false;
    }

    private static boolean falseUnder(SurfaceRules.ConditionSource condition, int mask) {
        if (condition == SurfaceRules.abovePreliminarySurface()) return (mask & PRELIMINARY) != 0;
        if (condition.getClass() == SurfaceRules.StoneDepthCheck.class) {
            final boolean ceiling = ((SurfaceRules.StoneDepthCheck) condition).surfaceType() == CaveSurface.CEILING;
            return (mask & (ceiling ? CEILING : FLOOR)) != 0;
        }
        return false;
    }

    private static Dead dead(SurfaceRules.RuleSource source, WorldGenerationContext generation, int depth) {
        if (depth > MAX_DEPTH) return NONE;
        final Class<?> type = source.getClass();
        if (type == SurfaceRules.TestRuleSource.class) {
            final SurfaceRules.TestRuleSource test = (SurfaceRules.TestRuleSource) source;
            return deadCondition(test.ifTrue(), generation, depth + 1).union(dead(test.thenRun(), generation, depth + 1));
        }
        if (type == SurfaceRules.SequenceRuleSource.class) {
            Dead dead = ALL;
            for (SurfaceRules.RuleSource element : ((SurfaceRules.SequenceRuleSource) source).sequence()) {
                dead = dead.intersect(dead(element, generation, depth + 1));
            }
            return dead;
        }
        return NONE;
    }

    private static Dead deadCondition(SurfaceRules.ConditionSource condition, WorldGenerationContext generation, int depth) {
        if (depth > MAX_DEPTH) return NONE;
        final Class<?> type = condition.getClass();
        if (type == SurfaceRules.YConditionSource.class) {
            final SurfaceRules.YConditionSource y = (SurfaceRules.YConditionSource) condition;
            if (y.surfaceDepthMultiplier() != 0 || y.addStoneDepth()) return NONE;
            return new Dead(y.anchor().resolveY(generation), Long.MAX_VALUE);
        }
        if (type == SurfaceRules.VerticalGradientConditionSource.class) {
            final SurfaceRules.VerticalGradientConditionSource gradient = (SurfaceRules.VerticalGradientConditionSource) condition;
            final long trueAtAndBelow = gradient.trueAtAndBelow().resolveY(generation);
            final long falseAtAndAbove = gradient.falseAtAndAbove().resolveY(generation);
            return new Dead(Long.MIN_VALUE, Math.max(falseAtAndAbove, trueAtAndBelow + 1L));
        }
        if (type == SurfaceRules.NotConditionSource.class) {
            final SurfaceRules.ConditionSource inner = ((SurfaceRules.NotConditionSource) condition).target();
            final Class<?> innerType = inner.getClass();
            if (innerType == SurfaceRules.YConditionSource.class) {
                final SurfaceRules.YConditionSource y = (SurfaceRules.YConditionSource) inner;
                if (y.surfaceDepthMultiplier() != 0 || y.addStoneDepth()) return NONE;
                return new Dead(Long.MIN_VALUE, y.anchor().resolveY(generation));
            }
            if (innerType == SurfaceRules.VerticalGradientConditionSource.class) {
                final SurfaceRules.VerticalGradientConditionSource gradient = (SurfaceRules.VerticalGradientConditionSource) inner;
                return new Dead(gradient.trueAtAndBelow().resolveY(generation) + 1L, Long.MAX_VALUE);
            }
            if (innerType == SurfaceRules.NotConditionSource.class) {
                return deadCondition(((SurfaceRules.NotConditionSource) inner).target(), generation, depth + 1);
            }
        }
        return NONE;
    }

    private static void switchOff(int blockY, BlockState folded, BlockState full) {
        if (!off) {
            off = true;
            Log.MAIN.error("Surface rule fold switched off for this run: at y={} the folded rules gave {} and the full rules gave {}", blockY, folded, full);
        }
    }

    public static final class Plan {

        private final int minY;
        private final int height;
        private final boolean skippable;
        private final long[] below;
        private final long[] from;
        private final int[] deadMasks;
        private final int[] floor;
        private final int[] ceiling;
        private final boolean depthMatters;
        private final boolean preliminaryMatters;
        private final int[] all;
        private final AtomicReferenceArray<int[]> byY;
        private final Predicate<ResourceKey<Biome>>[] biomeTests;

        private Plan(int minY, int height, boolean skippable, long[] below, long[] from, int[] deadMasks, int[] floor, int[] ceiling,
                     Predicate<ResourceKey<Biome>>[] biomeTests) {
            this.minY = minY;
            this.height = Math.max(height, 0);
            this.skippable = skippable || biomeTests != null;
            this.biomeTests = biomeTests;
            this.below = below;
            this.from = from;
            this.deadMasks = deadMasks;
            this.floor = floor;
            this.ceiling = ceiling;
            int any = 0;
            for (int deadMask : deadMasks) any |= deadMask;
            this.depthMatters = (any & 0xEE) != 0;
            this.preliminaryMatters = (any & 0xF0) != 0;
            this.all = new int[below.length];
            for (int i = 0; i < this.all.length; i++) this.all[i] = i;
            this.byY = skippable ? new AtomicReferenceArray<>(this.height * MASKS) : null;
        }

        private boolean[] out(Holder<Biome> biome) {
            final boolean[] out = new boolean[this.biomeTests.length];
            for (int i = 0; i < out.length; i++) {
                out[i] = this.biomeTests[i] != null && !biome.is(this.biomeTests[i]);
            }
            return out;
        }

        public SurfaceRules.SurfaceRule build(List<SurfaceRules.RuleSource> sources, SurfaceRules.Context context) {
            if (!this.skippable || off) return null;
            final SurfaceRules.SurfaceRule[] rules = new SurfaceRules.SurfaceRule[sources.size()];
            for (int i = 0; i < rules.length; i++) rules[i] = sources.get(i).apply(context);
            return new Folded(rules, this, context);
        }

        private int[] keep(int blockY, int mask) {
            final int index = blockY - this.minY;
            if (index < 0 || index >= this.height) return this.compute(blockY, mask);
            final int slot = index * MASKS + mask;
            int[] keep = this.byY.get(slot);
            if (keep == null) {
                keep = this.compute(blockY, mask);
                this.byY.set(slot, keep);
            }
            return keep;
        }

        private boolean alive(int i, int blockY, int mask) {
            return blockY >= this.below[i] && blockY < this.from[i] && (this.deadMasks[i] & 1 << mask) == 0;
        }

        private int[] compute(int blockY, int mask) {
            int kept = 0;
            for (int i = 0; i < this.all.length; i++) {
                if (this.alive(i, blockY, mask)) kept++;
            }
            if (kept == this.all.length) return this.all;
            final int[] keep = new int[kept];
            kept = 0;
            for (int i = 0; i < this.all.length; i++) {
                if (this.alive(i, blockY, mask)) keep[kept++] = i;
            }
            return keep;
        }

        private static int limit(int[] checks, int surfaceDepth, ISurfaceContext context) {
            if (checks.length == 0) return Integer.MIN_VALUE;
            int limit = Integer.MIN_VALUE;
            double secondary = Double.NaN;
            for (int i = 0; i < checks.length; i += 3) {
                final int range = checks[i + 2];
                int extra = 0;
                if (range != 0) {
                    if (Double.isNaN(secondary)) secondary = context.fcg$surfaceSecondary();
                    extra = (int) Mth.map(secondary, -1.0D, 1.0D, 0.0D, range);
                }
                limit = Math.max(limit, 1 + checks[i] + (checks[i + 1] != 0 ? surfaceDepth : 0) + extra);
            }
            return limit;
        }
    }

    private static final class Folded implements SurfaceRules.SurfaceRule {

        private final SurfaceRules.SurfaceRule[] rules;
        private final Plan plan;
        private final ISurfaceContext context;
        private int calls;
        private int columnX = Integer.MIN_VALUE;
        private int columnZ = Integer.MIN_VALUE;
        private int floorLimit;
        private int ceilingLimit;
        private Holder<Biome> lastBiome;
        private boolean[] lastOut;
        private Holder<?>[] seenBiomes;
        private boolean[][] seenOut;
        private int seenNext;

        private Folded(SurfaceRules.SurfaceRule[] rules, Plan plan, SurfaceRules.Context context) {
            this.rules = rules;
            this.plan = plan;
            this.context = (ISurfaceContext) (Object) context;
        }

        private int mask(int x, int z, int blockY) {
            int mask = 0;
            if (this.plan.depthMatters) {
                if (x != this.columnX || z != this.columnZ) {
                    final int surfaceDepth = this.context.fcg$getSurfaceDepth();
                    this.floorLimit = Plan.limit(this.plan.floor, surfaceDepth, this.context);
                    this.ceilingLimit = Plan.limit(this.plan.ceiling, surfaceDepth, this.context);
                    this.columnX = x;
                    this.columnZ = z;
                }
                if (this.context.fcg$getStoneDepthAbove() > this.floorLimit) mask |= FLOOR;
                if (this.context.fcg$getStoneDepthBelow() > this.ceilingLimit) mask |= CEILING;
            }
            if (this.plan.preliminaryMatters && blockY < this.context.fcg$minSurfaceLevel()) mask |= PRELIMINARY;
            return mask;
        }

        @Override
        public BlockState tryApply(int x, int y, int z) {
            if (off) return this.full(x, y, z);
            final int blockY = this.context.fcg$getBlockY();
            final int[] keep = this.plan.byY == null ? this.plan.all : this.plan.keep(blockY, this.mask(x, z, blockY));
            final SurfaceRules.SurfaceRule[] rules = this.rules;
            final Predicate<ResourceKey<Biome>>[] tests = this.plan.biomeTests;
            BlockState result = null;
            if (tests != null) {
                boolean[] out = null;
                for (int index : keep) {
                    if (tests[index] != null) {
                        if (out == null) out = this.biomeOut();
                        if (out[index]) continue;
                    }
                    result = rules[index].tryApply(x, y, z);
                    if (result != null) break;
                }
            } else if (keep.length == rules.length) {
                for (SurfaceRules.SurfaceRule rule : rules) {
                    result = rule.tryApply(x, y, z);
                    if (result != null) break;
                }
            } else {
                for (int index : keep) {
                    result = rules[index].tryApply(x, y, z);
                    if (result != null) break;
                }
            }
            final int n = ++this.calls;
            if (ShortcutVerify.ENABLED || n <= CANARY_CALLS || (n & (CHECK_EVERY - 1)) == 0) {
                final BlockState expected = this.full(x, y, z);
                if (ShortcutVerify.ENABLED) ShortcutVerify.SURFACE_FOLD.record(expected == result, blockY + ": " + result + " vs " + expected);
                if (expected != result) {
                    switchOff(blockY, result, expected);
                    return expected;
                }
            }
            return result;
        }

        private boolean[] biomeOut() {
            final Holder<Biome> biome = this.context.fcg$getBiome().get();
            if (biome == this.lastBiome) return this.lastOut;
            if (this.seenBiomes == null) {
                this.seenBiomes = new Holder<?>[BIOME_SLOTS];
                this.seenOut = new boolean[BIOME_SLOTS][];
            }
            boolean[] out = null;
            for (int i = 0; i < BIOME_SLOTS; i++) {
                if (this.seenBiomes[i] == biome) {
                    out = this.seenOut[i];
                    break;
                }
            }
            if (out == null) {
                out = this.plan.out(biome);
                this.seenBiomes[this.seenNext] = biome;
                this.seenOut[this.seenNext] = out;
                this.seenNext = (this.seenNext + 1) % BIOME_SLOTS;
            }
            this.lastBiome = biome;
            this.lastOut = out;
            return out;
        }

        private BlockState full(int x, int y, int z) {
            for (SurfaceRules.SurfaceRule rule : this.rules) {
                final BlockState result = rule.tryApply(x, y, z);
                if (result != null) return result;
            }
            return null;
        }
    }
}
