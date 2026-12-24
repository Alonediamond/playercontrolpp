package com.alonediamond.playercontrolpp.feature.automaterial.restock;

import com.alonediamond.playercontrolpp.config.Configs;
import com.alonediamond.playercontrolpp.config.choice.BuildLayerMode;
import com.alonediamond.playercontrolpp.config.choice.BuildMatchMode;
import com.alonediamond.playercontrolpp.feature.ClientFeature;
import com.alonediamond.playercontrolpp.feature.ContainerHighlightFeature;
import com.alonediamond.playercontrolpp.feature.FeatureRegistry;
import com.alonediamond.playercontrolpp.integration.BaritoneIntegration;
import com.alonediamond.playercontrolpp.integration.BaritoneOverrides;
import com.alonediamond.playercontrolpp.integration.ChestTrackerIntegration;
import com.alonediamond.playercontrolpp.integration.LitematicaIntegration;
import com.alonediamond.playercontrolpp.integration.QuickShulkerIntegration;
import com.alonediamond.playercontrolpp.util.ItemUtil;
import com.alonediamond.playercontrolpp.util.MessageUtil;
import com.alonediamond.playercontrolpp.util.ModLog;
import com.alonediamond.playercontrolpp.util.PlayerUtil;

import net.minecraft.client.Minecraft;
import net.minecraft.world.inventory.ShulkerBoxMenu;

import java.util.List;

/**
 * 建造生命周期和续料调度。每次暂停先查随身盒，仍缺料时出门一趟，回来再拆带回的盒子。
 * {@link RestockContainerTrip} 管世界容器，{@link RestockInventory} 管槽位，
 * {@link LayerBuildController} 独立核验投影层。
 */
public class AutoRestockFeature implements ClientFeature {

    /** 潜行切换启用状态，普通点击添加或移除标记。 */
    public static void onMarkContainer() {
        MarkedContainerManager.getInstance().mark(Minecraft.getInstance());
    }

    public static void onOneClickBuild() {
        getInstance().startOneClick();
    }

    private static final AutoRestockFeature INSTANCE = new AutoRestockFeature();

    private AutoRestockFeature() {}

    public static AutoRestockFeature getInstance() { return INSTANCE; }

    enum State {
        IDLE, MONITORING, ANALYZING, CONTAINER_TRIP, SHULKER_OPEN, SHULKER_TAKE, FINISHING
    }

    private static final int ANALYZE_SETTLE = 2; // 清单刷新或关菜单后等待的 tick 数
    private static final int BUILD_SETTLE = 10; // 启动或恢复后先给 builder 的 tick 数
    private static final int SHULKER_OPEN_WAIT = 20; // QuickShulker 发包后等待菜单的 tick 数
    private static final int SHULKER_READY_WAIT = 40; // 发包前等待回到玩家菜单的检查次数

    private final BaritoneIntegration baritone = BaritoneIntegration.getInstance();
    private final LitematicaIntegration litematica = LitematicaIntegration.getInstance();
    private final QuickShulkerIntegration quickShulker = QuickShulkerIntegration.getInstance();
    private final LayerBuildController layers = new LayerBuildController();
    private final RestockMaterials materials = new RestockMaterials();
    private final RestockCycle cycle = new RestockCycle();
    private final RestockInventory inventory = new RestockInventory(materials, cycle);
    private final RestockContainerTrip trip = new RestockContainerTrip(inventory, cycle);

    private State state = State.IDLE;
    private boolean active;
    private boolean waitingForLayerChunks;
    private int deferTicks;
    private int shulkerOpenWait;
    private int shulkerReadyWait;

    @Override
    public boolean isActive() { return active; }

    /** 在 tickRestock 断点观察当前层、行程和 builder 恢复条件，不读取实时菜单或触发扫描。 */
    public String debugStatus() {
        String status = "AutoRestockFeature=" + state + " deferTicks=" + deferTicks;
        if (layers.isActive()) status += " layerY=" + layers.layerY() + " waitingForChunks=" + waitingForLayerChunks;
        if (state == State.CONTAINER_TRIP) status += " " + trip.debugStatus();
        return status + " leftForContainers=" + cycle.leftForContainers();
    }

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

