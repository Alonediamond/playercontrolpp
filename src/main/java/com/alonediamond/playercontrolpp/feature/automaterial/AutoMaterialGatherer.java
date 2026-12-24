package com.alonediamond.playercontrolpp.feature.automaterial;

import com.alonediamond.playercontrolpp.compat.CraftingRecipes;
import com.alonediamond.playercontrolpp.config.Configs;
import com.alonediamond.playercontrolpp.config.choice.MaterialSource;
import com.alonediamond.playercontrolpp.config.choice.RawMaterialMode;
import com.alonediamond.playercontrolpp.feature.ClientFeature;
import com.alonediamond.playercontrolpp.feature.ContainerHighlightFeature;
import com.alonediamond.playercontrolpp.feature.FeatureRegistry;
import com.alonediamond.playercontrolpp.feature.automaterial.container.ContainerOpener;
import com.alonediamond.playercontrolpp.feature.automaterial.container.ContainerSearcher;
import com.alonediamond.playercontrolpp.feature.automaterial.container.ItemTransferExecutor;
import com.alonediamond.playercontrolpp.feature.automaterial.crafting.RawMaterialTask;
import com.alonediamond.playercontrolpp.feature.automaterial.crafting.RemainderStock;
import com.alonediamond.playercontrolpp.feature.automaterial.manual.ManualMaterialBatch;
import com.alonediamond.playercontrolpp.feature.automaterial.manual.ManualMaterialQueue;
import com.alonediamond.playercontrolpp.feature.automaterial.manual.ManualPreparationMode;
import com.alonediamond.playercontrolpp.feature.automaterial.manual.ManualRawMaterialPlan;
import com.alonediamond.playercontrolpp.feature.automaterial.material.MaterialItemEntry;
import com.alonediamond.playercontrolpp.feature.automaterial.material.MaterialListReader;
import com.alonediamond.playercontrolpp.feature.automaterial.mining.KnownMiningSurvey;
import com.alonediamond.playercontrolpp.feature.automaterial.navigation.BaritonePathingController;
import com.alonediamond.playercontrolpp.feature.automaterial.shulker.MixedBoxReturn;
import com.alonediamond.playercontrolpp.feature.automaterial.shulker.ShulkerBoxAccess;
import com.alonediamond.playercontrolpp.integration.BaritoneIntegration;
import com.alonediamond.playercontrolpp.integration.BaritoneOverrides;
import com.alonediamond.playercontrolpp.integration.ChestTrackerIntegration;
import com.alonediamond.playercontrolpp.integration.LitematListIntegration;
import com.alonediamond.playercontrolpp.integration.LitematicaIntegration;
import com.alonediamond.playercontrolpp.mixin.PlayercontrolppMixinPlugin;
import com.alonediamond.playercontrolpp.util.MessageUtil;
import com.alonediamond.playercontrolpp.util.ModLog;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;

import java.util.List;
import java.util.Map;

/** 自动备货入口和主状态机；生命周期、状态转换以及子任务衔接由本类统一拥有。 */
public final class AutoMaterialGatherer implements ClientFeature {
    private static final AutoMaterialGatherer INSTANCE = new AutoMaterialGatherer();
    public enum State {
        IDLE, ANALYZING, SEARCHING, PATHING, OPENING_CONTAINER,
        TRANSFERRING_ITEM, VERIFYING, NEXT_ITEM, COMPLETED, FAILED, STOPPED
    }
    private State state = State.IDLE;
    private boolean active;
    private boolean manualRun;
    private ManualPreparationMode manualPreparationMode = ManualPreparationMode.DIRECT;
    private final ManualMaterialQueue manualQueue = ManualMaterialQueue.getInstance();
    /** 仅当前自选批次的临时配方树，失败暂停时保留。目标总量统一从队列的活动批次读取。 */
    private ManualRawMaterialPlan rawPreparation;
    private int currentItemIndex;

