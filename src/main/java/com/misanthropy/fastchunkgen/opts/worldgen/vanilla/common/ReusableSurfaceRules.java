package com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common;

import com.misanthropy.fastchunkgen.opts.worldgen.vanilla.mixin.surface.ISurfaceContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.SurfaceRules;
import net.minecraft.world.level.levelgen.WorldGenerationContext;

import java.lang.reflect.Field;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

public final class ReusableSurfaceRules {

    private static final ThreadLocal<?> MODERNFIX_POSSIBLE_BIOMES = findModernFixPossibleBiomes();
    private static final int MAX_DEPTH = 64;
    private static final List<String> NOTHING_PER_CHUNK = List.of(
            "net.minecraft.world.level.levelgen.SurfaceRules$",
            SurfaceTail.NAMESPACED,
            "com.github.alexmodguy.alexscaves.server.level.surface.ACSurfaceRuleConditionRegistry$SimplexConditionSource",
            "com.github.alexthe666.citadel.server.generation.CitadelSurfaceRuleWrapper",
            "net.potionstudios.biomeswevegone.world.level.levelgen.surfacerules.");

    public record Verdict(SurfaceRules.RuleSource source, boolean reusable) {
    }

    private final SurfaceRules.RuleSource source;
    private final RandomState randomState;
    private final int minY;
    private final int height;
    private final SurfaceRules.Context context;
    private final SurfaceRules.SurfaceRule rule;

    public ReusableSurfaceRules(SurfaceRules.RuleSource source, RandomState randomState, WorldGenerationContext generationContext, SurfaceRules.Context context, SurfaceRules.SurfaceRule rule) {
        this.source = source;
        this.randomState = randomState;
        this.minY = generationContext.getMinGenY();
        this.height = generationContext.getGenDepth();
        this.context = context;
        this.rule = rule;
    }

    public static Verdict verdict(Verdict known, SurfaceRules.RuleSource source) {
        return known != null && known.source == source ? known : new Verdict(source, reusable(source, 0));
    }

    private static boolean reusable(Object node, int depth) {
        if (node instanceof Map<?, ?> nodes) return reusable(nodes.values(), depth);
        if (node instanceof Collection<?> nodes) {
            for (Object each : nodes) {
                if (!reusable(each, depth)) return false;
            }
            return true;
        }
        if (!(node instanceof SurfaceRules.RuleSource || node instanceof SurfaceRules.ConditionSource)) return true;
        final String type = node.getClass().getName();
        if (depth > MAX_DEPTH || NOTHING_PER_CHUNK.stream().noneMatch(type::startsWith)) return false;
        try {
            for (Field part : CellBounds.COMPONENTS.get(node.getClass())) {
                if (!reusable(part.get(node), depth + 1)) return false;
            }
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    public boolean matches(SurfaceRules.RuleSource source, RandomState randomState, WorldGenerationContext generationContext) {
        return this.source == source
                && this.randomState == randomState
                && this.minY == generationContext.getMinGenY()
                && this.height == generationContext.getGenDepth();
    }

    public SurfaceRules.Context context() {
        return this.context;
    }

    public SurfaceRules.SurfaceRule rule() {
        return this.rule;
    }

    public void repoint(SurfaceRules.Context fresh) {
        final ISurfaceContext from = (ISurfaceContext) (Object) fresh;
        this.repoint(from.fcg$getChunk(), from.fcg$getNoiseChunk(), from.fcg$getBiomeGetter(), from.fcg$getGenerationContext());
    }

    public void repoint(ChunkAccess chunk, NoiseChunk noiseChunk, Function<BlockPos, Holder<Biome>> biomeGetter, WorldGenerationContext generationContext) {
        final ISurfaceContext to = (ISurfaceContext) (Object) this.context;
        to.fcg$setChunk(chunk);
        to.fcg$setNoiseChunk(noiseChunk);
        to.fcg$setBiomeGetter(biomeGetter);
        to.fcg$setGenerationContext(generationContext);
        to.fcg$setLastPreliminarySurfaceCellOrigin(Long.MAX_VALUE);
    }

    public void release() {
        final ISurfaceContext to = (ISurfaceContext) (Object) this.context;
        to.fcg$setChunk(null);
        to.fcg$setNoiseChunk(null);
        to.fcg$setBiomeGetter(null);
        to.fcg$setGenerationContext(null);
    }

    public static boolean hasModernFixPossibleBiomes() {
        return MODERNFIX_POSSIBLE_BIOMES != null && MODERNFIX_POSSIBLE_BIOMES.get() != null;
    }

    private static ThreadLocal<?> findModernFixPossibleBiomes() {
        try {
            final Class<?> holder = Class.forName("org.embeddedt.modernfix.world.gen.ExtendedSurfaceContext", true, ReusableSurfaceRules.class.getClassLoader());
            return (ThreadLocal<?>) holder.getField("COMPUTED_POSSIBLE_BIOMES").get(null);
        } catch (Throwable t) {
            return null;
        }
    }

}
