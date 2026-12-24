package com.alonediamond.playercontrolpp.config;

import com.alonediamond.playercontrolpp.Playercontrolpp;
import com.alonediamond.playercontrolpp.compat.MaLiLibCompat;
import com.alonediamond.playercontrolpp.config.choice.BuildLayerMode;
import com.alonediamond.playercontrolpp.config.choice.BuildMatchMode;
import com.alonediamond.playercontrolpp.config.choice.CraftStationSource;
import com.alonediamond.playercontrolpp.config.choice.MaterialSource;
import com.alonediamond.playercontrolpp.config.choice.RawMaterialMode;
import com.alonediamond.playercontrolpp.config.choice.RestockContainerSource;
import com.alonediamond.playercontrolpp.config.choice.StorageMode;
import com.alonediamond.playercontrolpp.feature.automaterial.ScopedBlockMarks;
import com.alonediamond.playercontrolpp.route.RouteManager;
import com.alonediamond.playercontrolpp.util.ModLog;
import com.google.common.collect.ImmutableList;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import fi.dy.masa.malilib.config.ConfigUtils;
import fi.dy.masa.malilib.config.IConfigHandler;
import fi.dy.masa.malilib.config.options.ConfigBoolean;
import fi.dy.masa.malilib.config.options.ConfigColor;
import fi.dy.masa.malilib.config.options.ConfigHotkey;
import fi.dy.masa.malilib.config.options.ConfigInteger;
import fi.dy.masa.malilib.config.options.ConfigOptionList;
import fi.dy.masa.malilib.config.options.ConfigStringList;
import fi.dy.masa.malilib.hotkeys.IHotkey;
import fi.dy.masa.malilib.hotkeys.KeybindSettings;

