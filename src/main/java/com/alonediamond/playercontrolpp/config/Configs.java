package com.alonediamond.playercontrolpp.config;

import com.alonediamond.playercontrolpp.Playercontrolpp;
import com.alonediamond.playercontrolpp.compat.MaLiLibCompat;
import com.alonediamond.playercontrolpp.route.RouteManager;
import com.alonediamond.playercontrolpp.feature.automaterial.ScopedBlockMarks;

import com.google.common.collect.ImmutableList;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import fi.dy.masa.malilib.config.ConfigUtils;
import fi.dy.masa.malilib.config.IConfigBase;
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

public class Configs implements IConfigHandler {

    private static final String CONFIG_FILE_NAME = "playercontrolpp.json";

    /**
     * 磁盘格式改到需要迁移时就 +1。目前还没有需要迁移的东西；写入并检查这个版本号，
     * 是为了让来自更新版本的配置被显式标记出来，而不是被静默地读一半。
     */
    private static final int CONFIG_VERSION = 1;

    // malilib 的所有翻译键都由这些前缀推导，写错只会静默得到一个未翻译的选项而不是报错。
    // 每个前缀一个常量，所有地方都引用它。
    private static final String KEY_HOTKEYS = Playercontrolpp.MOD_ID + ".config.hotkeys";
    private static final String KEY_SETTINGS = Playercontrolpp.MOD_ID + ".config.settings";
    private static final String KEY_BARITONE = Playercontrolpp.MOD_ID + ".config.baritone";
    private static final String KEY_CACHE_NEARBY = Playercontrolpp.MOD_ID + ".config.cache_nearby";

    /**
     * 所有潜影盒物品 id：未染色的那个加每种染料色一个。
     *
     * <p>由 {@link DyeColor} 生成而不是手写两遍——下面两个列表早先各重复了同样的十七个 id，
     * 加一种颜色得记着两边都改。
     */
    private static final ImmutableList<String> ALL_SHULKER_BOX_IDS = allShulkerBoxIds();

    private static ImmutableList<String> allShulkerBoxIds() {
        ImmutableList.Builder<String> builder = ImmutableList.builder();
        builder.add("minecraft:shulker_box");
        for (DyeColor color : DyeColor.values()) {
            builder.add("minecraft:" + color.getSerializedName() + "_shulker_box");
        }
        return builder.build();
    }

    public static class Hotkeys {
        public static final ConfigHotkey OPEN_CONFIG_GUI = new ConfigHotkey(
                "openConfigGui", "P,C",
                KeybindSettings.PRESS_ALLOWEXTRA)
                .apply(KEY_HOTKEYS);

        public static final ConfigHotkey AUTO_FORWARD = new ConfigHotkey(
                "autoForward", "",
                KeybindSettings.PRESS_ALLOWEXTRA)
                .apply(KEY_HOTKEYS);

        public static final ConfigHotkey QUICK_TURN = new ConfigHotkey(
                "quickTurn", "",
                KeybindSettings.PRESS_ALLOWEXTRA)
                .apply(KEY_HOTKEYS);

        public static final ConfigHotkey RECORDING_TOGGLE = new ConfigHotkey(
                "recordingToggle", "",
                KeybindSettings.PRESS_ALLOWEXTRA)
                .apply(KEY_HOTKEYS);

        public static final ConfigHotkey BARITONE_AUTO_GATHER = new ConfigHotkey(
                "baritoneAutoGather", "",
                KeybindSettings.PRESS_ALLOWEXTRA)
                .apply(KEY_HOTKEYS);

        public static final ConfigHotkey AUTO_CACHE_NEARBY_CONTAINERS = new ConfigHotkey(
                "autoCacheNearbyContainers", "",
                KeybindSettings.PRESS_ALLOWEXTRA)
                .apply(KEY_HOTKEYS);

        public static final ConfigHotkey CACHE_SCHEMATIC_SELECTION_CONTAINERS = new ConfigHotkey(
                "cacheSchematicSelectionContainers", "",
                KeybindSettings.PRESS_ALLOWEXTRA)
                .apply(KEY_HOTKEYS);

        public static final ConfigHotkey WATER_FILL_TOGGLE = new ConfigHotkey(
                "waterFillToggle", "",
                KeybindSettings.PRESS_ALLOWEXTRA)
                .apply(KEY_HOTKEYS);

        public static final ConfigHotkey MARK_CONTAINER = new ConfigHotkey(
                "markContainer", "",
                KeybindSettings.PRESS_ALLOWEXTRA)
                .apply(KEY_HOTKEYS);