    private final GatherContext ctx;
    private final MaterialListReader materialReader = new MaterialListReader();
    private final ContainerSearcher containerSearcher;
    private final BaritonePathingController pathingController;
    private final ContainerOpener containerOpener;
    private final ItemTransferExecutor transferExecutor;
    private final ShulkerBoxAccess shulkerAccess;
    private final RawMaterialTask rawMaterialTask;
    /** 追溯的两个前提只在第一次用到时检查一次，之后沿用结论。 */
    private boolean rawMaterialPrereqChecked;
    private boolean rawMaterialPrereqOk;
    private final GatherStorage storage;

    /** FAILED 转换没给原因时的兜底文案。 */
    private static final String DEFAULT_FAILURE_KEY = "playercontrolpp.message.baritone.pathing_stuck";

    private AutoMaterialGatherer() {
        ctx = new GatherContext();
        containerSearcher = new ContainerSearcher();
        pathingController = new BaritonePathingController(BaritoneIntegration.getInstance());
        containerOpener = new ContainerOpener();
        shulkerAccess = new ShulkerBoxAccess();
        storage = new GatherStorage(ctx, shulkerAccess);
        rawMaterialTask = new RawMaterialTask(shulkerAccess);
        transferExecutor = new ItemTransferExecutor(shulkerAccess);
    }

    public static AutoMaterialGatherer getInstance() { return INSTANCE; }

    public State getState() { return state; }

    /** 给调试器的只读观察入口。子任务运行时主状态会停留在上一个采集阶段。 */
    public String debugStatus() {
        if (!active) return "AutoMaterialGatherer=" + state;
        String status = "AutoMaterialGatherer=" + state + " item=" + ctx.targetItem() + " target=" + ctx.targetTotal();
        if (storage.tripActive() || storage.syncing() || storage.tracePackingRequested()) {
            status += " " + storage.debugStatus();
        }
        if (shulkerAccess.isActive()) status += " " + shulkerAccess.debugStatus();
        if (rawMaterialTask.isActive()) status += " " + rawMaterialTask.debugStatus();
        if (ctx.looseAcquisition() != null) status += " source=" + ctx.looseAcquisition().source();
        if (ctx.mixedBoxReturnClosing) status += " MixedBoxReturn=VERIFY";
        return status + " transferCooldown=" + ctx.transferCooldown;
    }

    public ManualPreparationMode manualPreparationMode() { return manualPreparationMode; }

    @Override
    public boolean isActive() { return active; }

    public boolean toggle() {
        if (active) {
            stop();
            return false;
        }
        return start();
    }

    private boolean start() { return start(false, false, ManualPreparationMode.DIRECT); }

    public boolean startManualQueue() { return startManualQueue(ManualPreparationMode.DIRECT); }
    public boolean startManualQueue(ManualPreparationMode mode) { return start(true, false, mode); }
    public boolean resumeManualQueue() { return start(true, true, manualPreparationMode); }

    private boolean start(boolean manual, boolean resume, ManualPreparationMode preparationMode) {
        ctx.client = Minecraft.getInstance();
        if (ctx.client.player == null || ctx.client.level == null) return false;

        if (active) return false;
        if (!resume && manualQueue.state() == ManualMaterialQueue.State.PAUSED) {
            MessageUtil.sendActionBar(ctx.client, "playercontrolpp.message.baritone.manual_paused");
            return false;
        }
        if (manual && preparationMode != ManualPreparationMode.DIRECT && !LitematListIntegration.getInstance().isLoaded()) {
            MessageUtil.sendActionBar(ctx.client, "playercontrolpp.message.baritone.manual_raw_missing");
            return false;
        }
        if ((!manual && !LitematicaIntegration.getInstance().isLoaded())
                || !BaritoneIntegration.getInstance().isLoaded() || !ChestTrackerIntegration.getInstance().isLoaded()) {
            MessageUtil.sendActionBar(ctx.client, manual ? "playercontrolpp.message.baritone.manual_mods_missing"
                    : "playercontrolpp.message.baritone.mods_missing");
            return false;
        }

        if (FeatureRegistry.containerTaskActive()) {
            MessageUtil.sendActionBar(ctx.client, "playercontrolpp.message.baritone.busy");
            return false;
        }
        pathingController.cancelPathing();
        containerOpener.closeAnyContainer(ctx.client);

        resetRunState();
        if (resume) ctx.resetBatch();
        else ctx.reset();
        manualRun = manual;
        if (!resume) {
            ctx.delivery.begin(ctx.client.player.getInventory()::getItem);
            manualPreparationMode = preparationMode;
            rawPreparation = null;
        }
        if (manual && !(resume ? manualQueue.resume(ctx::countAccounted) : manualQueue.start(ctx::countAccounted))) {
            MessageUtil.sendActionBar(ctx.client, manualQueue.state() == ManualMaterialQueue.State.PAUSED
                    ? "playercontrolpp.message.baritone.manual_paused" : "playercontrolpp.message.baritone.manual_empty");
            return false;
        }
        if (Configs.BaritoneSettings.PROTECT_GATHER_PATH.getBooleanValue()
                && !BaritoneIntegration.getInstance().protectGatherPath()) {
            setState(State.STOPPED, "playercontrolpp.message.baritone.protection_failed");
            return false;
        }
        active = true;
        state = State.IDLE;

        MessageUtil.sendActionBar(ctx.client, "playercontrolpp.message.baritone.started");
        return true;
    }

