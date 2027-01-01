package me.awa091126.spawntools;

import me.awa091126.spawntools.modules.*;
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
    public static Config AUTOPORTAL_CONFIG;
    public static Config GRIMGHOSTBLOCK_CONFIG;

    @Override
    public void onConfigBootstrap() {
        LAVACASTER_CONFIG = ConfigLoader.loadRuntimeConfig("lavacaster.yml", "LavaCaster").markForSave();
        registerConfig(LAVACASTER_CONFIG);
        AUTOPORTAL_CONFIG = ConfigLoader.loadRuntimeConfig("autoportal.yml", "AutoPortal").markForSave();
        registerConfig(AUTOPORTAL_CONFIG);
        GRIMGHOSTBLOCK_CONFIG = ConfigLoader.loadRuntimeConfig("grimghostblock.yml", "GrimGhostBlock").markForSave();
        registerConfig(GRIMGHOSTBLOCK_CONFIG);
    }

    @Override
    public void onListenerBootstrap() {}

    @Override
    public void onModuleBootstrap() {
        ModuleGroup group = new ModuleGroup("SpawnTools");
        group.registerFactories(manager -> new LavaCaster().register(manager));
        group.registerFactories(manager -> new AutoPortal().register(manager));
        group.registerFactories(manager -> new GrimGhostBlock().register(manager));
        registerModuleGroup(group);
    }

    @Override
    public void postInitialize() {}

    @Override
    public ModVersion getMinimumVersion() {
        return ModVersion.parse("1.2.3.1");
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