        public static final ConfigHotkey ONE_CLICK_BUILD_RESTOCK = new ConfigHotkey(
                "oneClickBuildRestock", "",
                KeybindSettings.PRESS_ALLOWEXTRA)
                .apply(KEY_HOTKEYS);

        /** 对着方块按下，记录该工作台坐标；再按同一个方块取消记录。 */
        public static final ConfigHotkey MARK_CRAFTING_TABLE = new ConfigHotkey(
                "markCraftingTable", "",
                KeybindSettings.PRESS_ALLOWEXTRA)
                .apply(KEY_HOTKEYS);

        /** 对着方块按下，记录该切石机坐标；再按同一个方块取消记录。 */
        public static final ConfigHotkey MARK_STONECUTTER = new ConfigHotkey(
                "markStonecutter", "",
                KeybindSettings.PRESS_ALLOWEXTRA)
                .apply(KEY_HOTKEYS);

        public static final ConfigHotkey MARK_BLACKLIST = new ConfigHotkey(
                "markBlacklist", "", KeybindSettings.PRESS_ALLOWEXTRA).apply(KEY_HOTKEYS);
        public static final ConfigHotkey BLACKLIST_SELECTION = new ConfigHotkey(
                "blacklistSelection", "", KeybindSettings.PRESS_ALLOWEXTRA).apply(KEY_HOTKEYS);
        public static final ConfigHotkey MARK_BOX_SUPPLY = new ConfigHotkey(
                "markBoxSupply", "", KeybindSettings.PRESS_ALLOWEXTRA).apply(KEY_HOTKEYS);
        public static final ConfigHotkey MARK_DELIVERY = new ConfigHotkey(
                "markDelivery", "", KeybindSettings.PRESS_ALLOWEXTRA).apply(KEY_HOTKEYS);

        /** 热键集合的唯一真源。 */
        public static final ImmutableList<IHotkey> HOTKEY_LIST = ImmutableList.of(
                OPEN_CONFIG_GUI, AUTO_FORWARD, QUICK_TURN, RECORDING_TOGGLE,
                BARITONE_AUTO_GATHER, AUTO_CACHE_NEARBY_CONTAINERS,
                CACHE_SCHEMATIC_SELECTION_CONTAINERS, WATER_FILL_TOGGLE, MARK_CONTAINER,
                ONE_CLICK_BUILD_RESTOCK, MARK_CRAFTING_TABLE, MARK_STONECUTTER,
                MARK_BLACKLIST, BLACKLIST_SELECTION, MARK_BOX_SUPPLY, MARK_DELIVERY);

        /** 同一批热键当普通配置看；由上面推导而来，两个列表不会走偏。 */
        public static final ImmutableList<IConfigBase> OPTIONS = ImmutableList.copyOf(HOTKEY_LIST);
    }

    public static class Settings {
        public static final ConfigInteger TURN_ANGLE = new ConfigInteger(
                "turnAngle", 180, 0, 360, false)
                .apply(KEY_SETTINGS);

        public static final ConfigInteger CACHE_DELAY = new ConfigInteger(
                "cacheDelay", 1, 0, 200, false)
                .apply(KEY_SETTINGS);

        public static final ConfigInteger WATER_FILL_SCAN_RADIUS = new ConfigInteger(
                "waterFillScanRadius", 5, 0, 5, false)
                .apply(KEY_SETTINGS);

        public static final ConfigInteger WATER_FILL_OPERATION_DELAY = new ConfigInteger(
                "waterFillOperationDelay", 1, 1, 200, false)
                .apply(KEY_SETTINGS);

        /**
         * 刻意默认关闭。回放复现的是输入而不是坐标，有些偏差属于正常；把客户端坐标拉回录制位置
         * 会与服务端权威位置矛盾，看起来像移动作弊。只在单人世界、或明确可接受的场合开启。
         */
        public static final ConfigBoolean PLAYBACK_POSITION_CORRECTION = new ConfigBoolean(
                "playbackPositionCorrection", false,
                "Teleport the player back onto the recorded path when playback drifts more than "
                        + "2 blocks. Off by default: it desyncs from the server's position and "
                        + "anti-cheat may read it as flying.")
                .apply(KEY_SETTINGS);

        public static final ConfigBoolean RECORD_DROP = new ConfigBoolean(
                "recordingCaptureDrop", false,
                "Record item drop actions (Q / Ctrl+Q) into the recording, and replay them. Only has an effect while Recording is on.").apply(KEY_SETTINGS);

        public static final ConfigBoolean RECORD_HOTBAR = new ConfigBoolean(
                "recordingCaptureHotbar", true,
                "Record hotbar selection (1-9 keys and the mouse wheel) and offhand swap (F) into the recording, and replay them. Only has an effect while Recording is on.").apply(KEY_SETTINGS);

