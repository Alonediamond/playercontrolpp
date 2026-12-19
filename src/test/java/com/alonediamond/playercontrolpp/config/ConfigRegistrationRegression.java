package com.alonediamond.playercontrolpp.config;

import com.alonediamond.playercontrolpp.gui.ConfigSearchRegression;
import com.google.gson.JsonObject;
import fi.dy.masa.malilib.gui.config.registry.ConfigScreenRegistry;
import fi.dy.masa.malilib.util.data.ModInfo;

import java.util.HashSet;
import java.util.Set;

/** 只在内存中读写，防止界面分组、热键和秒数代理意外改变磁盘格式。 */
public final class ConfigRegistrationRegression {
    private ConfigRegistrationRegression() {}

    public static int run() {
        checkConfigSwitcher();
        JsonObject original = Configs.writeOptions();
        try {
            checkVisibleKeys(original);
            check(original.getAsJsonObject("Hotkeys").size() == 16, "热键完整且不重复");
            check(original.getAsJsonObject("RestockSettings").has("markedContainers"), "续料旧分类");
            check(original.getAsJsonObject("HighlightSettings").has("markTicks"), "标记高亮仍用 tick");
            JsonObject changed = original.deepCopy();
            JsonObject gathering = changed.getAsJsonObject("BaritoneSettings");
            gathering.addProperty("solverWholeWaitSeconds", 4);
            gathering.addProperty("miningStallTicks", 101);
            Configs.readOptions(changed);
            check(Configs.BaritoneSettings.SOLVER_WHOLE_WAIT_SECONDS.getIntegerValue() == 4, "旧求解配置可读");
            check(Configs.BaritoneSettings.MINING_STALL_SECONDS.getDoubleValue() == 5.05, "秒数编辑共用原 tick 值");
            check(changed.equals(Configs.writeOptions()), "重新保存保留分类、类型与数值");
            int checks = 8;
            for (ConfigChoice first : new ConfigChoice[] {
                    BuildLayerMode.OFF, BuildMatchMode.STRICT, CraftStationSource.AUTO, StorageMode.SIMULATE,
                    MaterialSource.LITEMATICA, RawMaterialMode.DISABLED, RestockContainerSource.MARKED }) {
                checks += checkChoices(first);
            }
            return checks;
        } finally {
            Configs.readOptions(original);
        }
    }

    private static void checkConfigSwitcher() {
        ConfigScreenRegistry screens = new ConfigScreenRegistry();
        InitHandler.registerConfigScreen(screens);
        ModInfo expected = new ModInfo("playercontrolpp", "PlayerControl++");
        check(screens.getAllModsWithConfigScreens().size() == 1
                && screens.getConfigScreenFactoryFor(expected) != null, "首次打开配置前即可从 MaLiLib 切换到本模组");
    }

    private static void checkVisibleKeys(JsonObject root) {
        Set<String> expected = new HashSet<>();
        for (String group : root.keySet()) {
            if (!group.equals("configVersion")) expected.addAll(root.getAsJsonObject(group).keySet());
        }
        // 这七个列表通过位置管理编辑，不出现在普通配置页。
        expected.removeAll(Set.of("containerBlacklist", "boxSupplyPositions", "deliveryPositions",
                "craftingTablePositions", "stonecutterPositions", "markedContainers", "markWorldNames"));
        check(expected.equals(ConfigSearchRegression.visibleKeys()), "界面入口与磁盘选项一一对应");
    }

    private static int checkChoices(ConfigChoice first) {
        ConfigChoice[] choices = first.choices();
        check(first.fromString("unknown") == first, "未知配置回到原默认项");
        check(first.cycle(false) == choices[choices.length - 1], "反向循环到末尾");
        ConfigChoice current = first;
        for (ConfigChoice choice : choices) {
            check(first.fromString(choice.getStringValue()) == choice && current == choice, "枚举顺序和存储值一致");
            current = current.cycle(true);
        }
        check(current == first, "正向循环回到首项");
        return choices.length + 3;
    }

    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }
}
