package com.alonediamond.playercontrolpp.config;

import com.alonediamond.playercontrolpp.config.choice.BuildLayerMode;
import com.alonediamond.playercontrolpp.config.choice.BuildMatchMode;
import com.alonediamond.playercontrolpp.config.choice.ConfigChoice;
import com.alonediamond.playercontrolpp.config.choice.CraftStationSource;
import com.alonediamond.playercontrolpp.config.choice.MaterialSource;
import com.alonediamond.playercontrolpp.config.choice.RawMaterialMode;
import com.alonediamond.playercontrolpp.config.choice.RestockContainerSource;
import com.alonediamond.playercontrolpp.config.choice.StorageMode;
import com.alonediamond.playercontrolpp.gui.ConfigSearchRegression;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import fi.dy.masa.malilib.gui.config.registry.ConfigScreenRegistry;
import fi.dy.masa.malilib.util.data.ModInfo;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

/** 只在内存中读写，防止界面分组、热键和秒数代理意外改变磁盘格式。 */
public final class ConfigRegistrationRegression {
    private ConfigRegistrationRegression() {}

    public static int run() throws IOException {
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
            return 8 + checkChoiceCompatibility();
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

    private static int checkChoiceCompatibility() throws IOException {
        Set<String> labels = translatedKeys("zh_cn");
        labels.retainAll(translatedKeys("en_us"));
        int checks = checkChoices(labels, BuildLayerMode.OFF, "build_layer_mode", "off", "up", "down");
        checks += checkChoices(labels, BuildMatchMode.STRICT, "match", "strict", "same_block", "keep_existing");
        checks += checkChoices(labels, CraftStationSource.AUTO, "craft_station", "auto", "inventory", "world");
        checks += checkChoices(labels, StorageMode.SIMULATE, "storage_mode", "simulate", "quickshulker");
        checks += checkChoices(labels, MaterialSource.LITEMATICA, "material_source", "litematica", "litematlist");
        checks += checkChoices(labels, RawMaterialMode.DISABLED, "raw_material_mode",
                "disabled", "cache_only", "world_search");
        checks += checkChoices(labels, RestockContainerSource.MARKED, "restock_container_source",
                "marked", "chest_tracker");
        return checks;
    }

    private static Set<String> translatedKeys(String language) throws IOException {
        String path = "/assets/playercontrolpp/lang/" + language + ".json";
        try (InputStream input = ConfigRegistrationRegression.class.getResourceAsStream(path)) {
            if (input == null) throw new IOException("找不到语言文件 " + path);
            JsonObject text = JsonParser.parseReader(new InputStreamReader(input, StandardCharsets.UTF_8))
                    .getAsJsonObject();
            Set<String> keys = new HashSet<>();
            for (String key : text.keySet()) {
                if (!text.get(key).getAsString().isBlank()) keys.add(key);
            }
            return keys;
        }
    }

    private static int checkChoices(Set<String> labels, ConfigChoice first, String group, String... ids) {
        ConfigChoice[] choices = first.choices();
        check(choices.length == ids.length, group + " 选项数量");
        check(first.fromString("unknown") == first, "未知配置回到原默认项");
        check(first.cycle(false) == choices[choices.length - 1], "反向循环到末尾");
        ConfigChoice current = first;
        for (int i = 0; i < choices.length; i++) {
            ConfigChoice choice = choices[i];
            String fullKey = "playercontrolpp.config.baritone." + group + "." + ids[i];
            String stored = choice instanceof CraftStationSource || choice instanceof StorageMode ? fullKey : ids[i];
            String label = choice instanceof BuildMatchMode ? fullKey : fullKey + ".display_name";
            check(stored.equals(choice.getStringValue()) && first.fromString(stored) == choice && current == choice,
                    "旧存储值及轮换顺序 " + stored);
            check(label.equals(choice.translationKey()) && labels.contains(label), "中英文枚举译名 " + label);
            current = current.cycle(true);
        }
        check(current == first, "正向循环回到首项");
        return choices.length * 2 + 4;
    }

    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }
}