        public static final ConfigBoolean RECORD_CHAT = new ConfigBoolean(
                "recordingCaptureChat", false,
                "Record sent chat messages and commands into the recording, and replay them. Only has an effect while Recording is on.").apply(KEY_SETTINGS);

        /**
         * 刻意默认关闭。按住右键（使用）在回放里会吃东西、格挡、放方块、开容器，
         * 副作用比左键大得多；要复现就显式打开。
         */
        public static final ConfigBoolean RECORD_USE = new ConfigBoolean(
                "recordingCaptureUse", false,
                "Record right-click / use (held) into the recording, and replay it. Off by default: replaying held use can eat, block, place blocks or open containers. Only has an effect while Recording is on.").apply(KEY_SETTINGS);

        public static final ConfigBoolean RECORD_ATTACK = new ConfigBoolean(
                "recordingCaptureAttack", true,
                "Record left-click / attack (held) into the recording, and replay it. Only has an effect while Recording is on.").apply(KEY_SETTINGS);

        public static final ConfigBoolean RECORD_MOVEMENT = new ConfigBoolean(
                "recordingCaptureMovement", true,
                "Record movement input (WASD, jump, sneak, sprint) into the recording, and replay it. Only has an effect while Recording is on.").apply(KEY_SETTINGS);

        public static final ConfigBoolean RECORD_LOOK = new ConfigBoolean(
                "recordingCaptureLook", true,
                "Record look angles (yaw/pitch) into the recording, and replay them. Only has an effect while Recording is on.").apply(KEY_SETTINGS);

        public static final ImmutableList<IConfigBase> RECORDING_OPTIONS = ImmutableList.of(
                RECORD_MOVEMENT, RECORD_LOOK, RECORD_ATTACK, RECORD_USE,
                RECORD_DROP, RECORD_HOTBAR, RECORD_CHAT);

        public static final ImmutableList<IConfigBase> OPTIONS = ImmutableList.<IConfigBase>builder()
                .add(TURN_ANGLE, CACHE_DELAY, WATER_FILL_SCAN_RADIUS, WATER_FILL_OPERATION_DELAY,
                        PLAYBACK_POSITION_CORRECTION)
                .addAll(RECORDING_OPTIONS)
                .build();
    }

    public static class BaritoneSettings {

        public static final ConfigInteger CLICK_COOLDOWN = new ConfigInteger(
                "clickCooldown", 1, 0, 60,
                "Set the number of ticks for the cooldown interval between transferring items in the container each time."
        ).apply(KEY_BARITONE);

        /**
         * 备货读哪份材料清单。所有来源始终可见，依赖不足时启动检查会提示；
         * 模组被卸载而配置还停在 LITEMATLIST 时，由 MaterialListReader 返回错误并停机。
         */
        public static final ConfigOptionList MATERIAL_LIST_SOURCE = new ConfigOptionList(
                "materialListSource", MaterialSource.LITEMATICA,
                "Which material list the auto-gatherer reads.\nLitematica: the schematic info HUD's list, even if LitematList has taken it over.\nLitematList: the list uploaded in LitematList; items ignored there are not gathered.")
                .apply(KEY_BARITONE);

        /**
         * 缺口超过这个数量时，箱子追踪缓存里若有装着所需材料的整盒（潜影盒）就优先搬整盒，
         * 没有满盒时按实际缺口取散装。满盒容量按材料自身堆叠上限判定。
         */
        public static final ConfigInteger SHULKER_BOX_PRIORITY_THRESHOLD = new ConfigInteger(
                "shulkerBoxPriorityThreshold", 864, 64, 1728,
                "When a material's shortage exceeds this amount and ChestTracker's cache holds whole shulker boxes containing it, whole boxes are fetched first instead of loose stacks. Falls back to loose stacks when the cache has no such boxes. Default: 864.")
                .apply(KEY_BARITONE);

        /** 散装和可搬走的满盒不足时，借出含料盒精确取料，再归还原容器。 */
        public static final ConfigBoolean RECOGNIZE_MIXED_SHULKER_BOX = new ConfigBoolean(
                "recognizeMixedShulkerBox", false,
                "When a material's shortage is below the whole-box threshold and ChestTracker has no loose stock of it, look for shulker boxes containing it in cached containers: take the box out, open it, take out every missing material inside, then put the box back. Off: such materials are simply skipped, as before.")
                .apply(KEY_BARITONE);

