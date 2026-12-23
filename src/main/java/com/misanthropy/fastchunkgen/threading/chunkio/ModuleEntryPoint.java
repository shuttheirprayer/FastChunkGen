package com.misanthropy.fastchunkgen.threading.chunkio;

import com.misanthropy.fastchunkgen.base.common.config.ConfigSystem;
import com.misanthropy.fastchunkgen.threading.chunkio.common.Config;

public class ModuleEntryPoint {

    private static final boolean enabled = new ConfigSystem.ConfigAccessor()
            .key("ioSystem.async")
            .comment("Load and unload chunks off the server thread.")
            .incompatibleMod("radon", "*")
            // anyone reading this, don't even use hariums mods to begin with.
            .incompatibleMod("harium", "*")
            .getBoolean(true, false);

    static {
        Config.init();
    }

}
