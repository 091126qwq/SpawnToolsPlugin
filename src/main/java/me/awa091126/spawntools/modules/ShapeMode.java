package me.awa091126.spawntools.modules;

import me.matl114.managers.config.ConfigEnum;

public enum ShapeMode implements ConfigEnum {
    LINE,
    SIDE,
    BOTH;

    @Override
    public String getConfigEnumType() {
        return "shape_mode";
    }
}
