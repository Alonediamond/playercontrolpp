package com.alonediamond.playercontrolpp.config;

import fi.dy.masa.malilib.util.StringUtils;

/** 一键建造续料的容器位置来源。 */
public enum RestockContainerSource implements ConfigChoice {
    MARKED("marked", "playercontrolpp.config.baritone.restock_container_source.marked.display_name"),
    CHEST_TRACKER("chest_tracker", "playercontrolpp.config.baritone.restock_container_source.chest_tracker.display_name");

    private final String configKey;
    private final String translationKey;

    RestockContainerSource(String configKey, String translationKey) {
        this.configKey = configKey;
        this.translationKey = translationKey;
    }

    @Override
    public String getStringValue() { return configKey; }

    @Override
    public String getDisplayName() { return StringUtils.translate(translationKey); }

    @Override
    public RestockContainerSource[] choices() { return values(); }
}