        /**
         * 缓存里没有的材料要不要追溯原材料并合成。
         * 投影备货需选 LitematList 来源并上传清单；手工队列只需 LitematList 已加载。
         * 世界搜索仅使用配置半径内 Baritone 已知的方块位置。
         */
        public static final ConfigOptionList RAW_MATERIAL_CRAFT_MODE = new ConfigOptionList(
                "rawMaterialCraftMode", RawMaterialMode.DISABLED,
                "Whether to trace and craft missing materials when ChestTracker has none.\nDisabled: skip the material.\nCache Only: gather raw materials from cached containers.\nWorld Search: also mine Baritone-known blocks within the configured finite radius; no known position does not prove absence.\nSchematic gathering requires LitematList as the source with an uploaded list. Manual queue tracing only requires LitematList to be loaded.")
                .apply(KEY_BARITONE);

        /**
         * v1.9：原材料溯源层数。<b>-1 = 跟随 LitematList 原材料界面上的层数设置</b>（观察不到时用它的默认值 5），
         * 0-10 = 用本模组指定的层数。层数上限由 LitematList 自己限制在 0-10。
         */
        public static final ConfigInteger RAW_MATERIAL_MAX_DEPTH = new ConfigInteger(
                "rawMaterialMaxDepth", -1, -1, 10,
                "How many recipe layers to trace when decomposing a missing material into raw materials. -1 = follow the layer count set on LitematList's raw material screen (its default is 5); 0-10 = use this value instead.")
                .apply(KEY_BARITONE);

        public static final ConfigBoolean ENABLE_GLOBAL_IGNORE = new ConfigBoolean(
                "enableGlobalIgnore", false,
                "When enabled, items in the Global Ignore List will be skipped during auto-gathering.")
                .apply(KEY_BARITONE);

        public static final ConfigBoolean AUTO_STORE_TO_SHULKER = new ConfigBoolean(
                "autoStoreToShulker", false,
                "When enabled, automatically store gathered building materials into shulker boxes when inventory is full, then resume auto-gathering.")
                .apply(KEY_BARITONE);

        public static final ConfigOptionList SHULKER_STORAGE_MODE = new ConfigOptionList(
                "shulkerStorageMode", StorageMode.SIMULATE,
                "How to store materials into shulker boxes.\nSimulate: place/open/mine the shulker box.\nQuickShulker: open directly from inventory via QuickShulker API.")
                .apply(KEY_BARITONE);

        /**
         * 关掉容器界面后等多少 tick 再继续。
         *
         * <p>关界面与随后的搜索/寻路都是独立的包，服务端还在处理"界面关闭"时就去开下一个容器，
         * 有概率被当成"界面已关"丢掉。延迟越高越稳，越低越快。
         */
        public static final ConfigInteger CONTAINER_CLOSE_DELAY = new ConfigInteger(
                "containerCloseDelay", 8, 0, 40,
                "Ticks to wait after closing a container before moving on. Raise this if clicks are dropped on a laggy server.")
                .apply(KEY_BARITONE);

        /**
         * 同一个容器里两次取物点击之间的间隔。
         *
         * <p>与跨容器的 {@link #CLICK_COOLDOWN} 分开：同一菜单内连续点击不受寻路影响，
         * 可以更激进；多人服务器同步慢时调大。
         */
        public static final ConfigInteger INTRA_CONTAINER_CLICK_DELAY = new ConfigInteger(
                "intraContainerClickDelay", 1, 0, 20,
                "Ticks between two item transfers inside the same open container. Separate from clickCooldown so one container can be drained quickly.")
                .apply(KEY_BARITONE);

        /**
         * 追溯时世界挖掘停滞多久换来源。
         *
         * <p>旧版固定 1200 tick（一分钟），挖不到时会长时间空转。调小更早换变体/换来源。
         */
        public static final ConfigInteger MINING_STALL_TICKS = new ConfigInteger(
                "miningStallTicks", 200, 40, 3600,
                "How long Baritone may mine without the target material increasing before the raw-material trace switches to another source or variant (GUI: seconds; stored: ticks).")
                .apply(KEY_BARITONE);
        public static final SecondsConfigOption MINING_STALL_SECONDS =
                SecondsConfigOption.forTicks(MINING_STALL_TICKS, KEY_BARITONE);

        /** 世界挖掘只搜索玩家附近的方块，避免追着远处来源跑。 */
        public static final ConfigInteger MINING_SEARCH_RADIUS = new ConfigInteger(
                "miningSearchRadius", 64, 16, 256,
                "Maximum distance in blocks for world mining targets during raw-material tracing.")
                .apply(KEY_BARITONE);