    public void stop() {
        if (manualRun) manualQueue.stop();
        ctx.delivery.clear();
        rawPreparation = null;
        MessageUtil.sendActionBar(ctx.client, "playercontrolpp.message.baritone.stopped");
        if (active) setState(State.STOPPED);
    }

    @Override
    public void onClientTick(Minecraft mc) {
        ctx.client = mc;
        if (!active) return;
        ContainerHighlightFeature.getInstance().setGatherTarget(highlightTarget());
        try {
            tickTask();
        } catch (Exception e) {
            ModLog.error("Auto material task failed at {} for {}", state, ctx.targetItem(), e);
            setState(State.STOPPED, "playercontrolpp.message.baritone.transfer_interrupted");
        }
    }

    /** 子任务接管时即使暂无目标，也不给上一个取料箱的高亮续期。 */
    private BlockPos highlightTarget() {
        if (shulkerAccess.isActive()) return shulkerAccess.recoveryTarget();
        if (storage.tripActive()) return storage.target();
        BlockPos workstation = rawMaterialTask.targetPosition();
        if (workstation != null || rawMaterialTask.ownsFlow()) return workstation;
        if (state == State.PATHING && ctx.currentPosIndex < ctx.foundPositions.size()) {
            return ctx.foundPositions.get(ctx.currentPosIndex);
        }
        if (state == State.OPENING_CONTAINER || state == State.TRANSFERRING_ITEM) return ctx.currentContainerTarget;
        return null;
    }

    @Override
    public void onWorldChange() {
        CraftingRecipes.clearCache();
        ctx.delivery.clear();
        manualQueue.stop();
        rawPreparation = null;
        if (active) {
            setState(State.STOPPED);
        }
    }

    public static boolean areAllThreeModsPresent() {
        return PlayercontrolppMixinPlugin.isBaritoneLoaded()
                && PlayercontrolppMixinPlugin.isLitematicaLoaded()
                && PlayercontrolppMixinPlugin.isChestTrackerLoaded();
    }

    private void analyze() {
        try {
            if (manualRun) {
                analyzeManualBatch();
                return;
            }
            MaterialListReader.Result result = materialReader.read(ctx.client.player);
            if (result.error() != null) {
                MessageUtil.sendActionBar(ctx.client, "playercontrolpp.message.baritone." + result.error());
                setState(State.STOPPED);
                return;
            }
            beginBatch(result.items());
        } catch (Exception e) {
            ModLog.warn("Unable to read material requirements", e);
            MessageUtil.sendActionBar(ctx.client, "playercontrolpp.message.baritone.analyze_error", e.toString());
            setState(State.STOPPED);
        }
    }

