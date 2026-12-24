package com.alonediamond.playercontrolpp.config.choice;

/**
 * 自动合成去哪里拿工作台 / 切石机。
 */
public enum CraftStationSource implements ConfigChoice {
    /** 先试物品栏（QuickShulker），不行再用记录的世界坐标。 */
    AUTO("playercontrolpp.config.baritone.craft_station.auto"),
    /** 只用物品栏里的工作站（需要 QuickShulker）。 */
    INVENTORY("playercontrolpp.config.baritone.craft_station.inventory"),
    /** 只寻路到记录的世界坐标（不需要 QuickShulker）。 */
    WORLD("playercontrolpp.config.baritone.craft_station.world");

    // 旧配置把完整的翻译前缀写入磁盘，必须原样读写。
    private final String id;

    CraftStationSource(String id) { this.id = id; }

    @Override
    public String getStringValue() { return id; }

    @Override
    public String translationKey() { return id + ".display_name"; }

    @Override
    public CraftStationSource[] choices() { return values(); }
}
