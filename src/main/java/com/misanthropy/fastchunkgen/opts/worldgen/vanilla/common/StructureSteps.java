package com.misanthropy.fastchunkgen.opts.worldgen.vanilla.common;

import net.minecraft.core.Registry;
import net.minecraft.world.level.levelgen.structure.Structure;

import java.util.List;
import java.util.Map;

public record StructureSteps(Registry<Structure> registry, int size, Map<Integer, List<Structure>> groups) {
    public static StructureSteps freeze(Registry<Structure> registry, Map<Integer, List<Structure>> groups) {
        groups.replaceAll((step, structures) -> List.copyOf(structures));
        return new StructureSteps(registry, registry.size(), Map.copyOf(groups));
    }
}
