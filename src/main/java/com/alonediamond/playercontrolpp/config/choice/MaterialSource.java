package com.alonediamond.playercontrolpp.config.choice;

/**
 * 自动投影材料备货读取哪份材料清单：跟随投影自己的信息HUD，还是跟随 LitematList 上传的清单。
 */
public enum MaterialSource implements ConfigChoice {
    LITEMATICA("litematica"),
    LITEMATLIST("litematlist");

    private final String id;

    MaterialSource(String id) { this.id = id; }

    @Override
    public String getStringValue() { return id; }

    @Override
    public String translationKey() { return ConfigChoice.labelKey("material_source", id); }

    @Override
    public MaterialSource[] choices() { return values(); }
}