        /** 单个物品挖掘的总时限，换方块来源时不重置。 */
        public static final ConfigInteger MINING_ATTEMPT_TICKS = new ConfigInteger(
                "miningAttemptTicks", 1200, 100, 12000,
                "Total mining time for one item, including all block variants (GUI: seconds; stored: ticks).")
                .apply(KEY_BARITONE);
        public static final SecondsConfigOption MINING_ATTEMPT_SECONDS =
                SecondsConfigOption.forTicks(MINING_ATTEMPT_TICKS, KEY_BARITONE);

        /** 模拟模式放置潜影盒时的搜索半径（以玩家为中心）。 */
        public static final ConfigInteger SHULKER_PLACE_RADIUS = new ConfigInteger(
                "shulkerPlaceRadius", 3, 1, 5,
                "Radius (in blocks) searched for a place to put down a shulker box when storing materials.")
                .apply(KEY_BARITONE);

        /** 找不到放置位时是否允许让玩家/Baritone 先侧移一格再试。 */
        public static final ConfigBoolean ALLOW_NUDGE_FOR_PLACEMENT = new ConfigBoolean(
                "allowNudgeForPlacement", true,
                "When no legal spot to place a shulker box is found, briefly step aside (one block) and try again. Off: stop with a message instead.")
                .apply(KEY_BARITONE);

        /** 自动合成用哪种工作站来源。 */
        public static final ConfigOptionList CRAFT_STATION_SOURCE = new ConfigOptionList(
                "craftStationSource", CraftStationSource.AUTO,
                "Where the auto-crafter gets its crafting table / stonecutter.\nAuto: from the inventory via QuickShulker first, then the marked world position.\nInventory Only: QuickShulker only.\nWorld Position Only: walk to the position marked with the hotkeys.")
                .apply(KEY_BARITONE);

        /** 保留旧磁盘键。新行由工作站标记功能写入世界归属。 */
        public static final ConfigStringList CRAFTING_TABLE_POSITIONS = new ConfigStringList(
                "craftingTablePositions", ImmutableList.of(),
                "Marked crafting table positions scoped to a world and dimension.")
                .apply(KEY_BARITONE);

        public static final ConfigStringList STONECUTTER_POSITIONS = new ConfigStringList(
                "stonecutterPositions", ImmutableList.of(),
                "Marked stonecutter positions scoped to a world and dimension.")
                .apply(KEY_BARITONE);


        public static final ConfigStringList GLOBAL_IGNORE_LIST = new ConfigStringList(
                "globalIgnoreList", withWaterBucket(ALL_SHULKER_BOX_IDS),
                "Item IDs to ignore during auto-gathering. Edit via the GUI button or click to open the list editor.")
                .apply(KEY_BARITONE);

        /** 自动备货当前容器或工作站的世界高亮；旧配置没有此项时默认开启。 */
        public static final ConfigBoolean GATHER_TARGET_HIGHLIGHT = new ConfigBoolean(
                "gatherTargetHighlight", true,
                "Highlight the current auto-gather container or workstation in the world.")
                .apply(KEY_BARITONE);

        public static final ConfigColor GATHER_TARGET_COLOR = new ConfigColor(
                "gatherTargetColor", "#00BFFF")
                .apply(KEY_BARITONE);

        public static final ConfigInteger GATHER_TARGET_OPACITY = new ConfigInteger(
                "gatherTargetOpacity", 35, 0, 100,
                "Opacity of the current auto-gather target highlight, from 0 to 100 percent.")
                .apply(KEY_BARITONE);

        public static final ConfigBoolean USE_SUPPLY_SOLVER = new ConfigBoolean(
                "useSupplySolver", false,
                "Try the asynchronous supply solver for raw-material crafting batches.")
                .apply(KEY_BARITONE);

