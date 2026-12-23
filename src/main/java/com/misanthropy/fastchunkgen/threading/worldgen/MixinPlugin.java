package com.misanthropy.fastchunkgen.threading.worldgen;

import com.misanthropy.fastchunkgen.base.common.ModuleMixinPlugin;
import com.misanthropy.fastchunkgen.threading.worldgen.common.Config;

public class MixinPlugin extends ModuleMixinPlugin {

    @Override
    protected boolean isMixinEnabled(String group, String mixinName, String targetClassName) {
        return !mixinName.equals("MixinChunkRegion") || Config.debugReducedLockRadius;
    }
}
