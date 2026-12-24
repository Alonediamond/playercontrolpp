package com.alonediamond.playercontrolpp.config.choice;

public enum StorageMode implements ConfigChoice {
    SIMULATE("playercontrolpp.config.baritone.storage_mode.simulate"),
    QUICKSHULKER("playercontrolpp.config.baritone.storage_mode.quickshulker");

    // 旧配置把完整的翻译前缀写入磁盘，必须原样读写。
    private final String id;

    StorageMode(String id) { this.id = id; }

    @Override
    public String getStringValue() { return id; }

    @Override
    public String translationKey() { return id + ".display_name"; }

    @Override
    public StorageMode[] choices() { return values(); }
}
