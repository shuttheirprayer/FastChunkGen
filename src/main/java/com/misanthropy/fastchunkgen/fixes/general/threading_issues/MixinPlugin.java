package com.misanthropy.fastchunkgen.fixes.general.threading_issues;

import com.misanthropy.fastchunkgen.base.common.ModuleMixinPlugin;
import com.misanthropy.fastchunkgen.base.common.compat.ModCompat;

public class MixinPlugin extends ModuleMixinPlugin {

    @Override
    protected boolean isMixinEnabled(String group, String mixinName, String targetClassName) {
        return !mixinName.equals("MixinChunkTicketManager") || !ModCompat.isCanaryPresent();
    }
}
