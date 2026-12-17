package com.alonediamond.playercontrolpp.config;

import fi.dy.masa.malilib.util.StringUtils;
import net.minecraft.world.level.block.state.BlockState;

/** 原样核对、接受相同方块的任意状态、仅向空气位补方块。 */
public enum BuildMatchMode implements ConfigChoice {
    STRICT("strict"), SAME_BLOCK("same_block"), KEEP_EXISTING("keep_existing");

    private final String id;

    BuildMatchMode(String id) { this.id = id; }

    public boolean matches(BlockState actual, BlockState expected) {
        if (actual.equals(expected) || actual.isAir() && expected.isAir()) return true;
        return switch (this) {
            case STRICT -> false;
            case SAME_BLOCK -> actual.getBlock() == expected.getBlock();
            case KEEP_EXISTING -> !actual.isAir();
        };
    }

    @Override public String getStringValue() { return id; }

    @Override public String getDisplayName() {
        return StringUtils.translate("playercontrolpp.config.baritone.match." + id);
    }

    @Override
    public BuildMatchMode[] choices() { return values(); }
}
