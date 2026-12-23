package com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common;

import com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.surface.ISurfaceContext;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.SurfaceRules;
import net.minecraft.world.level.levelgen.WorldGenerationContext;
import net.minecraft.world.level.levelgen.placement.CaveSurface;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.IntStream;
import java.util.stream.LongStream;
import java.util.stream.Stream;

public final class SurfaceFold {

    private static final int MAX_DEPTH = 48;
    private static final int CANARY_CALLS = 64;
    private static final int FLOOR = 1;
    private static final int CEILING = 2;
    private static final int PRELIMINARY = 4;
    private static final int MASKS = 8;
    private static final Dead NONE = new Dead(Long.MIN_VALUE, Long.MAX_VALUE);
    private static final Dead ALL = new Dead(Long.MAX_VALUE, Long.MIN_VALUE);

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
        if (ShortcutVerify.SURFACE_FOLD.broken() || sources.size() < 2) return null;
        try {
            final WorldGenerationContext generation = ((ISurfaceContext) (Object) context).fcg$getGenerationContext();
            if (generation == null) return null;
            final int minY = generation.getMinGenY();
            final int height = generation.getGenDepth();
            if (known != null && known.minY == minY && known.zones.length == height) return known;
            final int size = sources.size();
            final Dead[] dead = new Dead[size];
            final int[] deadMasks = new int[size];
            final Depths depths = new Depths();
            for (SurfaceRules.RuleSource source : sources) collect(source, depths, 0);
            for (int i = 0; i < size; i++) {
                dead[i] = dead(sources.get(i), generation, 0);
                if (depths.tooDeep) continue;
                for (int mask = 1; mask < MASKS; mask++) {
                    if (deadUnder(sources.get(i), mask, 0)) deadMasks[i] |= 1 << mask;
                }
            }
            return new Plan(sources, minY, height, dead, deadMasks, strongest(depths.floor), strongest(depths.ceiling));
        } catch (RuntimeException | LinkageError e) {
            return null;
        }
    }

    private static int[] strongest(IntArrayList checks) {
        final IntArrayList kept = new IntArrayList();
        for (int i = 0; i < checks.size(); i += 3) {
            int same = 0;
            while (same < kept.size() && (kept.getInt(same + 1) != checks.getInt(i + 1) || kept.getInt(same + 2) != checks.getInt(i + 2))) same += 3;
            if (same == kept.size()) kept.addAll(checks.subList(i, i + 3));
            else kept.set(same, Math.max(kept.getInt(same), checks.getInt(i)));
        }
        return kept.toIntArray();
    }

    private static boolean deadIn(SurfaceRules.RuleSource source, @Nullable Holder<Biome> biome, int depth) {
        if (depth > MAX_DEPTH) return false;
        final Class<?> type = source.getClass();
        if (type == SurfaceRules.TestRuleSource.class) {
            final SurfaceRules.TestRuleSource test = (SurfaceRules.TestRuleSource) source;
            return falseIn(test.ifTrue(), biome) || deadIn(test.thenRun(), biome, depth + 1);
        }
        if (type == SurfaceRules.SequenceRuleSource.class) {
            for (SurfaceRules.RuleSource element : ((SurfaceRules.SequenceRuleSource) source).sequence()) {
                if (!deadIn(element, biome, depth + 1)) return false;
            }
            return true;
        }
        return false;
    }

    private static boolean falseIn(SurfaceRules.ConditionSource condition, @Nullable Holder<Biome> biome) {
        final boolean inverted = condition.getClass() == SurfaceRules.NotConditionSource.class;
        final SurfaceRules.ConditionSource inner = inverted ? ((SurfaceRules.NotConditionSource) condition).target() : condition;
        if (inner.getClass() != SurfaceRules.BiomeConditionSource.class) return false;
        return biome == null || biome.is(((SurfaceRules.BiomeConditionSource) inner).biomeNameTest) == inverted;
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

    public static final class Plan {

        private final List<SurfaceRules.RuleSource> sources;
        private final int minY;
        private final Dead[] dead;
        private final int[] deadMasks;
        private final int[] floor;
        private final int[] ceiling;
        private final boolean skippable;
        private final boolean depthMatters;
        private final boolean preliminaryMatters;
        private final boolean[] needsBiome;
        private final long[] borders;
        private final int[] zones;
        private final int[][] anyBiome;
        private final int[][] byBiome;
        private final Map<ResourceKey<Biome>, int[][]> known = new ConcurrentHashMap<>();
        private int canaries = CANARY_CALLS;

        private Plan(List<SurfaceRules.RuleSource> sources, int minY, int height, Dead[] dead, int[] deadMasks, int[] floor, int[] ceiling) {
            this.sources = sources;
            this.minY = minY;
            this.dead = dead;
            this.deadMasks = deadMasks;
            this.floor = floor;
            this.ceiling = ceiling;
            this.needsBiome = new boolean[dead.length];
            boolean skippable = false;
            int masks = 0;
            for (int i = 0; i < dead.length; i++) {
                this.needsBiome[i] = deadIn(sources.get(i), null, 0);
                masks |= deadMasks[i];
                skippable |= this.needsBiome[i] || deadMasks[i] != 0 || !dead[i].trivial();
            }
            this.skippable = skippable;
            this.depthMatters = (masks & 0xEE) != 0;
            this.preliminaryMatters = (masks & 0xF0) != 0;
            this.borders = LongStream.concat(Stream.of(dead).mapToLong(Dead::below), Stream.of(dead).mapToLong(Dead::from))
                    .filter(border -> border != Long.MIN_VALUE && border != Long.MAX_VALUE).sorted().distinct().toArray();
            this.zones = new int[Math.max(height, 0)];
            for (int i = 0; i < this.zones.length; i++) this.zones[i] = this.zoneOf(minY + i);
            this.anyBiome = new int[(this.borders.length + 1) * MASKS][];
            this.byBiome = new int[this.anyBiome.length][];
            for (int slot = 0; slot < this.anyBiome.length; slot++) this.fill(slot);
        }

        private void fill(int slot) {
            final int zone = slot / MASKS;
            final long y = zone > 0 ? this.borders[zone - 1] : this.borders.length > 0 ? this.borders[0] - 1L : this.minY;
            final IntArrayList anyBiome = new IntArrayList();
            final IntArrayList byBiome = new IntArrayList();
            for (int i = 0; i < this.dead.length; i++) {
                if (y < this.dead[i].below || y >= this.dead[i].from || (this.deadMasks[i] & 1 << slot % MASKS) != 0) continue;
                (this.needsBiome[i] || !byBiome.isEmpty() ? byBiome : anyBiome).add(i);
            }
            this.anyBiome[slot] = anyBiome.toIntArray();
            this.byBiome[slot] = byBiome.toIntArray();
        }

        private int zoneOf(int blockY) {
            int zone = 0;
            while (zone < this.borders.length && this.borders[zone] <= blockY) zone++;
            return zone * MASKS;
        }

        private int zone(int blockY) {
            final int index = blockY - this.minY;
            return index >= 0 && index < this.zones.length ? this.zones[index] : this.zoneOf(blockY);
        }

        private int[][] rulesIn(Holder<Biome> biome) {
            final ResourceKey<Biome> key = biome.unwrapKey().orElse(null);
            int[][] rules = key == null ? null : this.known.get(key);
            if (rules == null) {
                final boolean[] dead = new boolean[this.needsBiome.length];
                for (int i = 0; i < dead.length; i++) dead[i] = this.needsBiome[i] && deadIn(this.sources.get(i), biome, 0);
                rules = new int[this.byBiome.length][];
                for (int slot = 0; slot < rules.length; slot++) rules[slot] = IntStream.of(this.byBiome[slot]).filter(i -> !dead[i]).toArray();
                if (key != null) this.known.put(key, rules);
                this.canaries = CANARY_CALLS;
            }
            return rules;
        }

        public SurfaceRules.SurfaceRule build(List<SurfaceRules.RuleSource> sources, SurfaceRules.Context context) {
            if (!this.skippable || ShortcutVerify.SURFACE_FOLD.broken()) return null;
            final SurfaceRules.SurfaceRule[] rules = new SurfaceRules.SurfaceRule[sources.size()];
            for (int i = 0; i < rules.length; i++) rules[i] = sources.get(i).apply(context);
            return new Folded(rules, this, context);
        }

        private static int limit(int[] checks, int surfaceDepth, ISurfaceContext context) {
            int limit = Integer.MIN_VALUE;
            for (int i = 0; i < checks.length; i += 3) {
                final int range = checks[i + 2];
                final int extra = range == 0 ? 0 : (int) Mth.map(context.fcg$getSurfaceSecondary(), -1.0D, 1.0D, 0.0D, range);
                limit = Math.max(limit, 1 + checks[i] + (checks[i + 1] != 0 ? surfaceDepth : 0) + extra);
            }
            return limit;
        }
    }

    private static final class Folded implements SurfaceRules.SurfaceRule {

        private final SurfaceRules.SurfaceRule[] rules;
        private final Plan plan;
        private final ISurfaceContext context;
        private int calls = ShortcutVerify.start();
        private int columnX = Integer.MIN_VALUE;
        private int columnZ = Integer.MIN_VALUE;
        private int floorLimit;
        private int ceilingLimit;
        private Holder<Biome> lastBiome;
        private int[][] lastRules;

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
            if (this.plan.preliminaryMatters && blockY < this.context.fcg$getMinSurfaceLevel()) mask |= PRELIMINARY;
            return mask;
        }

        @Override
        public BlockState tryApply(int x, int y, int z) {
            if (ShortcutVerify.SURFACE_FOLD.broken()) return this.full(x, y, z);
            final int blockY = this.context.fcg$getBlockY();
            final int slot = this.plan.zone(blockY) + this.mask(x, z, blockY);
            BlockState result = this.first(this.plan.anyBiome[slot], x, y, z);
            if (result == null && this.plan.byBiome[slot].length > 0) result = this.first(this.rulesHere()[slot], x, y, z);
            if (this.plan.canaries <= 0 && !ShortcutVerify.due(++this.calls)) return result;
            this.plan.canaries--;
            final BlockState expected = this.full(x, y, z);
            ShortcutVerify.SURFACE_FOLD.check(result, expected, blockY);
            return expected;
        }

        private BlockState first(int[] indices, int x, int y, int z) {
            for (int index : indices) {
                final BlockState result = this.rules[index].tryApply(x, y, z);
                if (result != null) return result;
            }
            return null;
        }

        private int[][] rulesHere() {
            final Holder<Biome> biome = this.context.fcg$getBiome().get();
            if (biome != this.lastBiome) {
                this.lastRules = this.plan.rulesIn(biome);
                this.lastBiome = biome;
            }
            return this.lastRules;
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
