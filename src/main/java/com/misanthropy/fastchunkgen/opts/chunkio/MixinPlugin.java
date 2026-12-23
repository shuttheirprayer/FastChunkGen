package com.misanthropy.fastchunkgen.opts.chunkio;

import com.misanthropy.fastchunkgen.base.common.ModuleMixinPlugin;
import com.misanthropy.fastchunkgen.opts.chunkio.common.Config;

public class MixinPlugin extends ModuleMixinPlugin {

    @Override
    protected boolean isMixinEnabled(String group, String mixinName, String targetClassName) {
        return switch (group) {
            case "compression.modify_default_chunk_compression" -> Config.chunkStreamVersion != -1;
            case "skip_missing_external_chunk_delete" -> Config.skipMissingExternalChunkDelete;
            case "direct_block_states" -> Config.directBlockStateEncoding;
            default -> true;
        };
    }
}
