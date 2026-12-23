package com.misanthropy.fastchunkgen.base.common;

import com.llamalad7.mixinextras.MixinExtrasBootstrap;
import com.misanthropy.fastchunkgen.base.common.config.ConfigSystem;
import org.objectweb.asm.tree.ClassNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Set;

public class ModuleMixinPlugin implements IMixinConfigPlugin {

    static final Logger LOGGER = LoggerFactory.getLogger("FastChunkGen Modules Manager");

    private boolean isEnabled = true;
    private int groupStart;

    @Override
    public void onLoad(String mixinPackage) {
        MixinExtrasBootstrap.init();
        LOGGER.info("Initializing {}", mixinPackage);
        this.groupStart = mixinPackage.length() + 1;
        final String entryPoint = mixinPackage.substring(0, mixinPackage.lastIndexOf('.')) + ".ModuleEntryPoint";
        try {
            final Field enabled = Class.forName(entryPoint).getDeclaredField("enabled");
            enabled.setAccessible(true);
            this.isEnabled = enabled.getBoolean(null);
        } catch (Throwable t) {
            LOGGER.warn("Error loading module entrypoint: {}", entryPoint, t);
            ConfigSystem.keepUnknownKeys();
        }
        if (!this.isEnabled) {
            LOGGER.info("Disabling {}", mixinPackage);
        }
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public final boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (!this.isEnabled) return false;
        final int groupEnd = mixinClassName.lastIndexOf('.');
        final String group = groupEnd > this.groupStart ? mixinClassName.substring(this.groupStart, groupEnd) : "";
        return isMixinEnabled(group, mixinClassName.substring(groupEnd + 1), targetClassName);
    }

    protected boolean isMixinEnabled(String group, String mixinName, String targetClassName) {
        return true;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {

    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {

    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {

    }
}