    private void analyzeManualBatch() {
        ManualMaterialQueue.ActiveBatch batch = manualQueue.activeBatch();
        if (batch == null) {
            setState(State.STOPPED);
            return;
        }
        if (manualPreparationMode != ManualPreparationMode.DIRECT && rawPreparation == null && !wantsWholeOrder()) {
            ManualMaterialBatch definition = manualQueue.batches().get(batch.index());
            ManualRawMaterialPlan analyzed = ManualRawMaterialPlan.analyze(definition);
            if (manualPreparationMode == ManualPreparationMode.RAW_THEN_CRAFT && analyzed.unsupportedRecipe()) {
                setState(State.STOPPED, "playercontrolpp.message.baritone.manual_raw_unsupported");
                return;
            }
            if (manualPreparationMode == ManualPreparationMode.RAW_ONLY) {
                Map<Item, Integer> reserves = ManualRawMaterialPlan.reserves(
                        definition, batch.targets(), manualQueue.completedTargets());
                manualQueue.replaceActiveTargets(analyzed.rawOnlyTargets(reserves, ctx::countAccounted));
            }
            // 分析与数量校验全部成功后才发布，恢复时不能把半成品计划当成完成的快照。
            rawPreparation = analyzed;
        }
        // RAW_ONLY 会替换活动批次，首次运行和暂停后恢复都读替换后的目标。
        beginBatch(manualQueue.activeBatch().targets());
    }

    private void beginBatch(List<MaterialItemEntry> targets) {
        ctx.requirements.replaceWith(targets);
        currentItemIndex = 0;
        // NEXT_ITEM 会跳过已满足条目，满包且材料已齐也能正常结束。
        if (!storage.beginBatch()) setState(State.NEXT_ITEM);
    }

    /** 换到下一个缺失物品，或者结束。 */
    private void nextItem() {
        if (ctx.remainderStock != null && ctx.transferCooldown > 0) return;
        transferExecutor.reset();

        // 开箱时可能顺带取齐其他条目，直接跳过它们，避免重复搜索。
        while (currentItemIndex < ctx.requirements.entries().size()) {
            MaterialItemEntry candidate = ctx.requirements.entries().get(currentItemIndex);
            if (ctx.countAccounted(candidate.item) < candidate.neededCount) break;
            currentItemIndex++;
        }

        if (currentItemIndex >= ctx.requirements.entries().size()) {
            if (storage.finishBatch()) return;
            if (manualRun && completeManualBatch()) return;
            setState(State.COMPLETED);
            return;
        }

        MaterialItemEntry entry = ctx.requirements.entries().get(currentItemIndex);
        ctx.setTarget(entry.item, entry.neededCount);
        ctx.resetTargetSearch();

        if (ctx.countAccounted(ctx.targetItem()) >= ctx.targetTotal()) {
            onCurrentTargetSatisfied();
            return;
        }

        if (wantsWholeOrder()) {
            startWholeOrderOrFallback();
            return;
        }
        if (ctx.remainderStock == null && isManualCraftBatch() && tryStartRawMaterialTask()) return;
        setState(State.SEARCHING);
    }

    private boolean isManualCraftBatch() {
        return manualRun && manualPreparationMode == ManualPreparationMode.RAW_THEN_CRAFT;
    }

    private boolean wantsWholeOrder() {
        if (ctx.remainderStock != null || !Configs.BaritoneSettings.USE_SUPPLY_SOLVER.getBooleanValue()
                || !Configs.BaritoneSettings.SOLVE_WHOLE_LIST.getBooleanValue()) return false;
        if (manualRun) return isManualCraftBatch();
        return Configs.BaritoneSettings.RAW_MATERIAL_CRAFT_MODE.getOptionListValue() != RawMaterialMode.DISABLED;
    }

    private void startWholeOrderOrFallback() {
        if (ctx.client.player.isCreative() || ctx.client.player.isSpectator() || !checkRawMaterialPrerequisites()) {
            try {
                continueWithRemainder(RemainderStock.withoutSnapshot(ctx), "unsupported");
            } catch (IllegalArgumentException invalid) {
                setState(State.STOPPED, "playercontrolpp.message.baritone.raw_material_solver_whole_floors");
            }
            return;
        }
        rawMaterialTask.startWholeOrder(ctx, manualRun ? manualQueue.completedTargets() : Map.of());
    }

    public void onWholeOrderFinished() {
        currentItemIndex = 0;
        setState(State.NEXT_ITEM);
    }

    public void continueWithRemainder(RemainderStock protection, String reason) {
        ctx.remainderStock = protection;
        currentItemIndex = 0;
        setState(State.NEXT_ITEM);
        MessageUtil.sendActionBar(ctx.client, "playercontrolpp.message.baritone.raw_material_solver_whole_" + reason);
    }

