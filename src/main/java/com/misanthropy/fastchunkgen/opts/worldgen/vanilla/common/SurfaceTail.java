package com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.HashMapPalette;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.LinearPalette;
import net.minecraft.world.level.chunk.Palette;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.SingleValuePalette;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.SurfaceRules;
import net.minecraft.world.level.levelgen.WorldGenerationContext;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

public final class SurfaceTail {

    public static final byte NONE = 0;
    public static final byte STATE = 1;
    public static final byte POSITIONAL = 2;
    public static final byte UNKNOWN = 3;

    private static final byte TRUE = 0;
    private static final byte FALSE = 1;
    private static final byte RANDOM = 2;
    private static final byte OPEN = 3;

    private static final int MAX_DEPTH = 64;
    public static final Plan NO_PLAN = new Plan(0, -1, new byte[0], new BlockState[0], new BlockState[0]);
    static final String NAMESPACED = "terrablender.worldgen.surface.NamespacedSurfaceRuleSource";

    private SurfaceTail() {
    }

    public static Plans plansFor(SurfaceRules.RuleSource source, WorldGenerationContext generation, BlockState defaultBlock, int minY, int maxY, Plans known) {
        final int genMinY = generation.getMinGenY();
        final int genDepth = generation.getGenDepth();
        if (known != null && known.source == source && known.genMinY == genMinY && known.genDepth == genDepth && known.defaultBlock == defaultBlock && known.minY == minY && known.maxY == maxY) return known;
        return new Plans(source, genMinY, genDepth, defaultBlock, minY, maxY);
    }

