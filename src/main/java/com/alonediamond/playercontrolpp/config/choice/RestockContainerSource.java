package com.alonediamond.playercontrolpp.config.choice;

/** 一键建造续料的容器位置来源。 */
public enum RestockContainerSource implements ConfigChoice {
    MARKED("marked"),
    CHEST_TRACKER("chest_tracker");

    private final String id;

    RestockContainerSource(String id) { this.id = id; }

    @Override
    public String getStringValue() { return id; }

    @Override
    public String translationKey() { return ConfigChoice.labelKey("restock_container_source", id); }

    @Override
    public RestockContainerSource[] choices() { return values(); }
}
