package com.alonediamond.playercontrolpp.config;

import fi.dy.masa.malilib.util.StringUtils;

public enum StorageMode implements ConfigChoice {
    SIMULATE("playercontrolpp.config.baritone.storage_mode.simulate",
            "playercontrolpp.config.baritone.storage_mode.simulate.display_name"),
    QUICKSHULKER("playercontrolpp.config.baritone.storage_mode.quickshulker",
            "playercontrolpp.config.baritone.storage_mode.quickshulker.display_name");

    private final String configKey;
    private final String translationKey;

    StorageMode(String configKey, String translationKey) {
        this.configKey = configKey;
        this.translationKey = translationKey;
    }

    @Override
    public String getStringValue() { return configKey; }

    @Override
    public String getDisplayName() { return StringUtils.translate(translationKey); }

    @Override
    public StorageMode[] choices() { return values(); }
}