    /** 只有整批满足才推进；失败批次保留原目标，供玩家补充缓存后恢复。 */
    private boolean completeManualBatch() {
        boolean missing = ctx.requirements.entries().stream().anyMatch(entry -> ctx.countAccounted(entry.item) < entry.neededCount);
        if (missing) {
            manualQueue.failActiveBatch("incomplete");
            setState(State.STOPPED, "playercontrolpp.message.baritone.manual_paused");
            return true;
        }
        boolean nextReady = manualQueue.completeActiveBatch(ctx::countAccounted);
        if (!nextReady && manualQueue.state() == ManualMaterialQueue.State.RUNNING) {
            manualQueue.failActiveBatch("incomplete");
            setState(State.STOPPED, "playercontrolpp.message.baritone.manual_paused");
            return true;
        }
        rawPreparation = null;
        if (manualQueue.state() == ManualMaterialQueue.State.PAUSED) {
            setState(State.STOPPED, "playercontrolpp.message.baritone.manual_paused");
            return true;
        }
        if (manualQueue.activeBatch() == null) return false;
        resetRunState();
        ctx.resetBatch();
        ctx.delivery.beginBatch(ctx.client.player.getInventory()::getItem, ctx.extractionBoxSlots);
        setState(State.ANALYZING);
        return true;
    }

    /** 关闭容器后重新数一遍，然后决定推进还是换下一个位置。 */
    private void verifyTransfer() {
        if (ctx.transferCooldown > 0) return;
        if (ctx.isTargetSatisfied()) {
            onCurrentTargetSatisfied();
            return;
        }

        ctx.currentPosIndex++;
        ctx.adjacentContainerTargets = null;
        ctx.adjacentTryIndex = 0;

        if (ctx.currentPosIndex >= ctx.foundPositions.size()) {
            setState(State.SEARCHING);
        } else {
            pathingController.navigateTo(ctx.foundPositions.get(ctx.currentPosIndex), ctx, this, containerOpener);
        }
    }

    public void setState(State newState) {
        setState(newState, null);
    }

    /** 每次开始新一轮备货时调用：清掉只在单轮内有效的判断与中间状态。 */
    private void resetRunState() {
        storage.reset();
        transferExecutor.reset();
        rawMaterialPrereqChecked = false;
        rawMaterialPrereqOk = false;
        rawMaterialTask.cancel(ctx.client);
        ctx.clearMixedBoxReturn();
        ctx.mixedBoxReturnClosing = false;
    }

    /** 单项失败只结束当次交互，整轮停止或完成时才一并撤掉追溯和临时寻路设置。 */
    public void setState(State newState, String reasonKey) {
        state = newState;
        switch (newState) {
            case ANALYZING -> MessageUtil.sendActionBar(ctx.client, "playercontrolpp.message.baritone.analyzing");
            case SEARCHING -> MessageUtil.sendActionBar(ctx.client, "playercontrolpp.message.baritone.searching");
            case PATHING -> MessageUtil.sendActionBar(ctx.client, "playercontrolpp.message.baritone.pathing");
            case OPENING_CONTAINER -> MessageUtil.sendActionBar(ctx.client, "playercontrolpp.message.baritone.opening");
            case TRANSFERRING_ITEM -> MessageUtil.sendActionBar(ctx.client, "playercontrolpp.message.baritone.transferring");
            case COMPLETED -> finishRun();
            case FAILED -> failCurrentTarget(reasonKey);
            case STOPPED -> stopRun(reasonKey);
            case IDLE, VERIFYING, NEXT_ITEM -> { }
        }
    }

    private void finishRun() {
        long missing = ctx.requirements.entries().stream()
                .filter(entry -> ctx.countAccounted(entry.item) < entry.neededCount)
                .count();
        if (missing > 0) MessageUtil.sendActionBar(ctx.client, "playercontrolpp.message.baritone.incomplete", missing);
        else MessageUtil.sendActionBar(ctx.client, "playercontrolpp.message.baritone.completed");
        active = false;
        stopEverythingAndTasks();
    }

