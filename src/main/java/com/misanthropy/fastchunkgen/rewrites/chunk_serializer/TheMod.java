package com.misanthropy.fastchunkgen.rewrites.chunk_serializer;

import com.misanthropy.fastchunkgen.base.common.registry.SerializerAccess;
import com.misanthropy.fastchunkgen.rewrites.chunk_serializer.common.GcFreeChunk;

public class TheMod {

    public static void init() {
        if (ModuleEntryPoint.enabled) {
            SerializerAccess.registerSerializer(GcFreeChunk::serialize);
        }
    }
}