        public static final ConfigBoolean SOLVE_WHOLE_LIST = new ConfigBoolean(
                "solveWholeList", false, "Plan the whole order before gathering.").apply(KEY_BARITONE);
        public static final ConfigBoolean SOLVER_PREFER_FINISHED = new ConfigBoolean(
                "solverPreferFinished", true, "Use finished stock when it can cover the entire order without crafting.").apply(KEY_BARITONE);
        public static final ConfigInteger SOLVER_WHOLE_WAIT_SECONDS = new ConfigInteger(
                "solverWholeWaitSeconds", 45, 0, 60, "Whole-order planning time in seconds. Set to 0 to wait for proof.").apply(KEY_BARITONE);
        public static final ConfigBoolean SOLVER_FEWEST_OPERATIONS = new ConfigBoolean(
                "solverFewestOperations", false, "Minimize box visit and crafting costs first.").apply(KEY_BARITONE);
        public static final ConfigStringList SOLVER_PREFER_KEEPING = new ConfigStringList(
                "solverPreferKeeping", ImmutableList.of(), "Item IDs to conserve when comparing plans.").apply(KEY_BARITONE);
        public static final ConfigInteger SOLVER_WINDOW_NODES = new ConfigInteger(
                "solverWindowNodes", 120_000, 1_000, 2_000_000, "Search node budget for a quick window.").apply(KEY_BARITONE);
        public static final ConfigInteger SOLVER_WINDOW_MILLIS = new ConfigInteger(
                "solverWindowMillis", 500, 25, 10_000, "Search time per quick window, in milliseconds.").apply(KEY_BARITONE);
        public static final int DEFAULT_SOLVER_PLACEMENT = 32;
        public static final ConfigInteger SOLVER_PLACEMENT_LIMIT = new ConfigInteger(
                "solverPlacementLimit", DEFAULT_SOLVER_PLACEMENT, 1, 64, "Maximum operations in one fixed workstation placement.").apply(KEY_BARITONE);
        public static final ConfigStringList SOLVER_STOCK_FLOORS = new ConfigStringList(
                "solverStockFloors", ImmutableList.of(), "Whole-order minimum starting loose stock, one item ID and count per line.").apply(KEY_BARITONE);

        public static final ConfigBoolean PROTECT_GATHER_PATH = new ConfigBoolean(
                "protectGatherPath", false).apply(KEY_BARITONE);
        public static final ConfigBoolean FETCH_EMPTY_BOXES = new ConfigBoolean(
                "fetchEmptyBoxes", false).apply(KEY_BARITONE);
        public static final ConfigBoolean AUTO_DELIVER = new ConfigBoolean(
                "autoDeliver", false).apply(KEY_BARITONE);
        public static final ConfigBoolean HIGHLIGHT_THROUGH_WALLS = new ConfigBoolean(
                "highlightThroughWalls", false).apply(KEY_BARITONE);
        public static final ConfigBoolean HIGHLIGHT_BLACKLIST = new ConfigBoolean(
                "highlightBlacklist", false).apply(KEY_BARITONE);
        public static final ConfigInteger TARGET_LINGER_TICKS = new ConfigInteger(
                "targetLingerTicks", 20, 0, 400, false).apply(KEY_BARITONE);
        public static final SecondsConfigOption TARGET_LINGER_SECONDS =
                SecondsConfigOption.forTicks(TARGET_LINGER_TICKS, KEY_BARITONE);
        public static final ConfigStringList BLACKLIST = new ConfigStringList(
                "containerBlacklist", ImmutableList.of()).apply(KEY_BARITONE);
        public static final ConfigStringList BOX_SUPPLY = new ConfigStringList(
                "boxSupplyPositions", ImmutableList.of()).apply(KEY_BARITONE);
        public static final ConfigStringList DELIVERY = new ConfigStringList(
                "deliveryPositions", ImmutableList.of()).apply(KEY_BARITONE);
        public static final ConfigStringList MARK_WORLD_NAMES = new ConfigStringList(
                "markWorldNames", ImmutableList.of()).apply(KEY_BARITONE);

        public static final ConfigBoolean FOLLOW_SHULKER_DROP = new ConfigBoolean(
                "followShulkerDrop", true).apply(KEY_BARITONE);

        /** 磁盘键集合；GUI 按备货与追溯合成分开展示。新增项只追加，避免改动既有存储。 */
        public static final ImmutableList<IConfigBase> OPTIONS = ImmutableList.of(
                MATERIAL_LIST_SOURCE, CLICK_COOLDOWN, INTRA_CONTAINER_CLICK_DELAY, CONTAINER_CLOSE_DELAY,
                SHULKER_BOX_PRIORITY_THRESHOLD, RECOGNIZE_MIXED_SHULKER_BOX,
                AUTO_STORE_TO_SHULKER, SHULKER_STORAGE_MODE,
                SHULKER_PLACE_RADIUS, ALLOW_NUDGE_FOR_PLACEMENT,
                RAW_MATERIAL_CRAFT_MODE, RAW_MATERIAL_MAX_DEPTH, MINING_STALL_TICKS,
                CRAFT_STATION_SOURCE, CRAFTING_TABLE_POSITIONS, STONECUTTER_POSITIONS,
                ENABLE_GLOBAL_IGNORE, GLOBAL_IGNORE_LIST,
                GATHER_TARGET_HIGHLIGHT, GATHER_TARGET_COLOR, GATHER_TARGET_OPACITY,
                MINING_SEARCH_RADIUS, MINING_ATTEMPT_TICKS, USE_SUPPLY_SOLVER, SOLVE_WHOLE_LIST,
                SOLVER_FEWEST_OPERATIONS, SOLVER_PREFER_KEEPING, SOLVER_WINDOW_NODES, SOLVER_WINDOW_MILLIS, SOLVER_PLACEMENT_LIMIT,
                SOLVER_STOCK_FLOORS, SOLVER_PREFER_FINISHED, SOLVER_WHOLE_WAIT_SECONDS,
                PROTECT_GATHER_PATH, FETCH_EMPTY_BOXES, AUTO_DELIVER, HIGHLIGHT_THROUGH_WALLS, HIGHLIGHT_BLACKLIST,
                TARGET_LINGER_TICKS, BLACKLIST, BOX_SUPPLY, DELIVERY, MARK_WORLD_NAMES, FOLLOW_SHULKER_DROP);
    }