import net.minecraft.world.item.DyeColor;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public final class Configs implements IConfigHandler {

    private static final String CONFIG_FILE_NAME = "playercontrolpp.json";
    private static final int CONFIG_VERSION = 1;
    private static final String HOTKEY_CATEGORY = "Hotkeys";
    private static final ImmutableList<String> ALL_SHULKER_BOX_IDS = allShulkerBoxIds();

    private static ImmutableList<String> allShulkerBoxIds() {
        ImmutableList.Builder<String> builder = ImmutableList.builder();
        builder.add("minecraft:shulker_box");
        for (DyeColor color : DyeColor.values()) {
            builder.add("minecraft:" + color.getSerializedName() + "_shulker_box");
        }
        return builder.build();
    }

    public static final class Hotkeys {
        private static final ImmutableList.Builder<IHotkey> KEYS = ImmutableList.builder();

        public static final ConfigHotkey OPEN_CONFIG_GUI = hotkey("openConfigGui", "P,C");
        public static final ConfigHotkey AUTO_FORWARD = hotkey("autoForward");
        public static final ConfigHotkey QUICK_TURN = hotkey("quickTurn");
        public static final ConfigHotkey RECORDING_TOGGLE = hotkey("recordingToggle");
        public static final ConfigHotkey BARITONE_AUTO_GATHER = hotkey("baritoneAutoGather");
        public static final ConfigHotkey AUTO_CACHE_NEARBY_CONTAINERS = hotkey("autoCacheNearbyContainers");
        public static final ConfigHotkey CACHE_SCHEMATIC_SELECTION_CONTAINERS =
                hotkey("cacheSchematicSelectionContainers");
        public static final ConfigHotkey WATER_FILL_TOGGLE = hotkey("waterFillToggle");
        public static final ConfigHotkey MARK_CONTAINER = hotkey("markContainer");
        public static final ConfigHotkey ONE_CLICK_BUILD_RESTOCK = hotkey("oneClickBuildRestock");
        public static final ConfigHotkey MARK_CRAFTING_TABLE = hotkey("markCraftingTable");
        public static final ConfigHotkey MARK_STONECUTTER = hotkey("markStonecutter");
        public static final ConfigHotkey MARK_BLACKLIST = hotkey("markBlacklist");
        public static final ConfigHotkey BLACKLIST_SELECTION = hotkey("blacklistSelection");
        public static final ConfigHotkey MARK_BOX_SUPPLY = hotkey("markBoxSupply");
        public static final ConfigHotkey MARK_DELIVERY = hotkey("markDelivery");

        public static final ImmutableList<IHotkey> HOTKEY_LIST = KEYS.build();

        private static ConfigHotkey hotkey(String name) {
            return hotkey(name, "");
        }

        private static ConfigHotkey hotkey(String name, String binding) {
            ConfigHotkey key = new ConfigHotkey(name, binding, KeybindSettings.PRESS_ALLOWEXTRA)
                    .apply(Playercontrolpp.MOD_ID + ".config.hotkeys");
            KEYS.add(key);
            return key;
        }

        private Hotkeys() {}
    }

    public static final class Settings {
        private static final ConfigGroup GROUP = new ConfigGroup("Settings", "settings");

        public static final ConfigInteger TURN_ANGLE = GROUP.integer("turnAngle", 180, 0, 360);
        public static final ConfigInteger CACHE_DELAY = GROUP.integer("cacheDelay", 1, 0, 200);
        public static final ConfigInteger WATER_FILL_SCAN_RADIUS = GROUP.integer("waterFillScanRadius", 5, 0, 5);
        public static final ConfigInteger WATER_FILL_OPERATION_DELAY =
                GROUP.integer("waterFillOperationDelay", 1, 1, 200);

        // 回放位置校正与右键使用可能改变世界或玩家位置，均需显式开启。
        public static final ConfigBoolean PLAYBACK_POSITION_CORRECTION =
                GROUP.toggle("playbackPositionCorrection", false);
        public static final ConfigBoolean RECORD_MOVEMENT = GROUP.toggle("recordingCaptureMovement", true);
        public static final ConfigBoolean RECORD_LOOK = GROUP.toggle("recordingCaptureLook", true);
        public static final ConfigBoolean RECORD_ATTACK = GROUP.toggle("recordingCaptureAttack", true);
        public static final ConfigBoolean RECORD_USE = GROUP.toggle("recordingCaptureUse", false);
        public static final ConfigBoolean RECORD_DROP = GROUP.toggle("recordingCaptureDrop", false);
        public static final ConfigBoolean RECORD_HOTBAR = GROUP.toggle("recordingCaptureHotbar", true);
        public static final ConfigBoolean RECORD_CHAT = GROUP.toggle("recordingCaptureChat", false);

        private Settings() {}
    }

    public static final class BaritoneSettings {
        private static final ConfigGroup GROUP = new ConfigGroup("BaritoneSettings", "baritone");

        // 磁盘顺序与旧配置保持一致。交互延迟均为 tick。
        public static final ConfigOptionList MATERIAL_LIST_SOURCE =
                GROUP.choice("materialListSource", MaterialSource.LITEMATICA);
        public static final ConfigInteger CLICK_COOLDOWN = GROUP.integer("clickCooldown", 1, 0, 60);
        public static final ConfigInteger INTRA_CONTAINER_CLICK_DELAY =
                GROUP.integer("intraContainerClickDelay", 1, 0, 20);
        public static final ConfigInteger CONTAINER_CLOSE_DELAY = GROUP.integer("containerCloseDelay", 8, 0, 40);
        public static final ConfigInteger SHULKER_BOX_PRIORITY_THRESHOLD =
                GROUP.integer("shulkerBoxPriorityThreshold", 864, 64, 1728);
        public static final ConfigBoolean RECOGNIZE_MIXED_SHULKER_BOX =
                GROUP.toggle("recognizeMixedShulkerBox", false);
        public static final ConfigBoolean AUTO_STORE_TO_SHULKER = GROUP.toggle("autoStoreToShulker", false);
        public static final ConfigOptionList SHULKER_STORAGE_MODE =
                GROUP.choice("shulkerStorageMode", StorageMode.SIMULATE);
        public static final ConfigInteger SHULKER_PLACE_RADIUS = GROUP.integer("shulkerPlaceRadius", 3, 1, 5);
        public static final ConfigBoolean ALLOW_NUDGE_FOR_PLACEMENT = GROUP.toggle("allowNudgeForPlacement", true);

        public static final ConfigOptionList RAW_MATERIAL_CRAFT_MODE =
                GROUP.choice("rawMaterialCraftMode", RawMaterialMode.DISABLED);
        // -1 表示沿用 LitematList 的追溯深度。
        public static final ConfigInteger RAW_MATERIAL_MAX_DEPTH = GROUP.integer("rawMaterialMaxDepth", -1, -1, 10);
        public static final ConfigInteger MINING_STALL_TICKS = GROUP.integer("miningStallTicks", 200, 40, 3600);
        public static final SecondsConfigOption MINING_STALL_SECONDS = GROUP.seconds(MINING_STALL_TICKS);
        public static final ConfigOptionList CRAFT_STATION_SOURCE =
                GROUP.choice("craftStationSource", CraftStationSource.AUTO);
        public static final ConfigStringList CRAFTING_TABLE_POSITIONS = GROUP.strings("craftingTablePositions");
        public static final ConfigStringList STONECUTTER_POSITIONS = GROUP.strings("stonecutterPositions");
        public static final ConfigBoolean ENABLE_GLOBAL_IGNORE = GROUP.toggle("enableGlobalIgnore", false);
        public static final ConfigStringList GLOBAL_IGNORE_LIST =
                GROUP.strings("globalIgnoreList", withWaterBucket(ALL_SHULKER_BOX_IDS));

        // 早期高亮字段仍在本分类读写。
        public static final ConfigBoolean GATHER_TARGET_HIGHLIGHT = GROUP.toggle("gatherTargetHighlight", true);
        public static final ConfigColor GATHER_TARGET_COLOR = GROUP.color("gatherTargetColor", "#00BFFF");
        public static final ConfigInteger GATHER_TARGET_OPACITY = GROUP.integer("gatherTargetOpacity", 35, 0, 100);
        public static final ConfigInteger MINING_SEARCH_RADIUS = GROUP.integer("miningSearchRadius", 64, 16, 256);
        public static final ConfigInteger MINING_ATTEMPT_TICKS =
                GROUP.integer("miningAttemptTicks", 1200, 100, 12000);
        public static final SecondsConfigOption MINING_ATTEMPT_SECONDS = GROUP.seconds(MINING_ATTEMPT_TICKS);

        // 快速窗口按节点数和毫秒限时，整单用秒，0 表示等待严格证优。
        public static final ConfigBoolean USE_SUPPLY_SOLVER = GROUP.toggle("useSupplySolver", false);
        public static final ConfigBoolean SOLVE_WHOLE_LIST = GROUP.toggle("solveWholeList", false);
        public static final ConfigBoolean SOLVER_FEWEST_OPERATIONS = GROUP.toggle("solverFewestOperations", false);
        public static final ConfigStringList SOLVER_PREFER_KEEPING = GROUP.strings("solverPreferKeeping");
        public static final ConfigInteger SOLVER_WINDOW_NODES =
                GROUP.integer("solverWindowNodes", 120_000, 1_000, 2_000_000);
        public static final ConfigInteger SOLVER_WINDOW_MILLIS =
                GROUP.integer("solverWindowMillis", 500, 25, 10_000);
        public static final int DEFAULT_SOLVER_PLACEMENT = 32;
        public static final ConfigInteger SOLVER_PLACEMENT_LIMIT =
                GROUP.integer("solverPlacementLimit", DEFAULT_SOLVER_PLACEMENT, 1, 64);
        public static final ConfigStringList SOLVER_STOCK_FLOORS = GROUP.strings("solverStockFloors");
        public static final ConfigBoolean SOLVER_PREFER_FINISHED = GROUP.toggle("solverPreferFinished", true);
        public static final ConfigInteger SOLVER_WHOLE_WAIT_SECONDS =
                GROUP.integer("solverWholeWaitSeconds", 45, 0, 60);
        public static final ConfigBoolean PROTECT_GATHER_PATH = GROUP.toggle("protectGatherPath", false);
        public static final ConfigBoolean FETCH_EMPTY_BOXES = GROUP.toggle("fetchEmptyBoxes", false);
        public static final ConfigBoolean AUTO_DELIVER = GROUP.toggle("autoDeliver", false);
        public static final ConfigBoolean HIGHLIGHT_THROUGH_WALLS = GROUP.toggle("highlightThroughWalls", false);
        public static final ConfigBoolean HIGHLIGHT_BLACKLIST = GROUP.toggle("highlightBlacklist", false);
        public static final ConfigInteger TARGET_LINGER_TICKS = GROUP.integer("targetLingerTicks", 20, 0, 400);
        public static final SecondsConfigOption TARGET_LINGER_SECONDS = GROUP.seconds(TARGET_LINGER_TICKS);

        // 位置目录独立编辑这些字段，不直接展示原始字符串列表。
        public static final ConfigStringList BLACKLIST = GROUP.strings("containerBlacklist");
        public static final ConfigStringList BOX_SUPPLY = GROUP.strings("boxSupplyPositions");
        public static final ConfigStringList DELIVERY = GROUP.strings("deliveryPositions");
        public static final ConfigStringList MARK_WORLD_NAMES = GROUP.strings("markWorldNames");
        public static final ConfigBoolean FOLLOW_SHULKER_DROP = GROUP.toggle("followShulkerDrop", true);

        private BaritoneSettings() {}
    }

    public static final class CacheNearbySettings {
        private static final ConfigGroup GROUP = new ConfigGroup("CacheNearbySettings", "cache_nearby");

        public static final ConfigStringList CONTAINER_WHITELIST =
                GROUP.strings("containerWhitelist", defaultContainerWhitelist());
        public static final ConfigInteger UNCACHED_HIGHLIGHT_TICKS =
                GROUP.integer("uncachedHighlightTicks", 100, 0, 600);
        public static final SecondsConfigOption UNCACHED_HIGHLIGHT_SECONDS = GROUP.seconds(UNCACHED_HIGHLIGHT_TICKS);

        private CacheNearbySettings() {}
    }

    public static final class Restocks {
        private static final ConfigGroup GROUP = new ConfigGroup("RestockSettings", "baritone");

        // 续料沿用 Baritone 的翻译前缀和独立的 RestockSettings 磁盘分类。
        public static final ConfigOptionList RESTOCK_CONTAINER_SOURCE =
                GROUP.choice("restockContainerSource", RestockContainerSource.MARKED);
        public static final ConfigBoolean RESTOCK_SHULKER_MODE = GROUP.toggle("restockShulkerMode", false);
        public static final ConfigInteger RESTOCK_STACKS_PER_ITEM = GROUP.integer("restockStacksPerItem", 8, 1, 36);
        public static final ConfigInteger RESTOCK_CONTAINER_MAX_DISTANCE =
                GROUP.integer("restockContainerMaxDistance", 0, 0, 1000);
        public static final ConfigStringList MARKED_CONTAINERS = GROUP.strings("markedContainers");
        public static final ConfigOptionList BUILD_LAYER_MODE = GROUP.choice("buildLayerMode", BuildLayerMode.OFF);
        public static final ConfigInteger BUILD_LAYER_STABLE_TICKS =
                GROUP.integer("buildLayerStableTicks", 20, 5, 200);
        public static final SecondsConfigOption BUILD_LAYER_STABLE_SECONDS = GROUP.seconds(BUILD_LAYER_STABLE_TICKS);
        public static final ConfigOptionList BUILD_MATCH_MODE =
                GROUP.choice("buildMatchMode", BuildMatchMode.STRICT);
        public static final ConfigBoolean DEFER_UNSUPPORTED = GROUP.toggle("deferUnsupported", false);

        private Restocks() {}
    }

    private static ImmutableList<String> withWaterBucket(List<String> ids) {
        return ImmutableList.<String>builder().add("minecraft:water_bucket").addAll(ids).build();
    }

    /** 所有带物品栏的原版方块，加全部颜色的潜影盒。 */
    private static ImmutableList<String> defaultContainerWhitelist() {
        return ImmutableList.<String>builder()
                .add("minecraft:chest",
                        "minecraft:trapped_chest",
                        "minecraft:ender_chest",
                        "minecraft:barrel",
                        "minecraft:hopper",
                        "minecraft:dispenser",
                        "minecraft:dropper",
                        "minecraft:furnace",
                        "minecraft:blast_furnace",
                        "minecraft:smoker",
                        "minecraft:brewing_stand")
                .addAll(ALL_SHULKER_BOX_IDS)
                .build();
    }

    // 同一份分类清单用于读取和保存。热键有专用格式，路径热键由 RouteManager 持久化。
    private static List<ConfigGroup> groups() {
        return List.of(Settings.GROUP, BaritoneSettings.GROUP, Restocks.GROUP,
                CacheNearbySettings.GROUP, HighlightSettings.GROUP);
    }

    @Override
    public void load() {
        Path configFile = MaLiLibCompat.configDirectory().resolve(CONFIG_FILE_NAME);
        if (!Files.exists(configFile) || Files.isDirectory(configFile)) return;

        JsonElement element = MaLiLibCompat.parseJsonFile(configFile);
        if (element == null || !element.isJsonObject()) {
            ModLog.warn("{} is not readable JSON; keeping default settings",
                    CONFIG_FILE_NAME);
            return;
        }

        JsonObject root = element.getAsJsonObject();
        int fileVersion = configVersion(root);
        if (fileVersion > CONFIG_VERSION) {
            ModLog.warn(
                    "{} was written by a newer version of the mod (config version {} > {}); "
                            + "unknown settings will be dropped on the next save",
                    CONFIG_FILE_NAME, fileVersion, CONFIG_VERSION);
        }

        readOptions(root);
        ScopedBlockMarks.invalidate();
    }

    private static int configVersion(JsonObject root) {
        JsonElement version = root.get("configVersion");
        if (version == null) return CONFIG_VERSION;
        if (version.isJsonPrimitive()) {
            try {
                return version.getAsInt();
            } catch (NumberFormatException ignored) {
                // 版本字段损坏时其余选项仍可能有效。
            }
        }
        ModLog.warn("Invalid configVersion in {}, using version {}", CONFIG_FILE_NAME, CONFIG_VERSION);
        return CONFIG_VERSION;
    }

    static void readOptions(JsonObject root) {
        for (ConfigGroup group : groups()) group.read(root);
        ConfigUtils.readHotkeys(root, HOTKEY_CATEGORY, Hotkeys.HOTKEY_LIST);
    }

    static JsonObject writeOptions() {
        JsonObject root = new JsonObject();
        root.addProperty("configVersion", CONFIG_VERSION);
        for (ConfigGroup group : groups()) group.write(root);
        ConfigUtils.writeHotkeys(root, HOTKEY_CATEGORY, Hotkeys.HOTKEY_LIST);
        return root;
    }

    public static void saveToFile() {
        Path dir = MaLiLibCompat.configDirectory();
        try {
            Files.createDirectories(dir);
        } catch (Exception e) {
            // 之后每次保存都会同样失败，所以说一次，而不是静默 return。
            ModLog.warn("Cannot create the config directory {}; settings will not persist",
                    dir, e);
            return;
        }
        MaLiLibCompat.writeJsonToFile(writeOptions(), dir.resolve(CONFIG_FILE_NAME));
    }

    @Override
    public void save() {
        saveToFile();
    }

    @Override
    public void onConfigsChanged() {
        saveToFile();
        // 路径热键与普通配置共用编辑页，但保存在各自的文件里。
        RouteManager.getInstance().saveRoutes();
    }
}
