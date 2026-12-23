package com.misanthropy.fastchunkgen.rewrites.chunk_serializer;

import com.misanthropy.fastchunkgen.base.common.config.ConfigSystem;

public final class ModuleEntryPoint {

    @SuppressWarnings("unused")
    public static final boolean enabled = new ConfigSystem.ConfigAccessor()
            .key("ioSystem.gcFreeChunkSerializer")
            .comment("Old chunk writer from C2ME. The normal one is faster and makes less garbage now, so leave this off. Mods can still add their own data in ChunkDataEvent.Save, but they cannot read the vanilla chunk data there.")
            .incompatibleMod("architectury", "*")
            .getBoolean(false, false);

}
