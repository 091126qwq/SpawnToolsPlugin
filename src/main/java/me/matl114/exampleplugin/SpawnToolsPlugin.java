package me.matl114.exampleplugin;

import me.matl114.exampleplugin.modules.LavaCaster;
import me.matl114.hacks.api.ModuleGroup;
import me.matl114.managers.config.Config;
import me.matl114.managers.config.ConfigLoader;
import me.matl114.plugins.SlimefunHelperPlugin;
import me.matl114.versioned.ModVersion;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;

public final class SpawnToolsPlugin implements SlimefunHelperPlugin {
    public static final String MOD_ID = "spawntoolsplugin";
    public static Config LAVACASTER_CONFIG;

    @Override
    public void onConfigBootstrap() {
        LAVACASTER_CONFIG = ConfigLoader.loadRuntimeConfig("lavacaster.yml", "LavaCaster").markForSave();
        registerConfig(LAVACASTER_CONFIG);
    }

    @Override
    public void onListenerBootstrap() {}

    @Override
    public void onModuleBootstrap() {
        ModuleGroup group = new ModuleGroup("SpawnTools");
        group.registerFactories(manager -> new LavaCaster().register(manager));
        registerModuleGroup(group);
    }

    @Override
    public void postInitialize() {}

    @Override
    public ModVersion getMinimumVersion() {
        return ModVersion.parse("1.2.1.1");
    }

    @Override
    public String getPluginId() {
        return MOD_ID;
    }

    @Override
    public ModContainer getContainer() {
        return FabricLoader.getInstance()
                .getModContainer(MOD_ID)
                .orElseThrow(() -> new IllegalStateException("SpawnTools plugin mod container not found."));
    }
}