    private void failCurrentTarget(String reasonKey) {
        MessageUtil.sendActionBar(ctx.client, reasonKey != null ? reasonKey : DEFAULT_FAILURE_KEY);
        stopEverything();
        ctx.adjacentContainerTargets = null;
        ctx.adjacentTryIndex = 0;
    }

    private void stopRun(String reasonKey) {
        if (manualRun && manualQueue.state() == ManualMaterialQueue.State.RUNNING) {
            manualQueue.failActiveBatch(reasonKey);
        }
        if (reasonKey != null) MessageUtil.sendActionBar(ctx.client, reasonKey);
        active = false;
        stopEverythingAndTasks();
    }

    /** 取消寻路、关掉所有容器、松开全部模拟按键。单项失败（FAILED）时用这个，不影响正在跑的追溯任务。 */
    private void stopEverything() {
        pathingController.cancelPathing();
        containerOpener.closeAnyContainer(ctx.client);
        containerOpener.releaseKeys();
        shulkerAccess.releaseKeys();
    }

    /** 整轮备货结束时的收尾：额外取消追溯任务（它可能正开着合成界面或让 Baritone 挖着矿）。 */
    private void stopEverythingAndTasks() {
        KnownMiningSurvey.clear();
        ContainerHighlightFeature.getInstance().clearGatherTarget();
        storage.reset();
        ctx.sourceMenu = null;
        try {
            stopEverything();
            rawMaterialTask.cancel(ctx.client);
            ctx.clearLooseAcquisition();
            shulkerAccess.cancel(ctx.client);
            ctx.clearMixedBoxReturn();
        } finally {
            BaritoneOverrides.clear();
        }
    }

    /** 每个 tick 从上往下交接控制权。提前返回表示本 tick 已被对应子任务占用。 */
    private void tickTask() {
        if (ctx.client.player == null || ctx.client.level == null || ctx.client.player.isDeadOrDying()) {
            setState(State.STOPPED);
            return;
        }

        if (ctx.remainderStock != null && !ctx.remainderStock.settingsCurrent()) {
            setState(State.STOPPED, "playercontrolpp.message.baritone.raw_material_solver_whole_floor_changed");
            return;
        }

        if (storage.tripActive()) {
            handleStorageResult(storage.tickTrip());
            return;
        }

        if (shulkerAccess.isActive()) {
            handleShulkerAccessResult(shulkerAccess.tick(ctx));
            return;
        }

        if (storage.tracePackingRequested()) {
            ctx.clearMixedBoxReturn();
            ctx.mixedBoxReturnClosing = false;
            pathingController.cancelPathing();
            containerOpener.closeAnyContainer(ctx.client);
            storage.packAfterTrace();
            return;
        }
        if (storage.syncing()) {
            handleStorageResult(storage.tickSync());
            return;
        }

        // 追溯派发取料后由普通采集接管，但必须先排除已失效的固定来源。
        if (rawMaterialTask.discardStaleAcquisition(ctx, this)) return;
        if (rawMaterialTask.ownsFlow()) {
            rawMaterialTask.tick(ctx, this);
            return;
        }

        if (tickMixedBoxReturn()) return;

        tickContainerCooldown();
        advanceCollection();
    }

    private void advanceCollection() {
        switch (state) {
            case IDLE -> {
                if (active) setState(State.ANALYZING);
            }
            case ANALYZING -> analyze();
            case SEARCHING -> containerSearcher.search(ctx, this, containerOpener, pathingController);
            case PATHING -> pathingController.checkProgress(ctx, this, containerOpener);
            case TRANSFERRING_ITEM -> transferExecutor.transfer(ctx, this);
            case VERIFYING -> verifyTransfer();
            case NEXT_ITEM -> nextItem();
            case FAILED -> onCurrentTargetUnavailable();
            // 开箱结果由本 tick 前面的冷却计时器检查。
            case OPENING_CONTAINER, COMPLETED, STOPPED -> { }
        }
    }

