package com.alonediamond.playercontrolpp.config.choice;

/** 建造按当前 Y 层推进的方向。 */
public enum BuildLayerMode implements ConfigChoice {
    OFF("off"),
    UP("up"),
    DOWN("down");

    private final String id;

    BuildLayerMode(String id) { this.id = id; }

    @Override
    public String getStringValue() { return id; }

    @Override
    public String translationKey() { return ConfigChoice.labelKey("build_layer_mode", id); }

    @Override
    public BuildLayerMode[] choices() { return values(); }
}
