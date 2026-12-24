package com.alonediamond.playercontrolpp.gui;

import com.alonediamond.playercontrolpp.util.PinyinTableRegression;
import com.alonediamond.playercontrolpp.util.PinyinTextSearch;
import com.alonediamond.playercontrolpp.gui.PlayerControlppConfigGui.ConfigGuiTab;
import fi.dy.masa.malilib.config.IConfigBase;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 配置名与英文键共用搜索规则的无窗口回归。 */
public final class ConfigSearchRegression {
    private ConfigSearchRegression() {}

    /** “全部”应只展示一次，跨页重复也会让热键和秒数包装出现两个编辑入口。 */
    public static Set<String> visibleKeys() {
        Set<String> keys = new HashSet<>();
        addUnique(keys, ConfigSections.HOTKEYS);
        addUnique(keys, ConfigSections.SETTINGS);
        addUnique(keys, ConfigSections.RECORDING);
        for (ConfigGuiTab tab : ConfigGuiTab.values()) {
            List<ConfigSections.Section> sections = ConfigSections.forTab(tab);
            if (sections.isEmpty()) continue;
            ConfigSections.Section all = sections.getLast();
            check(all.key().equals("all"), "分组页末项提供全部配置");
            addUnique(keys, all.options());
        }
        return keys;
    }

    private static void addUnique(Set<String> keys, List<IConfigBase> options) {
        for (IConfigBase option : options) {
            check(keys.add(option.getName()), "重复的配置入口 " + option.getName());
        }
    }

    public static void main(String[] args) {
        System.out.println("config search regression: " + run() + " checks");
    }

    public static int run() {
        PinyinTableRegression.verify();
        PinyinTextSearch search = new PinyinTextSearch();
        String label = "备货：矿物搜索半径";
        String key = "miningSearchRadius";
        check(search.matches("矿物", label, key), "中文包含");
        check(search.matches("kuangwu", label, key), "全拼包含");
        check(search.matches("bhkwssbj", label, key), "首字母包含");
        check(search.matches("SEARCHRADIUS", label, key), "英文键忽略大小写");
        check(search.matches("none|kuangwu", label, key), "malilib 或条件");
        check(!search.matches("stone", label, key), "不相关词不命中");
        check(search.matches("lv", "绿", null), "ü 使用 v");
        check(search.matches("ZHONG", "重", null), "多音字使用原首音");
        check(!search.matches("chong", "重", null), "多音字不扩展其他音");
        check(search.matches("lingA2", "〇-A2", null), "混合数字、字母和汉字");
        check(search.matches(" | - ", null, null), "仅分隔符不筛选");
        check(search.matches("lv", "绿", null), "切回旧查询时复用已转写的名称");
        check(!search.matches("lv", "矿", null), "相同查询不串用其他显示名");
        return 14;
    }

    private static void check(boolean result, String caseName) {
        if (!result) throw new AssertionError(caseName);
    }
}
