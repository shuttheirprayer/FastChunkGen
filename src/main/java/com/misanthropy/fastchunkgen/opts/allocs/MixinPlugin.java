package com.misanthropy.fastchunkgen.opts.allocs;

import com.misanthropy.fastchunkgen.base.common.ModuleMixinPlugin;
import com.misanthropy.fastchunkgen.base.common.compat.ModCompat;
import com.misanthropy.fastchunkgen.base.common.util.ModUtil;

public class MixinPlugin extends ModuleMixinPlugin {

    @Override
    protected boolean isMixinEnabled(String group, String mixinName, String targetClassName) {
        return switch (mixinName) {
            case "MixinNbtCompound" -> !ModCompat.isLithiumFamilyPresent() && !ModUtil.isModLoaded("recoleta");
            case "MixinNbtList" -> !ModCompat.isLithiumFamilyPresent();
            case "MixinOreFeature" -> !ModUtil.isModLoaded("owo");
            default -> !(group.equals("surfacebuilder") || group.equals("noise")) || replacesSurfaceAllocations();
        };
    }

    private static boolean replacesSurfaceAllocations() {
        return (Config.overrideModernFixWorldGenAllocations || !ModCompat.isModernFixFeatureEnabled(ModCompat.MODERNFIX_WORLDGEN_ALLOCATION))
                && !ModUtil.isModLoaded("quilted_fabric_api")
                && !ModUtil.isModLoaded("frozenlib");
    }
}
