package com.alonediamond.playercontrolpp.config.choice;

import fi.dy.masa.malilib.config.IConfigOptionListEntry;
import fi.dy.masa.malilib.util.StringUtils;

/** 枚举声明顺序就是界面轮换顺序。旧配置遇到未知值时沿用各枚举的第一项。 */
public interface ConfigChoice extends IConfigOptionListEntry {
    int ordinal();
    ConfigChoice[] choices();
    String translationKey();

    static String labelKey(String group, String id) {
        return "playercontrolpp.config.baritone." + group + "." + id + ".display_name";
    }

    @Override
    default String getDisplayName() {
        return StringUtils.translate(translationKey());
    }

    @Override
    default ConfigChoice cycle(boolean forward) {
        ConfigChoice[] values = choices();
        int direction = forward ? 1 : -1;
        return values[Math.floorMod(ordinal() + direction, values.length)];
    }

    @Override
    default ConfigChoice fromString(String value) {
        ConfigChoice[] values = choices();
        for (ConfigChoice choice : values) {
            if (choice.getStringValue().equals(value)) return choice;
        }
        return values[0];
    }
}