    public static Set<Holder<Biome>> nearbyBiomes(BiomeManager.NoiseBiomeSource source, ChunkAccess chunk) {
        if (!(source instanceof WorldGenRegion level)) return null;
        final ChunkPos pos = chunk.getPos();
        final Set<Holder<Biome>> biomes = new HashSet<>();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                final ChunkAccess near = level.getChunk(pos.x + dx, pos.z + dz, ChunkStatus.BIOMES, false);
                if (near == null) return null;
                for (LevelChunkSection section : near.getSections()) {
                    if (!(section.getBiomes() instanceof PalettedContainer<Holder<Biome>> container)) return null;
                    final Palette<Holder<Biome>> palette = container.data.palette();
                    if (!(palette instanceof SingleValuePalette || palette instanceof LinearPalette || palette instanceof HashMapPalette)) return null;
                    for (int i = 0; i < palette.getSize(); i++) biomes.add(palette.valueFor(i));
                }
            }
        }
        return biomes;
    }

    private static Plan build(SurfaceRules.RuleSource source, WorldGenerationContext generation, BlockState defaultBlock, int minY, int maxY, Set<Holder<Biome>> biomes) {
        final int height = maxY - minY;
        final byte[] kinds = new byte[Math.max(height, 0)];
        final BlockState[] states = new BlockState[kinds.length];
        int top = minY - 1;
        boolean open = solid(defaultBlock);
        for (int i = 0; i < kinds.length && open; i++) {
            final Result result = rule(source, minY + i, generation, biomes, 0);
            if (result.kind == UNKNOWN || !result.solid) {
                open = false;
            } else {
                final boolean unchanged = result.kind == STATE && result.state == defaultBlock;
                kinds[i] = unchanged ? NONE : result.kind;
                states[i] = result.state;
                top = minY + i;
            }
        }
        final BlockState[] swaps = new BlockState[(minY & 15) == 0 ? (top - minY + 1) >> 4 : 0];
        for (int section = 0; section < swaps.length; section++) {
            final BlockState swap = states[section << 4];
            boolean same = swap != null && swap != defaultBlock && swap.isRandomlyTicking() == defaultBlock.isRandomlyTicking();
            for (int i = section << 4; same && i < (section + 1) << 4; i++) {
                same = kinds[i] == STATE && states[i] == swap;
            }
            if (same) swaps[section] = swap;
        }
        return new Plan(minY, top, kinds, states, swaps);
    }

    private static boolean solid(BlockState state) {
        if (state.isAir() || !state.getFluidState().isEmpty()) return false;
        for (Heightmap.Types type : Heightmap.Types.values()) {
            if (!type.isOpaque().test(state)) return false;
        }
        return true;
    }

    private record Result(byte kind, BlockState state, boolean solid) {
    }

    private static final Result NO_BLOCK = new Result(NONE, null, true);
    private static final Result OPEN_RESULT = new Result(UNKNOWN, null, false);

    private static Result positional(boolean solid) {
        return new Result(POSITIONAL, null, solid);
    }

    private static Result rule(SurfaceRules.RuleSource source, int y, WorldGenerationContext generation, Set<Holder<Biome>> biomes, int depth) {
        if (depth > MAX_DEPTH) return OPEN_RESULT;
        final Class<?> type = source.getClass();
        if (type == SurfaceRules.BlockRuleSource.class) {
            final BlockState state = ((SurfaceRules.BlockRuleSource) source).resultState();
            return new Result(STATE, state, solid(state));
        }
        if (type == SurfaceRules.TestRuleSource.class) {
            final SurfaceRules.TestRuleSource test = (SurfaceRules.TestRuleSource) source;
            final byte condition = condition(test.ifTrue(), y, generation, biomes, depth + 1);
            if (condition == FALSE) return NO_BLOCK;
            if (condition == OPEN) return OPEN_RESULT;
            final Result then = rule(test.thenRun(), y, generation, biomes, depth + 1);
            if (condition == TRUE || then.kind == NONE || then.kind == UNKNOWN) return then;
            return positional(then.solid);
        }
        if (type == SurfaceRules.SequenceRuleSource.class) {
            boolean positional = false;
            boolean solid = true;
            for (SurfaceRules.RuleSource element : ((SurfaceRules.SequenceRuleSource) source).sequence()) {
                final Result result = rule(element, y, generation, biomes, depth + 1);
                if (result.kind == UNKNOWN) return OPEN_RESULT;
                solid &= result.solid;
                if (result.kind == STATE) return positional ? positional(solid) : result;
                if (result.kind == POSITIONAL) positional = true;
            }
            return positional ? positional(solid) : NO_BLOCK;
        }
        if (type.getName().equals(NAMESPACED)) return namespaced(source, y, generation, biomes, depth);
        return OPEN_RESULT;
    }

    private static Result namespaced(SurfaceRules.RuleSource source, int y, WorldGenerationContext generation, Set<Holder<Biome>> biomes, int depth) {
        final List<SurfaceRules.RuleSource> parts = namespacedParts(source);
        if (parts == null) return OPEN_RESULT;
        final SurfaceRules.RuleSource baseSource = parts.get(0);
        final Result base = rule(baseSource, y, generation, biomes, depth + 1);
        if (base.kind == UNKNOWN) return OPEN_RESULT;
        boolean positional = base.kind == POSITIONAL;
        boolean solid = base.solid;
        for (SurfaceRules.RuleSource namespace : parts.subList(1, parts.size())) {
            final Result result = rule(namespace, y, generation, biomes, depth + 1);
            if (result.kind == UNKNOWN) return OPEN_RESULT;
            if (result.kind == NONE) continue;
            solid &= result.solid;
            if (result.kind == POSITIONAL || base.kind != STATE || base.state != result.state) positional = true;
        }
        return positional ? positional(solid) : base;
    }

    private static List<SurfaceRules.RuleSource> namespacedParts(SurfaceRules.RuleSource source) {
        try {
            final List<SurfaceRules.RuleSource> parts = new ArrayList<>();
            parts.add((SurfaceRules.RuleSource) source.getClass().getMethod("base").invoke(source));
            for (Object each : ((Map<?, ?>) source.getClass().getMethod("sources").invoke(source)).values()) {
                if (!(each instanceof SurfaceRules.RuleSource namespace)) return null;
                parts.add(namespace);
            }
            return parts;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return null;
        }
    }

    private static void collectTests(SurfaceRules.RuleSource source, List<Predicate<ResourceKey<Biome>>> tests, int depth) {
        if (depth > MAX_DEPTH) return;
        final Class<?> type = source.getClass();
        if (type == SurfaceRules.TestRuleSource.class) {
            final SurfaceRules.TestRuleSource test = (SurfaceRules.TestRuleSource) source;
            if (test.ifTrue() == SurfaceRules.abovePreliminarySurface()) return;
            collectTests(test.ifTrue(), tests, depth + 1);
            collectTests(test.thenRun(), tests, depth + 1);
        } else if (type == SurfaceRules.SequenceRuleSource.class) {
            for (SurfaceRules.RuleSource element : ((SurfaceRules.SequenceRuleSource) source).sequence()) collectTests(element, tests, depth + 1);
        } else if (type.getName().equals(NAMESPACED)) {
            final List<SurfaceRules.RuleSource> parts = namespacedParts(source);
            if (parts != null) {
                for (SurfaceRules.RuleSource part : parts) collectTests(part, tests, depth + 1);
            }
        }
    }

    private static void collectTests(SurfaceRules.ConditionSource condition, List<Predicate<ResourceKey<Biome>>> tests, int depth) {
        if (depth > MAX_DEPTH) return;
        final Class<?> type = condition.getClass();
        if (type == SurfaceRules.BiomeConditionSource.class) tests.add(((SurfaceRules.BiomeConditionSource) condition).biomeNameTest);
        else if (type == SurfaceRules.NotConditionSource.class) collectTests(((SurfaceRules.NotConditionSource) condition).target(), tests, depth + 1);
    }

    private static byte condition(SurfaceRules.ConditionSource condition, int y, WorldGenerationContext generation, Set<Holder<Biome>> biomes, int depth) {
        if (depth > MAX_DEPTH) return OPEN;
        if (condition == SurfaceRules.abovePreliminarySurface()) return FALSE;
        final Class<?> type = condition.getClass();
        if (type == SurfaceRules.BiomeConditionSource.class) {
            if (biomes == null || biomes.isEmpty()) return RANDOM;
            final Predicate<ResourceKey<Biome>> test = ((SurfaceRules.BiomeConditionSource) condition).biomeNameTest;
            boolean any = false;
            boolean all = true;
            for (Holder<Biome> biome : biomes) {
                final boolean in = biome.is(test);
                any |= in;
                all &= in;
            }
            return all ? TRUE : any ? RANDOM : FALSE;
        }
        if (type == SurfaceRules.YConditionSource.class) {
            final SurfaceRules.YConditionSource above = (SurfaceRules.YConditionSource) condition;
            if (above.surfaceDepthMultiplier() != 0 || above.addStoneDepth()) return OPEN;
            return y >= above.anchor().resolveY(generation) ? TRUE : FALSE;
        }
        if (type == SurfaceRules.VerticalGradientConditionSource.class) {
            final SurfaceRules.VerticalGradientConditionSource gradient = (SurfaceRules.VerticalGradientConditionSource) condition;
            if (y <= gradient.trueAtAndBelow().resolveY(generation)) return TRUE;
            if (y >= gradient.falseAtAndAbove().resolveY(generation)) return FALSE;
            return RANDOM;
        }
        if (type == SurfaceRules.NotConditionSource.class) {
            final byte inner = condition(((SurfaceRules.NotConditionSource) condition).target(), y, generation, biomes, depth + 1);
            if (inner == TRUE) return FALSE;
            if (inner == FALSE) return TRUE;
            return inner;
        }
        return OPEN;
    }

    private record Key(Set<Holder<Biome>> biomes, boolean other) {
    }

    private static final Key GENERIC = new Key(null, true);

    public static final class Plans {

        private static final int MAX_PLANS = 512;

        private final SurfaceRules.RuleSource source;
        private final int genMinY;
        private final int genDepth;
        private final BlockState defaultBlock;
        private final int minY;
        private final int maxY;
        private final List<Predicate<ResourceKey<Biome>>> tests = new ArrayList<>();
        private final Map<Holder<Biome>, Boolean> tested = new ConcurrentHashMap<>();
        private final Map<Key, Plan> plans = new ConcurrentHashMap<>();

        private Plans(SurfaceRules.RuleSource source, int genMinY, int genDepth, BlockState defaultBlock, int minY, int maxY) {
            this.source = source;
            this.genMinY = genMinY;
            this.genDepth = genDepth;
            this.defaultBlock = defaultBlock;
            this.minY = minY;
            this.maxY = maxY;
            collectTests(source, this.tests, 0);
        }

        public Plan plan(Set<Holder<Biome>> biomes, WorldGenerationContext generation) {
            final Key key = biomes == null ? GENERIC : this.key(biomes);
            Plan plan = this.plans.get(key);
            if (plan == null) {
                plan = build(this.source, generation, this.defaultBlock, this.minY, this.maxY, biomes);
                if (this.plans.size() >= MAX_PLANS) this.plans.clear();
                this.plans.put(key, plan);
            }
            return plan;
        }

        private Key key(Set<Holder<Biome>> biomes) {
            final Set<Holder<Biome>> relevant = new HashSet<>();
            boolean other = false;
            for (Holder<Biome> biome : biomes) {
                if (this.tested.computeIfAbsent(biome, this::matchesAnyTest)) relevant.add(biome);
                else other = true;
            }
            return new Key(relevant, other);
        }

        private boolean matchesAnyTest(Holder<Biome> biome) {
            for (Predicate<ResourceKey<Biome>> test : this.tests) {
                if (biome.is(test)) return true;
            }
            return false;
        }
    }

    public static final class Plan {

        private final int minY;
        public final int top;
        private final byte[] kinds;
        private final BlockState[] states;
        private final BlockState[] swaps;
        private final int[] changed;

        private Plan(int minY, int top, byte[] kinds, BlockState[] states, BlockState[] swaps) {
            this.minY = minY;
            this.top = top;
            this.kinds = kinds;
            this.states = states;
            this.swaps = swaps;
            this.changed = new int[kinds.length];
            for (int i = 0; i < kinds.length; i++) this.changed[i] = kinds[i] != NONE ? minY + i : i == 0 ? minY - 1 : this.changed[i - 1];
        }

        public int highestChange(int y) {
            return y < this.minY ? y : this.changed[y - this.minY];
        }

        public int swapSections() {
            return this.swaps.length;
        }

        public BlockState swap(int section) {
            return this.swaps[section];
        }

        public boolean useful() {
            return this.top >= this.minY;
        }

        public byte kind(int y) {
            return this.kinds[y - this.minY];
        }

        public BlockState state(int y) {
            return this.states[y - this.minY];
        }
    }
}