    public static class CacheNearbySettings {
        public static final ConfigStringList CONTAINER_WHITELIST = new ConfigStringList(
                "containerWhitelist", defaultContainerWhitelist(),
                "Block IDs of containers that can be auto-cached. Edit via the GUI button or click to open the list editor.")
                .apply(KEY_CACHE_NEARBY);

        /**
         * 缓存投影选区容器后，没能缓存成功的容器在世界里描边高亮多久。
         *
         * <p>放在容器缓存这一组而不是备货组：这个功能是给箱子追踪补缓存的，
         * 与自动备货无关，关掉备货也照样存在。
         */
        public static final ConfigInteger UNCACHED_HIGHLIGHT_TICKS = new ConfigInteger(
                "uncachedHighlightTicks", 100, 0, 600,
                "How long containers that failed to be cached stay highlighted in the world (GUI: seconds; stored: ticks). 0 disables the highlight.")
                .apply(KEY_CACHE_NEARBY);
        public static final SecondsConfigOption UNCACHED_HIGHLIGHT_SECONDS =
                SecondsConfigOption.forTicks(UNCACHED_HIGHLIGHT_TICKS, KEY_CACHE_NEARBY);

        public static final ImmutableList<IConfigBase> OPTIONS = ImmutableList.of(
                CONTAINER_WHITELIST, UNCACHED_HIGHLIGHT_TICKS);
    }

    public static class Restocks {
        public static final ConfigOptionList RESTOCK_CONTAINER_SOURCE = new ConfigOptionList(
                "restockContainerSource", RestockContainerSource.MARKED,
                "Container source for building restock: player marked coordinates or ChestTracker cache.")
                .apply(KEY_BARITONE);

        public static final ConfigBoolean RESTOCK_SHULKER_MODE = new ConfigBoolean(
                "restockShulkerMode", false,
                "When enabled, auto-restock will also take shulker boxes that contain needed materials from marked containers. Requires QuickShulker to be useful after collecting.")
                .apply(KEY_BARITONE);

        public static final ConfigInteger RESTOCK_STACKS_PER_ITEM = new ConfigInteger(
                "restockStacksPerItem", 8, 1, 36,
                "How many stacks of each missing material to top up to per restock trip. Litematica reports what the whole schematic still needs, which is usually far more than an inventory holds, so the target is capped at this many stacks per item type to leave room for the other materials.")
                .apply(KEY_BARITONE);

        public static final ConfigInteger RESTOCK_CONTAINER_MAX_DISTANCE = new ConfigInteger(
                "restockContainerMaxDistance", 0, 0, 1000,
                "Marked containers further than this many blocks from the player are ignored (no pathing). 0 means no limit.")
                .apply(KEY_BARITONE);

        public static final ConfigStringList MARKED_CONTAINERS = new ConfigStringList(
                "markedContainers", ImmutableList.of(),
                "Marked restock containers scoped to a world and dimension.")
                .apply(KEY_BARITONE);

        public static final ConfigOptionList BUILD_MATCH_MODE = new ConfigOptionList(
                "buildMatchMode", BuildMatchMode.STRICT).apply(KEY_BARITONE);
        public static final ConfigBoolean DEFER_UNSUPPORTED = new ConfigBoolean(
                "deferUnsupported", false).apply(KEY_BARITONE);

        /** 分层推进的方向；关闭时保持现有整张投影建造行为。 */
        public static final ConfigOptionList BUILD_LAYER_MODE = new ConfigOptionList(
                "buildLayerMode", BuildLayerMode.OFF,
                "Build only the current Y layer, then advance upward or downward after the layer is confirmed complete. Off keeps normal whole-schematic building. Unloaded chunks do not advance the layer.")
                .apply(KEY_BARITONE);

