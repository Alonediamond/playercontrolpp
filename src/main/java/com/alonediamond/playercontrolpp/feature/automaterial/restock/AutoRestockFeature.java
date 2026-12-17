package com.alonediamond.playercontrolpp.feature.automaterial.restock;

import com.alonediamond.playercontrolpp.Playercontrolpp;
import com.alonediamond.playercontrolpp.compat.ScreenCompat;
import com.alonediamond.playercontrolpp.compat.SlotActionCompat;
import com.alonediamond.playercontrolpp.config.BuildLayerMode;
import com.alonediamond.playercontrolpp.config.BuildMatchMode;
import com.alonediamond.playercontrolpp.integration.BaritoneOverrides;
import com.alonediamond.playercontrolpp.config.Configs;
import com.alonediamond.playercontrolpp.config.RestockContainerSource;
import com.alonediamond.playercontrolpp.feature.AutoCacheNearbyContainersFeature;
import com.alonediamond.playercontrolpp.feature.ClientFeature;
import com.alonediamond.playercontrolpp.feature.ContainerHighlightFeature;
import com.alonediamond.playercontrolpp.feature.SchematicSelectionContainerCacheFeature;
import com.alonediamond.playercontrolpp.feature.automaterial.AutoMaterialGatherer;
import com.alonediamond.playercontrolpp.feature.automaterial.ScopedBlockMarks.Availability;
import com.alonediamond.playercontrolpp.feature.automaterial.container.CachedContainerSource;
import com.alonediamond.playercontrolpp.feature.automaterial.container.GatherMarks;
import com.alonediamond.playercontrolpp.integration.BaritoneIntegration;
import com.alonediamond.playercontrolpp.integration.ChestTrackerIntegration;
import com.alonediamond.playercontrolpp.integration.LitematicaIntegration;
import com.alonediamond.playercontrolpp.integration.QuickShulkerIntegration;
import com.alonediamond.playercontrolpp.interaction.BlockInteraction;
import com.alonediamond.playercontrolpp.inventory.SlotTransfer;
import com.alonediamond.playercontrolpp.util.ItemUtil;
import com.alonediamond.playercontrolpp.util.MessageUtil;
import com.alonediamond.playercontrolpp.util.PlayerUtil;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 监控 Baritone 的 {@code #litematica} 建造进程，它因缺料暂停时自动补货，然后让建造继续。
 *
 * <h3>启动方式</h3>
 * <ul>
 *   <li><b>一键建造+续料</b>（热键）—— 开关式。按一次同时启动建造并开启监控，再按一次停止。
 *       蓝图建完会自行结束，所以这个热键平时只用于提前中止。</li>
 *   <li><b>标记容器</b>（热键）—— 标记/取消标记准星指向的容器；潜行 + 热键切换启用状态。
 *       数据存在 {@code Configs.Restocks.MARKED_CONTAINERS}，也可在配置界面里改。</li>
 * </ul>
 *
 * <h3>流程</h3>
 * <pre>
 * MONITORING ──建造完成─────────────────────────────→ 停止
 *      │
 *      └─建造暂停→ ANALYZING
 *                    ├─其实不缺料      → 挪材料上快捷栏 → resume
 *                    ├─物品栏有含料盒  → SHULKER_OPEN → SHULKER_TAKE ─┐
 *                    └─要跑标记容器    → PATHING → OPENING →          │
 *                                        TRANSFERRING ────────────────┤
 *                                                                     ▼
 *                                                                 FINISHING
 *                                                            （resume 或重启建造）
 * </pre>
 *
 * <h3>两条「继续建造」的路为什么不一样</h3>
 * 走去标记容器要驱动 Baritone 的 {@code CustomGoalProcess}，而
 * {@code PathingBehavior.cancelEverything()} 会给所有进程发 {@code onLostControl()}，
 * {@code BuilderProcess} 收到后会丢掉整个蓝图——所以跑完容器必须重新启动建造。
 * 从潜影盒取料完全不需要移动，那条路不碰暂停中的建造进程，直接 resume 即可，
 * Baritone 已经建到的层数也保留。
 */
public class AutoRestockFeature implements ClientFeature {

    /**
     * 标记容器热键：直接按 = 标记/取消标记准星指向的容器；潜行 + 按 = 切换该容器的启用状态。
     *
     * <p>禁用的容器留在列表里但续料时不会寻路过去，适合"这箱子暂时空了/太远了"的情况——
     * 比删掉再重新标记省事。
     */
    public static void onMarkContainer() {
        MarkedContainerManager.getInstance().mark(Minecraft.getInstance());
    }

    public static void onOneClickBuild() {
        getInstance().startOneClick();
    }

    // ---- 单例与功能接口 ----

    private static final AutoRestockFeature INSTANCE = new AutoRestockFeature();

    private AutoRestockFeature() {}

    public static AutoRestockFeature getInstance() { return INSTANCE; }

    enum State {
        IDLE, MONITORING, ANALYZING, PATHING, OPENING, TRANSFERRING,
        SHULKER_OPEN, SHULKER_TAKE, FINISHING
    }

    private State state = State.IDLE;
    private boolean active;
    private final LayerBuildController layers = new LayerBuildController();
    private boolean waitingForLayerChunks;

    /** 当前状态再次执行前先原地等几 tick，让数据包和界面稳定下来。 */
    private int deferTicks;

    /**
     * 本轮是否为了走路而收掉过 Baritone 的建造进程——是的话就必须重启建造，不能 resume。
     */
    private boolean builderCancelled;

    /**
     * 本轮是否已经跑过一趟标记容器。跑这趟时捡到的潜影盒开完又会回到同一个「还缺吗」判断，
     * 没有这个标志的话两个阶段会永远互相甩。
     */
    private boolean containerTripDone;
    private boolean markedContainerTrip;

    /** 本轮续料期间真正进到物品栏里的物品数。 */
    private int cycleGained;
    /** 连续多少轮续料一无所获。用来防死循环。 */
    private int noGainCycles;

    private final BaritoneIntegration baritone = BaritoneIntegration.getInstance();
    private final LitematicaIntegration litematica = LitematicaIntegration.getInstance();
    private final QuickShulkerIntegration quickShulker = QuickShulkerIntegration.getInstance();
    private final MarkedContainerManager containerManager = MarkedContainerManager.getInstance();

    // 单次续料的临时状态
    private final RestockMaterials materials = new RestockMaterials();
    private final List<BlockPos> containerQueue = new ArrayList<>();
    /** 值得打开的潜影盒所在的物品栏槽位（0-35）。 */
    private final List<Integer> shulkerQueue = new ArrayList<>();

    private int containerIndex;
    private BlockPos currentContainerTarget;
    private AbstractContainerMenu sourceMenu;
    private int pathingTicks;
    private int stuckTicks;
    private int openCooldown;
    private int openRetries;
    private int transferCooldown;
    /** 距上一次真正从界面里挪出物品过了多少 tick。 */
    private int dryTicks;
    private boolean tookFromThisContainer;
    private int shulkerOpenWait;
    /** 在 SHULKER_OPEN 里等「当前打开的是玩家自己的物品栏菜单」等了多少 tick。 */
    private int shulkerReadyWait;
    /** 本轮从标记容器搬走、还没开的潜影盒数量。 */
    private int shulkersTaken;
    private Vec3 lastPlayerPos = Vec3.ZERO;

    private static final int OPEN_WAIT_TICKS = 12;
    private static final int MAX_OPEN_RETRIES = 3;
    /** 连续多少 tick 没挪出任何物品就认为这个容器已经掏空。 */
    private static final int MAX_DRY_TICKS = 8;
    private static final int PATHING_STUCK_LIMIT = 120;
    private static final int PATHING_SETTLE = 5;
    private static final double STUCK_EPSILON_SQ = 0.04;
    /** 分析前留给材料清单和正在关闭的界面稳定的 tick 数。 */
    private static final int ANALYZE_SETTLE = 2;
    /** resume/重启之后先让建造干这么多 tick，再相信下一次「暂停」。 */
    private static final int BUILD_SETTLE = 10;
    /** 等 QuickShulker 开盒的 tick 数，超了就放弃这个盒子。 */
    private static final int SHULKER_OPEN_WAIT = 20;
    /** 发 QuickShulker 开盒包之前，等所有界面关掉的 tick 数。 */
    private static final int SHULKER_READY_WAIT = 40;
    /**
     * 每轮最多搬走几个潜影盒。每个盒子都要等到这趟结束才打开，而在打开前它一直算「还需要」，
     * 不设上限的话一整箱潜影盒会被一次搬空。
     */
    private static final int MAX_SHULKERS_PER_CYCLE = 3;
    private static final int MAX_NO_GAIN_CYCLES = 3;

    // ---- Public API ----

    @Override
    public boolean isActive() { return active; }

    @Override
    public void onClientTick(Minecraft mc) {
        if (!active) return;
        try {
            tickRestock(mc);
        } catch (RuntimeException error) {
            stop(null);
            throw error;
        }
    }

    private void tickRestock(Minecraft mc) {
        if (mc.player == null || mc.player.isDeadOrDying()) {
            stop(null);
            return;
        }

        boolean visiting = state == State.PATHING || state == State.OPENING || state == State.TRANSFERRING;
        if (visiting && blocked(mc, currentContainerTarget)) {
            baritone.cancelPathing();
            nextContainer(mc);
            return;
        }
        ContainerHighlightFeature.getInstance().setGatherTarget(visiting ? currentContainerTarget : null);
        if (deferTicks > 0) {
            deferTicks--;
            return;
        }
        if (transferCooldown > 0) { transferCooldown--; }

        switch (state) {
            case IDLE -> {} // active 时不可达
            case MONITORING -> tickMonitoring(mc);
            case ANALYZING -> doAnalyze(mc);
            case PATHING -> tickPathing(mc);
            case OPENING -> tickOpening(mc);
            case TRANSFERRING -> tickTransferring(mc);
            case SHULKER_OPEN -> tickShulkerOpen(mc);
            case SHULKER_TAKE -> tickShulkerTake(mc);
            case FINISHING -> tickFinishing(mc);
        }
    }

    @Override
    public void onWorldChange() {
        if (active) {
            stop(null);
        }
    }

    // ---- Activation ----

    /** 开关：空闲则启动，运行中则停止。一键热键调的就是它。 */
    private void startOneClick() {
        if (active) {
            stop("playercontrolpp.message.restock.stopped");
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        if (!litematica.isLoaded() || !baritone.isLoaded()) {
            MessageUtil.sendActionBar(mc, "playercontrolpp.message.restock.mods_missing");
            return;
        }

        if (AutoMaterialGatherer.getInstance().isActive()
                || AutoCacheNearbyContainersFeature.isEnabled()
                || SchematicSelectionContainerCacheFeature.isActive()) {
            MessageUtil.sendActionBar(mc, "playercontrolpp.message.baritone.busy");
            return;
        }
        if (usesCache() && !ChestTrackerIntegration.getInstance().isLoaded()) {
            MessageUtil.sendActionBar(mc, "playercontrolpp.message.restock.cache_missing");
            return;
        }
        resetRunState();

        BuildMatchMode match = (BuildMatchMode) Configs.Restocks.BUILD_MATCH_MODE.getOptionListValue();
        if (!baritone.configureBuilder(match)) {
            MessageUtil.sendActionBar(mc, "playercontrolpp.message.restock.build_failed");
            return;
        }
        try {
            startBuilder(mc);
        } finally {
            if (!active) BaritoneOverrides.clear();
        }
    }

    private void startBuilder(Minecraft mc) {
        // 已经在跑的建造不去打扰——玩家可能是自己用 #litematica 起的，现在才想加上续料。
        if (Configs.Restocks.BUILD_LAYER_MODE.getOptionListValue() != BuildLayerMode.OFF) {
            if (!layers.start()) {
                layers.reset();
                MessageUtil.sendActionBar(mc, "playercontrolpp.message.restock.layer_invalid");
                return;
            }
        } else if (!baritone.isBuilderActive() && !baritone.startLitematicaBuild(0)) {
            MessageUtil.sendActionBar(mc, "playercontrolpp.message.restock.build_failed");
            return;
        }

        active = true;
        state = State.MONITORING;
        deferTicks = BUILD_SETTLE;
        MessageUtil.sendActionBar(mc, "playercontrolpp.message.restock.started");
    }

    private void stop(String messageKey) {
        ContainerHighlightFeature.getInstance().clearGatherTarget();
        baritone.cancelPathing();
        BaritoneOverrides.clear();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.closeContainer();
        }
        active = false;
        state = State.IDLE;
        resetRunState();
        if (messageKey != null) {
            MessageUtil.sendActionBar(mc, messageKey);
        }
    }

    /** 清掉一轮运行积累的全部状态，重启时不会继承旧计数。 */
    private void resetRunState() {
        layers.reset();
        waitingForLayerChunks = false;
        deferTicks = 0;
        builderCancelled = false;
        containerTripDone = false;
        cycleGained = 0;
        noGainCycles = 0;
        materials.clear();
        containerQueue.clear();
        shulkerQueue.clear();
        containerIndex = 0;
        currentContainerTarget = null;
        sourceMenu = null;
        pathingTicks = 0;
        stuckTicks = 0;
        openCooldown = 0;
        openRetries = 0;
        transferCooldown = 0;
        dryTicks = 0;
        tookFromThisContainer = false;
        shulkerOpenWait = 0;
        shulkerReadyWait = 0;
        shulkersTaken = 0;
        lastPlayerPos = Vec3.ZERO;
    }

    // ---- Monitoring ----

    private void tickMonitoring(Minecraft mc) {
        if (layers.isActive()) {
            switch (layers.tick(mc)) {
                case COMPLETE -> {
                    int unresolved = layers.unresolved();
                    if (unresolved > 0) {
                        stop(null);
                        MessageUtil.sendActionBar(mc, "playercontrolpp.message.restock.unsupported", unresolved);
                    } else {
                        stop("playercontrolpp.message.restock.build_finished");
                    }
                    return;
                }
                case CHANGED -> {
                    stop("playercontrolpp.message.restock.layer_changed");
                    return;
                }
                case STOPPED -> {
                    stop("playercontrolpp.message.restock.layer_build_stopped");
                    return;
                }
                case START_FAILED -> {
                    stop("playercontrolpp.message.restock.layer_start_failed");
                    return;
                }
                case ADVANCED -> {
                    MessageUtil.sendActionBar(mc, "playercontrolpp.message.restock.layer_next", layers.layerY());
                    deferTicks = BUILD_SETTLE;
                    return;
                }
                case UNLOADED -> {
                    if (!waitingForLayerChunks) MessageUtil.sendActionBar(mc, "playercontrolpp.message.restock.layer_unloaded");
                    waitingForLayerChunks = true;
                    return;
                }
                default -> { waitingForLayerChunks = false; }
            }
            // builder已结束时仍需等世界扫描确认；绝不把进程终止本身当成这一层建好。
            if (!baritone.isBuilderActive() || !layers.canAnalyze()) return;
        }
        // 建造进程在 onLostControl() 里丢掉蓝图，而它打完「Done building」日志后自己就会调这个。
        // 所以「刚才在跑、现在不在」意味着蓝图建完了（或被别的东西取消了）——两种情况本功能都无事可做。
        // 早先在这里干等，才导致玩家必须再按一次热键。
        if (!baritone.isBuilderActive()) {
            MessageUtil.sendActionBar(mc, "playercontrolpp.message.restock.build_finished");
            stop(null);
            return;
        }

        if (baritone.isBuilderPaused()) {
            MessageUtil.sendActionBar(mc, "playercontrolpp.message.restock.pause_detected");
            state = State.ANALYZING;
            deferTicks = ANALYZE_SETTLE;
        }
    }

    /** 读 Litematica 材料清单，决定怎么补上缺口。 */
    private void doAnalyze(Minecraft mc) {
        materials.clear();
        containerQueue.clear();
        shulkerQueue.clear();
        containerIndex = 0;
        cycleGained = 0;
        shulkersTaken = 0;
        containerTripDone = false;

        if (!readMaterialList(mc)) {
            MessageUtil.sendActionBar(mc, "playercontrolpp.message.restock.no_material_list");
            stop(null);
            return;
        }

        if (materials.needs().isEmpty()) {
            handlePauseWithoutShortage(mc);
            return;
        }

        // 已经带在身上的潜影盒不用跑路，也不会动到暂停中的建造进程。
        if (shulkerModeEnabled() && quickShulker.isLoaded()) {
            collectShulkerCandidates(mc);
        }
        if (!shulkerQueue.isEmpty()) {
            MessageUtil.sendActionBar(mc, "playercontrolpp.message.restock.shulker_found",
                    shulkerQueue.size());
            state = State.SHULKER_OPEN;
            return;
        }

        startContainerTrip(mc);
    }

    /**
     * 建造暂停了，但玩家其实已经持有 Litematica 列为缺失的全部材料。
     *
     * <p>通常原因是 Baritone 的 {@code allowInventory} 默认关闭，建造时只认快捷栏 9 格——
     * 躺在主背包里的材料它看不见。挪一组到空的快捷栏格就能解开，这就是「继续建造」和
     * 「玩家眼睁睁看着背包里有料、功能却停了」的区别。
     */
    private void handlePauseWithoutShortage(Minecraft mc) {
        int promoted = promoteToHotbar(mc, materials.wantedItems());
        if (promoted > 0) {
            noGainCycles = 0;
            MessageUtil.sendActionBar(mc, "playercontrolpp.message.restock.hotbar_promoted", promoted);
        } else {
            noGainCycles++;
            if (noGainCycles >= MAX_NO_GAIN_CYCLES) {
                MessageUtil.sendActionBar(mc, baritone.allowsInventory()
                        ? "playercontrolpp.message.restock.paused_unreachable"
                        : "playercontrolpp.message.restock.paused_hotbar_full");
                stop(null);
                return;
            }
        }
        resumeOrRelaunch(mc);
    }

    /**
     * 从 Litematica 材料清单建立本轮散装需求与快捷栏整理目标。
     *
     * <p>{@code MaterialListEntry.getCountMissing()} 数的是<em>世界里</em>还差多少方块，
     * 且在清单创建时就定死了——{@code updateAvailableCounts()} 只刷新 {@code countAvailable}。
     * 所以它是「目标总量」而不是「还差多少」，早先把它当同一单位去和背包数量比，
     * 正是导致玩家明明拿着一大堆材料却每个容器都被跳过的原因。
     *
     * <p>Litematica 自己的 {@code countAvailable} 也不能用：它把潜影盒和收纳袋里的也算进去，
     * 而那些 Baritone 放不了。「已有」这一侧改为在这里自己数，只数建造真正会取用的 36 个散装格。
     */
    private boolean readMaterialList(Minecraft mc) {
        try {
            if (layers.isActive()) {
                materials.replaceWith(layers.materialNeeds(), Math.max(1,
                        Configs.Restocks.RESTOCK_STACKS_PER_ITEM.getIntegerValue()), item -> looseCount(mc, item));
                return true;
            }
            if (litematica.getMaterialList() == null) return false;

            List<LitematicaIntegration.MaterialEntry> entries = litematica.getMaterialListEntries(mc.player);
            if (entries.isEmpty()) return false;

            int stacks = Math.max(1, Configs.Restocks.RESTOCK_STACKS_PER_ITEM.getIntegerValue());

            materials.replaceWith(entries, stacks, item -> looseCount(mc, item));
            return true;

        } catch (Exception e) {
            Playercontrolpp.LOGGER.warn("Auto-restock: failed to read Litematica material list", e);
            return false;
        }
    }

    // ---- Marked containers ----

    private void startContainerTrip(Minecraft mc) {
        containerQueue.clear();
        markedContainerTrip = !usesCache();
        if (!markedContainerTrip) {
            CachedContainerSource source = new CachedContainerSource();
            CachedContainerSource.Scope scope = source.scope(Configs.Restocks.RESTOCK_CONTAINER_MAX_DISTANCE.getIntegerValue());
            if (scope.error() != null) {
                stop(scope.error());
                return;
            }
            Set<BlockPos> found = new HashSet<>();
            for (RestockMaterials.Need need : materials.needs()) {
                if (looseCount(mc, need.item()) >= need.target()) continue;
                found.addAll(source.find(mc, need.item(), scope.range(), false,
                        shulkerModeEnabled() && quickShulker.isLoaded(), GatherMarks.blacklist(mc)));
            }
            containerQueue.addAll(found);
            containerQueue.sort(Comparator.comparingDouble(pos -> pos.distSqr(mc.player.blockPosition())));
            if (containerQueue.isEmpty()) {
                stop("playercontrolpp.message.restock.cache_empty");
                return;
            }
        } else {
            MarkedContainerManager.Targets targets = containerManager.pickTargets(mc);
            if (targets.isEmpty()) {
                stop(targets.filtered() > 0 ? "playercontrolpp.message.restock.all_containers_filtered"
                        : "playercontrolpp.message.restock.no_containers");
                return;
            }
            if (targets.filtered() > 0) {
                MessageUtil.sendActionBar(mc, "playercontrolpp.message.restock.containers_filtered",
                        targets.disabled(), targets.tooFar(), targets.invalid());
            }
            containerQueue.addAll(targets.positions());
        }

        // 到这一步才收掉暂停中的建造进程：驱动 CustomGoalProcess 会给它发
        // onLostControl()，那会让它丢掉整个蓝图。
        baritone.cancelPathing();
        builderCancelled = true;
        containerTripDone = true;

        containerIndex = 0;

        MessageUtil.sendActionBar(mc, "playercontrolpp.message.restock.gathering",
                materials.needs().size(), containerQueue.size());

        navigateToCurrentContainer(mc);
    }

    private boolean blocked(Minecraft mc, BlockPos target) {
        return markedContainerTrip ? GatherMarks.blockedSource(mc, target) : GatherMarks.blocked(mc, target);
    }

    private void navigateToCurrentContainer(Minecraft mc) {
        while (containerIndex < containerQueue.size()
                && (blocked(mc, containerQueue.get(containerIndex)) || markedContainerTrip
                && containerManager.availability(mc.level, containerQueue.get(containerIndex)) == Availability.INVALID)) {
            containerIndex++;
        }
        if (containerIndex >= containerQueue.size()) {
            afterContainers(mc);
            return;
        }
        sourceMenu = null;
        currentContainerTarget = containerQueue.get(containerIndex);
        pathingTicks = 0;
        stuckTicks = 0;
        openRetries = 0;
        dryTicks = 0;
        tookFromThisContainer = false;
        lastPlayerPos = mc.player.position();
        baritone.pathTo(currentContainerTarget);
        state = State.PATHING;
    }

    private void nextContainer(Minecraft mc) {
        if (mc.player != null) {
            mc.player.closeContainer();
        }
        containerIndex++;
        navigateToCurrentContainer(mc);
    }

    /** 所有标记容器都跑完了。路上捡到的潜影盒现在打开。 */
    private void afterContainers(Minecraft mc) {
        if (mc.player != null) {
            mc.player.closeContainer();
        }
        if (shulkerModeEnabled() && quickShulker.isLoaded() && anythingStillNeeded(mc)) {
            collectShulkerCandidates(mc);
            if (!shulkerQueue.isEmpty()) {
                baritone.cancelPathing();
                state = State.SHULKER_OPEN;
                deferTicks = ANALYZE_SETTLE;
                return;
            }
        }
        endCycle(mc);
    }

    private void tickPathing(Minecraft mc) {
        pathingTicks++;

        Availability availability = markedContainerTrip
                ? containerManager.availability(mc.level, currentContainerTarget)
                : Availability.VALID;
        if (availability == Availability.INVALID) {
            baritone.cancelPathing();
            nextContainer(mc);
            return;
        }
        if (currentContainerTarget != null
                && availability == Availability.VALID
                && mc.player.blockPosition().distSqr(currentContainerTarget) <= PlayerUtil.blockReachSq(mc.player)) {
            baritone.cancelPathing();
            openContainer(mc);
            return;
        }

        if (pathingTicks > PATHING_SETTLE) {
            Vec3 pos = mc.player.position();
            if (pos.distanceToSqr(lastPlayerPos) < STUCK_EPSILON_SQ) {
                stuckTicks++;
                if (stuckTicks > PATHING_STUCK_LIMIT) {
                    baritone.cancelPathing();
                    nextContainer(mc);
                    return;
                }
            } else {
                stuckTicks = 0;
            }
            lastPlayerPos = pos;
        }

        if (pathingTicks > PATHING_SETTLE && !baritone.isPathing()) {
            stuckTicks = 0;
            // isPathing() 变 false 也可能是 Baritone 根本没找到路，那时玩家还离得很远，没东西可开。
            if (currentContainerTarget != null
                    && mc.player.blockPosition().distSqr(currentContainerTarget) < 36.0) {
                openContainer(mc);
            } else {
                nextContainer(mc);
            }
        }
    }

    private void openContainer(Minecraft mc) {
        if (currentContainerTarget == null) return;
        openCooldown = 0;
        openRetries = 0;
        tryOpenContainerClick(mc);
    }

    /** 只发 useItemOn 包，不动重试计数。 */
    private void tryOpenContainerClick(Minecraft mc) {
        if (markedContainerTrip && containerManager.availability(mc.level, currentContainerTarget) != Availability.VALID) {
            nextContainer(mc);
            return;
        }
        try {
            BlockInteraction.lookAt(mc.player, currentContainerTarget);
            BlockInteraction.useNearestFace(mc, currentContainerTarget);

            openCooldown = OPEN_WAIT_TICKS;
            dryTicks = 0;
            state = State.OPENING;
        } catch (Exception e) {
            openRetries++;
            if (openRetries >= MAX_OPEN_RETRIES) {
                nextContainer(mc);
            }
        }
    }

    private void tickOpening(Minecraft mc) {
        if (openCooldown > 0) {
            openCooldown--;
            return;
        }
        if (ScreenCompat.getScreen(mc) instanceof AbstractContainerScreen<?>) {
            if (!BlockInteraction.lastUseWas(currentContainerTarget)) {
                stop("playercontrolpp.message.baritone.transfer_interrupted");
                return;
            }
            openRetries = 0;
            transferCooldown = 0;
            dryTicks = 0;
            sourceMenu = mc.player.containerMenu;
            state = State.TRANSFERRING;
        } else {
            openRetries++;
            if (openRetries < MAX_OPEN_RETRIES) {
                // 重试打开——不能调 openContainer（那会把 openRetries 清零）。
                openCooldown = 0;
                tryOpenContainerClick(mc);
            } else {
                nextContainer(mc);
            }
        }
    }

    private void tickTransferring(Minecraft mc) {
        // 界面没了（服务端关的，或我们自己关的）——再往里点击也没有意义。
        if (mc.player.containerMenu != sourceMenu || sourceMenu == mc.player.inventoryMenu
                || !(ScreenCompat.getScreen(mc) instanceof AbstractContainerScreen<?>)) {
            nextContainer(mc);
            return;
        }

        if (isInventoryFull(mc)) {
            MessageUtil.sendActionBar(mc, "playercontrolpp.message.restock.inventory_full");
            endCycle(mc);
            return;
        }

        if (transferCooldown > 0) return;

        AbstractContainerMenu menu = mc.player.containerMenu;

        if (takeOneNeeded(mc, menu) || (shulkerModeEnabled() && quickShulker.isLoaded() && takeShulkerBox(mc, menu))) {
            tookFromThisContainer = true;
            dryTicks = 0;
            transferCooldown = 2;
            return;
        }

        if (++dryTicks >= MAX_DRY_TICKS) {
            if (!tookFromThisContainer) {
                MessageUtil.sendActionBar(mc, "playercontrolpp.message.restock.container_no_match");
            }
            nextContainer(mc);
        }
    }

    // ---- 物品栏里的潜影盒（QuickShulker）----

    /** 找出装有我们缺的材料、且数量为 1 的潜影盒所在物品栏槽位。 */
    private void collectShulkerCandidates(Minecraft mc) {
        shulkerQueue.clear();
        Inventory inv = mc.player.getInventory();
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
            ItemStack stack = inv.getItem(i);
            if (!QuickShulkerIntegration.isOpenableShulkerBox(stack)) continue;
            if (shulkerHoldsSomethingNeeded(mc, stack)) {
                shulkerQueue.add(i);
            }
        }
    }

    private void tickShulkerOpen(Minecraft mc) {
        // QuickShulker 的包里带的槽位索引是由服务端对着 player.containerMenu 解析的，
        // 所以只要当前打开的不是玩家自己的物品栏菜单，索引就会落到完全不同的槽位上。
        if (!quickShulker.canOpenFromInventory(mc)) {
            if (++shulkerReadyWait > SHULKER_READY_WAIT) {
                afterShulkers(mc);
                return;
            }
            mc.player.closeContainer();
            deferTicks = ANALYZE_SETTLE;
            return;
        }
        shulkerReadyWait = 0;

        Inventory inv = mc.player.getInventory();
        while (!shulkerQueue.isEmpty()) {
            int slot = shulkerQueue.remove(0);
            ItemStack stack = inv.getItem(slot);
            if (!QuickShulkerIntegration.isOpenableShulkerBox(stack)
                    || !shulkerHoldsSomethingNeeded(mc, stack)) {
                continue;
            }
            if (quickShulker.openShulkerBox(QuickShulkerIntegration.menuSlotForInventorySlot(slot))) {
                shulkerOpenWait = SHULKER_OPEN_WAIT;
                transferCooldown = 0;
                dryTicks = 0;
                state = State.SHULKER_TAKE;
                return;
            }
        }

        afterShulkers(mc);
    }

    private void tickShulkerTake(Minecraft mc) {
        if (!(mc.player.containerMenu instanceof ShulkerBoxMenu)) {
            if (--shulkerOpenWait <= 0) {
                MessageUtil.sendActionBar(mc, "playercontrolpp.message.restock.shulker_open_failed");
                state = State.SHULKER_OPEN;
            }
            return;
        }

        if (transferCooldown > 0) return;

        if (isInventoryFull(mc)) {
            mc.player.closeContainer();
            shulkerQueue.clear();
            state = State.SHULKER_OPEN;
            deferTicks = ANALYZE_SETTLE;
            return;
        }

        if (takeOneNeeded(mc, mc.player.containerMenu)) {
            dryTicks = 0;
            transferCooldown = 2;
            return;
        }

        if (++dryTicks >= MAX_DRY_TICKS) {
            mc.player.closeContainer();
            state = State.SHULKER_OPEN;
            deferTicks = ANALYZE_SETTLE;
        }
    }

    private void afterShulkers(Minecraft mc) {
        if (mc.player != null) {
            mc.player.closeContainer();
        }
        // 还缺料、而且还有没跑过的容器？那就跑一趟；否则收尾——再绕一圈只会在两个阶段之间弹来弹去。
        if (!containerTripDone && anythingStillNeeded(mc)) {
            startContainerTrip(mc);
            return;
        }
        endCycle(mc);
    }

    // ---- Cycle end ----

    /** 一轮续料结束：报告结果、防死循环，然后让建造重新跑起来。 */
    private void endCycle(Minecraft mc) {
        if (mc.player != null) {
            mc.player.closeContainer();
        }

        if (cycleGained > 0) {
            noGainCycles = 0;
            MessageUtil.sendActionBar(mc, "playercontrolpp.message.restock.stock_complete");
        } else {
            noGainCycles++;
            MessageUtil.sendActionBar(mc, "playercontrolpp.message.restock.nothing_found");
            if (noGainCycles >= MAX_NO_GAIN_CYCLES) {
                MessageUtil.sendActionBar(mc, "playercontrolpp.message.restock.no_progress");
                stop(null);
                return;
            }
        }

        state = State.FINISHING;
        deferTicks = ANALYZE_SETTLE + 1;
    }

    /**
     * 在最后一个容器关掉之后一两 tick 才跑，保证「挪材料上快捷栏」看到的物品栏与服务端一致。
     */
    private void tickFinishing(Minecraft mc) {
        promoteToHotbar(mc, materials.wantedItems());
        resumeOrRelaunch(mc);
    }

    /** 建造进程活过了这轮续料就 resume，否则重新启动。 */
    private void resumeOrRelaunch(Minecraft mc) {
        if (!builderCancelled && baritone.isBuilderActive() && baritone.resumeBuilder()) {
            MessageUtil.sendActionBar(mc, "playercontrolpp.message.restock.build_resumed");
            state = State.MONITORING;
            deferTicks = BUILD_SETTLE;
            return;
        }
        relaunchBuilder(mc);
    }

    private void relaunchBuilder(Minecraft mc) {
        baritone.cancelPathing();
        if (mc.player != null) {
            mc.player.closeContainer();
        }
        currentContainerTarget = null;
        sourceMenu = null;
        containerQueue.clear();
        shulkerQueue.clear();

        if (!(layers.isActive() ? layers.relaunch() : baritone.startLitematicaBuild(0))) {
            MessageUtil.sendActionBar(mc, "playercontrolpp.message.restock.build_failed");
            stop(null);
            return;
        }

        builderCancelled = false;
        MessageUtil.sendActionBar(mc, "playercontrolpp.message.restock.build_restarted");
        // 直接回到监控：startLitematicaBuild 只有在进程真的跑起来时才报成功；
        // 如果蓝图其实已经建完，建造进程会自己变成非活动，监控那边会把它报成「已完成」。
        state = State.MONITORING;
        deferTicks = BUILD_SETTLE;
    }

    // ---- Transfers ----

    /**
     * 从打开的界面里挪出一组「玩家缺得最狠」的材料。
     *
     * <p>每次都挑满足度最低的那种，缺口就会轮流被补上，而不是让列表里第一种材料把所有空格占满。
     *
     * @return 物品栏真的多出东西了才返回 true。
     */
    private boolean takeOneNeeded(Minecraft mc, AbstractContainerMenu menu) {
        RestockMaterials.Selection selection = materials.selectLooseStack(menu.slots,
                slot -> slot.container != mc.player.getInventory(), item -> looseCount(mc, item));
        if (selection == null) return false;

        try {
            int before = looseCount(mc, selection.item());
            SlotTransfer.toPlayer(mc, selection.slot(), materials.gapFor(selection.item(), before));
            // 此处检查客户端预测的进展，后续仍按原有间隔等待服务端同步。
            if (looseCount(mc, selection.item()) > before) {
                cycleGained++;
                return true;
            }
        } catch (Exception ignored) {
            // 槽位在扫描与点击之间消失了；交给空转计数处理。
        }
        return false;
    }

    /**
     * 把装有所需材料的整个潜影盒从打开的容器里拿走。盒子等这趟跑完、玩家站住、
     * 没有别的界面挡着时再开。
     */
    private boolean takeShulkerBox(Minecraft mc, AbstractContainerMenu menu) {
        if (shulkersTaken >= MAX_SHULKERS_PER_CYCLE) return false;

        for (Slot slot : menu.slots) {
            if (slot.container == mc.player.getInventory()) continue;
            ItemStack stack = slot.getItem();
            if (stack.isEmpty() || !ItemUtil.isShulkerBox(stack)) continue;
            if (!shulkerHoldsSomethingNeeded(mc, stack)) continue;

            try {
                if (SlotTransfer.toPlayer(mc, slot, 1) == 0) continue;
                shulkersTaken++;
                cycleGained++;
                return true;
            } catch (Exception ignored) {
                // 同上——按一次空转处理。
            }
        }
        return false;
    }

    /**
     * 把需要的材料从主背包挪到空的快捷栏格。
     *
     * <p>只用空格：把玩家自己放在快捷栏的东西挤掉，可能挤走 Baritone 清方块要用的镐子，
     * 那是拿一种卡住换另一种卡住。
     *
     * @return 挪了几组。
     */
    private int promoteToHotbar(Minecraft mc, List<Item> wanted) {
        if (wanted.isEmpty() || mc.player == null) return 0;
        // 槽位索引只有相对服务端当前打开的菜单才有意义。
        if (mc.player.containerMenu != mc.player.inventoryMenu) return 0;

        Inventory inv = mc.player.getInventory();
        int moved = 0;

        for (Item item : wanted) {
            if (hotbarCount(inv, item) > 0) continue;

            int source = -1;
            for (int i = PlayerUtil.HOTBAR_SIZE; i < Inventory.INVENTORY_SIZE; i++) {
                if (ItemUtil.is(inv.getItem(i), item)) {
                    source = i;
                    break;
                }
            }
            if (source < 0) continue;

            int target = -1;
            for (int i = 0; i < PlayerUtil.HOTBAR_SIZE; i++) {
                if (inv.getItem(i).isEmpty()) {
                    target = i;
                    break;
                }
            }
            if (target < 0) break; // 快捷栏满了，不挤掉玩家的东西就无能为力

            // 在 InventoryMenu 空间里主背包保持原索引，所以 source 同时就是界面槽位；
            // 交换按钮就是快捷栏下标本身。
            SlotActionCompat.swapWithHotbar(mc, mc.player.inventoryMenu.containerId, source, target);
            moved++;
        }

        return moved;
    }

    // ---- Helpers ----

    private static boolean usesCache() {
        return Configs.Restocks.RESTOCK_CONTAINER_SOURCE.getOptionListValue() == RestockContainerSource.CHEST_TRACKER;
    }

    private static boolean shulkerModeEnabled() {
        return Configs.Restocks.RESTOCK_SHULKER_MODE.getBooleanValue();
    }

    private boolean anythingStillNeeded(Minecraft mc) {
        return materials.anyMissing(item -> looseCount(mc, item));
    }

    private boolean shulkerHoldsSomethingNeeded(Minecraft mc, ItemStack shulkerBox) {
        return materials.boxContainsMissing(shulkerBox, item -> looseCount(mc, item));
    }

    /**
     * {@code item} 在 Baritone 真正取用的 36 个散装格里有多少个。
     *
     * <p>刻意不用 Litematica 的 {@code countAvailable}——它把潜影盒和收纳袋里的也折进去，
     * 一盒石头会被读成「石头充足」，而建造那边其实一个都放不出来。
     */
    private int looseCount(Minecraft mc, Item item) {
        return ItemUtil.countLoose(mc.player, item);
    }

    private static int hotbarCount(Inventory inv, Item item) {
        int count = 0;
        for (int i = 0; i < PlayerUtil.HOTBAR_SIZE; i++) {
            ItemStack stack = inv.getItem(i);
            if (ItemUtil.is(stack, item)) count += stack.getCount();
        }
        return count;
    }

    private boolean isInventoryFull(Minecraft mc) {
        return PlayerUtil.isInventoryFull(mc.player);
    }
}
