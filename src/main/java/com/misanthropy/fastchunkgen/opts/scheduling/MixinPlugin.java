package com.misanthropy.fastchunkgen.opts.scheduling;

import com.misanthropy.fastchunkgen.base.common.ModuleMixinPlugin;
import com.misanthropy.fastchunkgen.opts.scheduling.common.Config;

public class MixinPlugin extends ModuleMixinPlugin {

    @Override
    protected boolean isMixinEnabled(String group, String mixinName, String targetClassName) {
        return switch (group) {
            case "idle_tasks.autosave.disable_vanilla_mid_tick_autosave" -> Config.autoSaveMode.disableVanillaMidTickAutoSave;
            case "idle_tasks.autosave.enhanced_autosave" -> Config.autoSaveMode.enableEnhancedAutoSave;
            case "mid_tick_chunk_tasks" -> Config.midTickChunkTasksInterval > 0;
            default -> true;
        };
    }
}
