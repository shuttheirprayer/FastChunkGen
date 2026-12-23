package com.misanthropy.fastchunkgen.base;

import com.misanthropy.fastchunkgen.base.common.ModuleMixinPlugin;

/**
 * Used internally for c2me-base, do not subclass.
 */
public final class TheMixinPlugin extends ModuleMixinPlugin {

    @Override
    protected boolean isMixinEnabled(String group, String mixinName, String targetClassName) {
        return !group.equals("util.log4j2shutdownhookisnomore") || ModuleEntryPoint.disableLoggingShutdownHook;
    }
}