    private void handleStorageResult(GatherStorage.Result result) {
        switch (result) {
            case WAIT -> { }
            case NEXT_ITEM -> setState(State.NEXT_ITEM);
            case RECHECK_TARGET -> continueAfterExtraction();
            case RETURN_BOX -> MixedBoxReturn.start(ctx, this, containerOpener);
            case INVENTORY_FULL -> setState(State.STOPPED, "playercontrolpp.message.baritone.inventory_full");
            case NO_SPACE -> setState(State.STOPPED, "playercontrolpp.message.storage.no_space");
            case INTERRUPTED -> setState(State.STOPPED, "playercontrolpp.message.baritone.transfer_interrupted");
        }
    }

    private boolean tickMixedBoxReturn() {
        if (!ctx.mixedBoxReturnClosing) return false;
        if (ctx.transferCooldown > 0) {
            ctx.transferCooldown--;
            return true;
        }
        MixedBoxReturn.verify(ctx, this);
        return true;
    }

    /** 冷却结束可在本 tick 转入取物；调用后仍继续执行主状态。 */
    private void tickContainerCooldown() {
        if (ctx.transferCooldown > 0) {
            ctx.transferCooldown--;
            if (ctx.containerJustOpened && ctx.transferCooldown <= 0) {
                ctx.containerJustOpened = false;
                containerOpener.checkOpenResult(ctx, this, pathingController);
            }
        }
    }

    /** 满包先结束当前容器操作，再尝试装盒或交付。 */
    public void onInventoryFull() {
        pathingController.cancelPathing();
        containerOpener.closeAnyContainer(ctx.client);
        containerOpener.releaseKeys();
        ctx.containerJustOpened = false;
        if (storage.makeRoom(state == State.NEXT_ITEM)) return;
        MessageUtil.sendActionBar(ctx.client, "playercontrolpp.message.baritone.inventory_full");
        setState(State.STOPPED);
    }

    public void requestTraceStorage(boolean resumeNextItem) {
        storage.requestTracePacking(resumeNextItem);
    }

    /** 顶层物品的"这个不要了"：跳过它，处理清单里的下一个。 */
    public void skipCurrentItem() {
        currentItemIndex++;
        setState(State.NEXT_ITEM);
    }

    // ---- 当前采集目标的统一出口 ----

    /**
     * 当前采集目标已经凑齐。
     *
     * <p>顶层物品直接推进到下一个；如果正处在原材料追溯途中，这是"某个子材料到手了"的信号，
     * 交给追溯任务继续推进它的计划。
     */
    public void onCurrentTargetSatisfied() {
        if (rawMaterialTask.isActive()) {
            rawMaterialTask.onSubItemDone(ctx, this);
            return;
        }
        currentItemIndex++;
        setState(State.NEXT_ITEM);
    }

    /**
     * 当前采集目标在箱子追踪缓存里彻底找不到了。
     *
     * <p>同样分两层：追溯途中的子材料交给追溯任务决定"去挖还是继续往下分解"；
     * 顶层物品则先按配置尝试追溯原材料，实在不行才跳过。
     *
     * <p>搜索针对当前物品；打开容器后仍会顺带收集其他缺料。排除集合随当前物品切换而清空。
     */
    public void onCurrentTargetUnavailable() {
        if (rawMaterialTask.isActive()) {
            rawMaterialTask.onSubItemUnavailable(ctx, this);
            return;
        }
        if (tryStartRawMaterialTask()) {
            return;
        }
        skipCurrentItem();
    }

    // ---- 原材料追溯 ----

    /**
     * 顶层物品搜不到时，按配置尝试"追溯原材料并合成"。
     *
     * @return true = 已经进入追溯流程
     */
    private boolean tryStartRawMaterialTask() {
        RawMaterialMode mode =
                (RawMaterialMode) Configs.BaritoneSettings.RAW_MATERIAL_CRAFT_MODE.getOptionListValue();
        if (mode == RawMaterialMode.DISABLED && !isManualCraftBatch()) return false;
        if (ctx.targetItem() == null) return false;
        // 追溯过一次还是凑不齐的物品不再重试，否则"搜不到 → 追溯 → 仍不够 → 再搜"会打转。
        if (ctx.tracedItems.contains(ctx.targetItem())) return false;

        int gap = ctx.targetTotal() - ctx.countAccounted(ctx.targetItem());
        if (gap <= 0) return false;

        if (!checkRawMaterialPrerequisites()) return false;

        if (manualRun && manualPreparationMode == ManualPreparationMode.RAW_ONLY) {
            // 只备临时表的叶子，不重新从叶子展开，避免越过玩家指定的白名单或追溯深度。
            if (mode != RawMaterialMode.WORLD_SEARCH) return false;
            String id = BuiltInRegistries.ITEM.getKey(ctx.targetItem()).toString();
            return rawMaterialTask.start(ctx, ctx.targetItem(), gap,
                    new LitematListIntegration.RawNode(id, gap, "base", List.of()));
        }
        return rawMaterialTask.start(ctx, ctx.targetItem(), gap,
                rawPreparation == null ? null : rawPreparation.rootFor(ctx.targetItem()));
    }