        // 先查本 tick 的禁取标记，途中被拉黑时不再高亮、等待或点击该箱。
        boolean visiting = state == State.CONTAINER_TRIP;
        if (visiting && trip.targetBlocked(mc)) {
            handleTripResult(mc, trip.skipTarget(mc));
            return;
        }
        ContainerHighlightFeature.getInstance().setGatherTarget(visiting ? trip.target() : null);
        if (deferTicks > 0) {
            deferTicks--;
            return;
        }
        cycle.tickCooldown();

        switch (state) {
            case IDLE -> {} // active 时不可达
            case MONITORING -> tickMonitoring(mc);
            case ANALYZING -> doAnalyze(mc);
            case CONTAINER_TRIP -> handleTripResult(mc, trip.tick(mc));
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

    /** 再按一次热键会停止正在运行的建造。 */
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

        if (FeatureRegistry.containerTaskActive()) {
            MessageUtil.sendActionBar(mc, "playercontrolpp.message.baritone.busy");
            return;
        }
        if (RestockContainerTrip.usesCache() && !ChestTrackerIntegration.getInstance().isLoaded()) {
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
        // 普通模式可接管玩家已启动的 builder，逐层模式必须替换成单层蓝图。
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
        cycle.reset();
        materials.clear();
        trip.clear();
        inventory.clearShulkers();
        shulkerOpenWait = 0;
        shulkerReadyWait = 0;
    }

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
            // builder 已结束时仍需等世界扫描确认，不能仅凭进程终止翻层。
            if (!baritone.isBuilderActive() || !layers.canAnalyze()) return;
        }
        // 普通模式下，builder 完成或被外部取消都会结束监控。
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
        cycle.begin();
        materials.clear();
        trip.clear();
        inventory.clearShulkers();

        if (!readMaterialList(mc)) {
            MessageUtil.sendActionBar(mc, "playercontrolpp.message.restock.no_material_list");
            stop(null);
            return;
        }

        if (materials.needs().isEmpty()) {
            handlePauseWithoutShortage(mc);
            return;
        }

        int candidates = inventory.canUseShulkers() ? inventory.collectShulkerCandidates(mc) : 0;
        if (candidates > 0) {
            MessageUtil.sendActionBar(mc, "playercontrolpp.message.restock.shulker_found", candidates);
            state = State.SHULKER_OPEN;
            return;
        }