        /** 完成判据连续成立的等待 tick，避免短暂的投影/区块状态触发误推进。 */
        public static final ConfigInteger BUILD_LAYER_STABLE_TICKS = new ConfigInteger(
                "buildLayerStableTicks", 20, 5, 200,
                "How long the current Y layer must stay complete before advancing (GUI: seconds; stored: ticks). Unloaded chunks do not count.")
                .apply(KEY_BARITONE);
        public static final SecondsConfigOption BUILD_LAYER_STABLE_SECONDS =
                SecondsConfigOption.forTicks(BUILD_LAYER_STABLE_TICKS, KEY_BARITONE);

        public static final ImmutableList<IConfigBase> OPTIONS = ImmutableList.of(
                RESTOCK_CONTAINER_SOURCE, RESTOCK_SHULKER_MODE, RESTOCK_STACKS_PER_ITEM, RESTOCK_CONTAINER_MAX_DISTANCE,
                MARKED_CONTAINERS, BUILD_LAYER_MODE, BUILD_LAYER_STABLE_TICKS, BUILD_MATCH_MODE, DEFER_UNSUPPORTED);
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

    public static void loadFromFile() {
        Path configFile = MaLiLibCompat.configDirectory().resolve(CONFIG_FILE_NAME);
        if (!Files.exists(configFile) || Files.isDirectory(configFile)) return;

        JsonElement element = MaLiLibCompat.parseJsonFile(configFile);
        if (element == null || !element.isJsonObject()) {
            Playercontrolpp.LOGGER.warn("{} is not readable JSON; keeping default settings",
                    CONFIG_FILE_NAME);
            return;
        }

        JsonObject root = element.getAsJsonObject();
        int fileVersion = root.has("configVersion") ? root.get("configVersion").getAsInt() : CONFIG_VERSION;
        if (fileVersion > CONFIG_VERSION) {
            Playercontrolpp.LOGGER.warn(
                    "{} was written by a newer version of the mod (config version {} > {}); "
                            + "unknown settings will be dropped on the next save",
                    CONFIG_FILE_NAME, fileVersion, CONFIG_VERSION);
        }

        ConfigUtils.readConfigBase(root, "Settings", Settings.OPTIONS);
        ConfigUtils.readConfigBase(root, "BaritoneSettings", BaritoneSettings.OPTIONS);
        ConfigUtils.readConfigBase(root, "RestockSettings", Restocks.OPTIONS);
        ConfigUtils.readConfigBase(root, "CacheNearbySettings", CacheNearbySettings.OPTIONS);
        ConfigUtils.readConfigBase(root, "HighlightSettings", HighlightSettings.OPTIONS);
        ConfigUtils.readHotkeys(root, "Hotkeys", Hotkeys.HOTKEY_LIST);
        ScopedBlockMarks.invalidate();
    }

    public static void saveToFile() {
        Path dir = MaLiLibCompat.configDirectory();
        try {
            Files.createDirectories(dir);
        } catch (Exception e) {
            // 之后每次保存都会同样失败，所以说一次，而不是静默 return。
            Playercontrolpp.LOGGER.warn("Cannot create the config directory {}; settings will not persist",
                    dir, e);
            return;
        }
        JsonObject root = new JsonObject();
        root.addProperty("configVersion", CONFIG_VERSION);
        ConfigUtils.writeConfigBase(root, "Settings", Settings.OPTIONS);
        ConfigUtils.writeConfigBase(root, "BaritoneSettings", BaritoneSettings.OPTIONS);
        ConfigUtils.writeConfigBase(root, "RestockSettings", Restocks.OPTIONS);
        ConfigUtils.writeConfigBase(root, "CacheNearbySettings", CacheNearbySettings.OPTIONS);
        ConfigUtils.writeConfigBase(root, "HighlightSettings", HighlightSettings.OPTIONS);
        ConfigUtils.writeHotkeys(root, "Hotkeys", Hotkeys.HOTKEY_LIST);
        MaLiLibCompat.writeJsonToFile(root, dir.resolve(CONFIG_FILE_NAME));
    }

    @Override
    public void load() {
        loadFromFile();
    }

    @Override
    public void save() {
        saveToFile();
    }

    @Override
    public void onConfigsChanged() {
        saveToFile();
        // 路径热键在同一个 GUI 里编辑，但数据存在路径文件里，saveToFile() 不碰那个文件——
        // 没有这一行，在「路径热键」标签页绑的键在重启游戏前有效，重启后又变成未绑定。
        RouteManager.getInstance().saveRoutes();
    }
}