    /**
     * 追溯的两个前提：备货数据来源是「跟随LitematList清单」，且那边确实上传了清单。
     *
     * <p>不满足时只提示一次，然后按普通备货继续（作者确认：优化使用体验，不打断已有流程）。
     */
    private boolean checkRawMaterialPrerequisites() {
        if (rawMaterialPrereqChecked) return rawMaterialPrereqOk;
        rawMaterialPrereqChecked = true;

        if (!LitematListIntegration.getInstance().isLoaded()) return false;
        if (manualRun) {
            rawMaterialPrereqOk = true;
            return true;
        }
        if (Configs.BaritoneSettings.MATERIAL_LIST_SOURCE.getOptionListValue() != MaterialSource.LITEMATLIST) {
            MessageUtil.sendActionBar(ctx.client,
                    "playercontrolpp.message.baritone.raw_material_needs_source");
            rawMaterialPrereqOk = false;
            return false;
        }
        if (!LitematListIntegration.getInstance().isMaterialListAvailable()) {
            MessageUtil.sendActionBar(ctx.client,
                    "playercontrolpp.message.baritone.raw_material_no_list");
            rawMaterialPrereqOk = false;
            return false;
        }
        rawMaterialPrereqOk = true;
        return true;
    }

    /** 追溯任务跑完了一整份计划（不论顶层物品最终有没有凑齐）。 */
    public void onRawMaterialTaskFinished() {
        continueAfterExtraction();
    }

    /** 绑定的取料计划失效后先结束原容器操作，避免下一份计划沿用旧菜单。 */
    public void cancelRawMaterialAcquisition() {
        stopEverything();
        ctx.containerJustOpened = false;
        ctx.openAttemptCount = 0;
        ctx.currentContainerTarget = null;
        ctx.transferCooldown = 0;
        ctx.clearLooseAcquisition();
    }

    // ---- 开盒取物之后的收尾 ----

    /** 开盒取物（以及把盒子还回去）之后重新核对当前物品，决定继续搜索还是换下一个。 */
    public void continueAfterExtraction() {
        if (ctx.storageAfterExtraction) {
            ctx.storageAfterExtraction = false;
            onInventoryFull();
            return;
        }
        if (ctx.targetItem() == null || wantsWholeOrder() && !rawMaterialTask.isActive()) {
            setState(State.NEXT_ITEM);
            return;
        }
        if (ctx.isTargetSatisfied()) {
            onCurrentTargetSatisfied();
        } else {
            setState(State.SEARCHING);
        }
    }

    /** 潜影盒存取子状态机的结果处理。 */
    private void handleShulkerAccessResult(ShulkerBoxAccess.StorageResult result) {
        switch (result) {
            case DONE -> {
                // 工作站要求的拆盒要立即交还追溯任务，只有常规存取才等库存同步。
                if (!rawMaterialTask.isWaitingForUnpack()) {
                    storage.awaitInventorySync();
                } else if (ctx.storageAfterExtraction) {
                    ctx.storageAfterExtraction = false;
                    rawMaterialTask.handleCraftInventoryFull(ctx, this);
                } else {
                    rawMaterialTask.onUnpackFinished(ctx, this);
                }
            }
            case SKIPPED -> handleStorageResult(storage.resume());
            case FAILED -> {
                shulkerAccess.cancel(ctx.client);
                setState(State.STOPPED);
            }
            case ACTIVE -> { }
        }
    }
}