        startContainerTrip(mc);
    }

    /** allowInventory 关闭时，主背包里的材料可能需要先挪到快捷栏。 */
    private void handlePauseWithoutShortage(Minecraft mc) {
        int promoted = inventory.promoteToHotbar(mc);
        cycle.finishHotbarOnly(promoted);
        if (promoted > 0) {
            MessageUtil.sendActionBar(mc, "playercontrolpp.message.restock.hotbar_promoted", promoted);
        } else if (cycle.stalled()) {
            MessageUtil.sendActionBar(mc, baritone.allowsInventory()
                    ? "playercontrolpp.message.restock.paused_unreachable"
                    : "playercontrolpp.message.restock.paused_hotbar_full");
            stop(null);
            return;
        }
        resumeOrRelaunch(mc);
    }

    /** 投影 countMissing 是世界缺量，背包只扣实际散装。逐层核验可能只有空气清理，允许空清单。 */
    private boolean readMaterialList(Minecraft mc) {
        try {
            List<LitematicaIntegration.MaterialEntry> entries;
            if (layers.isActive()) {
                entries = layers.materialNeeds();
            } else {
                if (litematica.getMaterialList() == null) return false;
                entries = litematica.getMaterialListEntries(mc.player);
                if (entries.isEmpty()) return false;
            }
            int stacks = Math.max(1, Configs.Restocks.RESTOCK_STACKS_PER_ITEM.getIntegerValue());
            materials.replaceWith(entries, stacks, item -> ItemUtil.countLoose(mc.player, item));
            return true;
        } catch (Exception e) {
            ModLog.warn("Auto-restock: failed to read Litematica material list", e);
            return false;
        }
    }

    private void startContainerTrip(Minecraft mc) {
        String error = trip.prepare(mc, materials.needs());
        if (error != null) {
            stop(error);
            return;
        }

        // 只有找到候选才取消暂停中的 builder。onLostControl 会丢弃蓝图，回程必须重新提交。
        baritone.cancelPathing();
        cycle.leaveForContainers();
        handleTripResult(mc, trip.start(mc, materials.needs().size()));
    }

    private void handleTripResult(Minecraft mc, RestockContainerTrip.Result result) {
        switch (result) {
            case ACTIVE -> state = State.CONTAINER_TRIP;
            case DONE -> afterContainers(mc);
            case INVENTORY_FULL -> {
                MessageUtil.sendActionBar(mc, "playercontrolpp.message.restock.inventory_full");
                endCycle(mc);
            }
            case INTERRUPTED -> stop("playercontrolpp.message.baritone.transfer_interrupted");
        }
    }

    private void afterContainers(Minecraft mc) {
        if (mc.player != null) mc.player.closeContainer();
        if (inventory.canUseShulkers() && inventory.anythingStillNeeded(mc)
                && inventory.collectShulkerCandidates(mc) > 0) {
            baritone.cancelPathing();
            state = State.SHULKER_OPEN;
            deferTicks = ANALYZE_SETTLE;
            return;
        }
        endCycle(mc);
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

        if (inventory.openNextShulker(mc)) {
            shulkerOpenWait = SHULKER_OPEN_WAIT;
            cycle.beginMenu();
            state = State.SHULKER_TAKE;
            return;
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

        if (cycle.coolingDown()) return;

        if (PlayerUtil.isInventoryFull(mc.player)) {
            mc.player.closeContainer();
            inventory.clearShulkers();
            state = State.SHULKER_OPEN;
            deferTicks = ANALYZE_SETTLE;
            return;
        }

        if (inventory.takeLoose(mc, mc.player.containerMenu)) return;
        if (cycle.recordMissAndCheckLimit()) {
            mc.player.closeContainer();
            state = State.SHULKER_OPEN;
            deferTicks = ANALYZE_SETTLE;
        }
    }

    private void afterShulkers(Minecraft mc) {
        if (mc.player != null) {
            mc.player.closeContainer();
        }
        // 开完带回来的盒子就收尾，同一轮不再往返。
        if (!cycle.leftForContainers() && inventory.anythingStillNeeded(mc)) {
            startContainerTrip(mc);
            return;
        }
        endCycle(mc);
    }

    /** 无进展达到上限时停止，否则等关箱同步后再整理快捷栏。 */
    private void endCycle(Minecraft mc) {
        if (mc.player != null) {
            mc.player.closeContainer();
        }

        cycle.finish();
        if (cycle.gained()) {
            MessageUtil.sendActionBar(mc, "playercontrolpp.message.restock.stock_complete");
        } else {
            MessageUtil.sendActionBar(mc, "playercontrolpp.message.restock.nothing_found");
            if (cycle.stalled()) {
                MessageUtil.sendActionBar(mc, "playercontrolpp.message.restock.no_progress");
                stop(null);
                return;
            }
        }

        state = State.FINISHING;
        deferTicks = ANALYZE_SETTLE + 1;
    }

    /** 等最后一次关箱后的物品栏同步，再整理快捷栏。 */
    private void tickFinishing(Minecraft mc) {
        inventory.promoteToHotbar(mc);
        resumeOrRelaunch(mc);
    }

    /** 建造进程活过了这轮续料就 resume，否则重新启动。 */
    private void resumeOrRelaunch(Minecraft mc) {
        if (!cycle.leftForContainers() && baritone.isBuilderActive() && baritone.resumeBuilder()) {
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
        trip.clear();
        inventory.clearShulkers();

        if (!(layers.isActive() ? layers.relaunch() : baritone.startLitematicaBuild(0))) {
            MessageUtil.sendActionBar(mc, "playercontrolpp.message.restock.build_failed");
            stop(null);
            return;
        }

        MessageUtil.sendActionBar(mc, "playercontrolpp.message.restock.build_restarted");
        state = State.MONITORING;
        deferTicks = BUILD_SETTLE;
    }
}
