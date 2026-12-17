package com.alonediamond.playercontrolpp.feature.automaterial.crafting;

import com.alonediamond.playercontrolpp.compat.CraftingRecipes;
import com.alonediamond.playercontrolpp.compat.RegistryCompat;
import com.alonediamond.playercontrolpp.config.Configs;
import com.alonediamond.playercontrolpp.config.RawMaterialMode;
import com.alonediamond.playercontrolpp.feature.automaterial.AutoMaterialGatherer.State;
import com.alonediamond.playercontrolpp.feature.automaterial.AutoMaterialGatherer;
import com.alonediamond.playercontrolpp.feature.automaterial.GatherContext;
import com.alonediamond.playercontrolpp.feature.automaterial.crafting.CraftBatchActions.Balance;
import com.alonediamond.playercontrolpp.feature.automaterial.crafting.CraftBatchActions.Craft;
import com.alonediamond.playercontrolpp.feature.automaterial.crafting.CraftBatchActions.Fetch;
import com.alonediamond.playercontrolpp.feature.automaterial.crafting.CraftBatchActions.Step;
import com.alonediamond.playercontrolpp.feature.automaterial.crafting.RawMaterialPlan.Frame;
import com.alonediamond.playercontrolpp.feature.automaterial.mining.MiningSources;
import com.alonediamond.playercontrolpp.feature.automaterial.shulker.ShulkerBoxAccess;
import com.alonediamond.playercontrolpp.integration.BaritoneIntegration;
import com.alonediamond.playercontrolpp.integration.BaritoneOverrides;
import com.alonediamond.playercontrolpp.integration.LitematListIntegration.RawNode;
import com.alonediamond.playercontrolpp.integration.LitematListIntegration;
import com.alonediamond.playercontrolpp.integration.QuickShulkerIntegration;
import com.alonediamond.playercontrolpp.util.ItemUtil;
import com.alonediamond.playercontrolpp.util.MessageUtil;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * 「材料备货追溯原材料并合成」的执行器。
 *
 * <p>顶层物品在箱子追踪里搜不到时启动：拿 LitematList 的配方树把"还缺的这些"向下分解，
 * 再后序地把每一层做出来——先保证子材料到手（能从缓存拿就从缓存拿、能挖就挖、能分解就再往下分解），
 * 子材料齐了才用工作台/切石机把这一层合成出来。
 *
 * <h3>子材料的采集复用主状态机</h3>
 * 每一层的子材料并不自己写一套"搜索→寻路→开箱→取物"，而是把
 * {@code ctx.setTarget(item, total)} 临时指向它，然后交给主状态机的
 * {@code SEARCHING…VERIFYING} 跑；采完（或确认拿不到）由主状态机回调
 * {@link #onSubItemDone} / {@link #onSubItemUnavailable} 回到计划上来。
 *
 * <h3>预留额度</h3>
 * 清单上的每个物品都有一个"必须保留"的目标量。合成只能消耗
 * {@code 持有量 − 目标量} 的那部分富余；富余不够就先把差额当新的采集任务补上。
 * 否则"用箱子合成漏斗"会把刚为清单备好的箱子吃掉。
 */
public final class RawMaterialTask {

    /**
     * 同一层合成前最多开几次盒子取料。
     *
     * <p>子材料可能各自被自动存盒（背包满时），原则上每个都值得取一次；
     * 但也要有上限，免得在"取不出来"的盒子上反复开关。
     */
    private static final int MAX_UNPACKS_PER_FRAME = 4;
    private static final int RECIPE_UNLOCK_WAIT_TICKS = 40;
    private static final String SOLVER_MESSAGE = "playercontrolpp.message.baritone.raw_material_solver_";

    private enum Stage {
        IDLE,
        /** 正在决定"下一个要保证的子材料"或发起合成。 */
        GATHER,
        OPTIMIZE,
        EXECUTE_PLAN,
        EXACT_CRAFT,
        /** 来源快照尚未就绪；空的处理中结果不能当成挖不到。 */
        SURVEY,
        /** 已经把某个子材料交给主状态机去采集，等它的回调。 */
        DISPATCHED,
        /** 正在用 Baritone 挖。 */
        MINING,
        /** 等"把材料从背包内的潜影盒里取出来"这一次做完。 */
        WAIT_UNPACK,
        /** 正在合成。 */
        CRAFT
    }

    private final LitematListIntegration litematlist = LitematListIntegration.getInstance();
    private final BaritoneIntegration baritone = BaritoneIntegration.getInstance();
    private final ShulkerBoxAccess shulkerAccess;
    private final CraftingController crafting = new CraftingController();
    /** 已经提示过"无法获得"的物品，同一轮不重复刷屏。 */
    private final Set<Item> unobtainableWarned = new HashSet<>();

    public RawMaterialTask(ShulkerBoxAccess shulkerAccess) {
        this.shulkerAccess = shulkerAccess;
    }

    private Stage stage = Stage.IDLE;
    private final RawMaterialPlan plan = new RawMaterialPlan();
    private OptimizedCraftBatch optimized;
    /** 整单独占本次执行；失败后不能再让逐项追溯消耗同一份库存。 */
    private Map<Item, Integer> wholeOrderReserves;
    private WholeOrderWait wholeOrderWait;
    private final Deque<Step> optimizedSteps = new ArrayDeque<>();
    private final Set<BlockPos> failedSources = new HashSet<>();
    private boolean optimizeBatches;
    private boolean replanUsed;
    private boolean feasibleLimitShown;
    private int exactOperations;
    private int boundCloseWaitTicks;
    private boolean verifyClosedMenu;

    /** 本次追溯的顶层物品；失败时记进 ctx.tracedItems，避免反复重试。 */
    private Item rootItem;

    // 已经派出去的那一项
    private Item dispatchedItem;
    private RawNode dispatchedNode;
    private int dispatchedNeed;
    private int dispatchedTarget;
    private boolean dispatchedIsRoot;

    // 挖矿进度
    private int mineLastCount;
    private int mineStallTicks;
    /** 当前挖的是 {@link MiningSources#blocksFor} 返回列表里的第几个方块。 */
    private int mineSourceIndex;
    private List<String> mineSources = List.of();
    private BlockPos mineOrigin;
    private int mineAttemptTicks;
    /** 本次运行是否已经提示过"没有可用工作站"，同一条提示不刷屏。 */
    private boolean craftingWarned;

    public BlockPos targetPosition() { return this.crafting.targetPosition(); }

    public boolean isActive() {
        return this.stage != Stage.IDLE;
    }

    /**
     * @return 现在要不要由本任务接管 tick。派子材料给主状态机之后（{@link Stage#DISPATCHED}）
     *         必须让路，否则主状态机的搜索/开箱状态永远不会被执行。
     */
    public boolean ownsFlow() {
        return isActive() && this.stage != Stage.DISPATCHED && this.stage != Stage.WAIT_UNPACK;
    }

    /** @return 正交给潜影盒存取子状态机"把材料取出来"，主状态机据此把 DONE 交回给本任务。 */
    public boolean isWaitingForUnpack() {
        return this.stage == Stage.WAIT_UNPACK;
    }

    /**
     * 为一个顶层物品建立计划并开始执行。
     *
     * @param gap 这个物品还差多少个（= 需求总量 − 当前持有）
     * @return false = 建不出计划（没有配方 / 是白名单材料又挖不到），调用方按原逻辑跳过该物品
     */
    public boolean start(GatherContext ctx, Item item, int gap) {
        return start(ctx, item, gap, null);
    }

    public void startWholeOrder(GatherContext ctx, Map<Item, Integer> completed) {
        reset();
        rootItem = ctx.targetItem();
        wholeOrderWait = new WholeOrderWait(System.nanoTime(), Configs.BaritoneSettings.SOLVER_WHOLE_WAIT_SECONDS.getIntegerValue());
        wholeOrderReserves = Map.copyOf(completed);
        startWholeOrderCapture(ctx);
        MessageUtil.sendActionBar(ctx.client, SOLVER_MESSAGE + "whole_search");
    }

    private void startWholeOrderCapture(GatherContext ctx) {
        optimized = new OptimizedCraftBatch(ctx, rootItem, null, ctx.targetFor(rootItem), failedSources, wholeOrderReserves, wholeOrderWait);
        stage = Stage.OPTIMIZE;
    }

    /** 手工批次复用临时分析得到的树；执行数量仍按当前缺口和真实配方逐批核对。 */
    public boolean start(GatherContext ctx, Item item, int gap, RawNode preparedTree) {
        if (ctx.client == null || ctx.client.player == null) return false;
        reset();

        int need = Math.max(1, gap);
        RawNode root = preparedTree != null ? preparedTree : this.litematlist.getRawMaterialTree(item, need, resolveDepth());
        if (root == null && ctx.remainderStock != null && canMineHere() && MiningSources.isNaturallyObtainable(item)) {
            root = new RawNode(name(item), need, "base", List.of());
        }
        if (root == null) {
            // 建不出树（LitematList 里没有这个物品的配方）时说一声，别让玩家只看到"跳过了"。
            MessageUtil.sendActionBar(ctx.client,
                    "playercontrolpp.message.baritone.raw_material_no_recipe", name(item));
            return false;
        }

        this.rootItem = item;
        remember(ctx, item);

        if (root.children().isEmpty()) {
            // 溯源白名单里的材料本身没有配方（铁锭、木棍……）：只能去世界里挖。
            if (MiningSources.blocksFor(item).isEmpty()) {
                // 挖不到、也没配方可做（平滑石、玻璃、需要熔炼的矿石……）：明确告诉玩家，
                // 而不是静默跳过。这样"为什么这个材料一直拿不到"有一个直接答案。
                MessageUtil.sendActionBar(ctx.client,
                        "playercontrolpp.message.baritone.raw_material_unobtainable", name(item));
                return false;
            }
            if (!canMineHere()) return false;
            dispatchedItem = item;
            dispatchedNode = root;
            dispatchedNeed = need;
            dispatchedIsRoot = true;
            stage = Stage.SURVEY;
            return true;
        }

        int total = rootTarget(ctx, item, need);     // 顶层：清单需求总量（≥ gap）
        // 一组一组地做：把缺口按堆叠上限切成若干批（整组在前、余数在后）压进计划栈。
        // 这样一次只为"一组"备料——需要 10 组活塞时，不会把几十组原材料一次塞进背包，
        // 更不会因为背包放不下而卡死在"取不出来"上。
        plan.pushBatches(item, root, need, total, null);
        optimizeBatches = Configs.BaritoneSettings.USE_SUPPLY_SOLVER.getBooleanValue()
                && ctx.remainderStock == null
                && !Configs.BaritoneSettings.SOLVE_WHOLE_LIST.getBooleanValue()
                && !ctx.client.player.isCreative() && !ctx.client.player.isSpectator()
                && CraftingRecipes.isSupportedType(root.recipeType());
        this.stage = Stage.GATHER;
        MessageUtil.sendActionBar(ctx.client,
                "playercontrolpp.message.baritone.raw_material_start", name(item));
        return true;
    }

    public void tick(GatherContext ctx, AutoMaterialGatherer tsm) {
        if (ctx.client == null || ctx.client.player == null) {
            reset();
            return;
        }
        switch (this.stage) {
            case GATHER -> gatherTick(ctx, tsm);
            case OPTIMIZE -> optimizeTick(ctx, tsm);
            case EXECUTE_PLAN -> executePlan(ctx, tsm);
            case EXACT_CRAFT -> exactCraftTick(ctx, tsm);
            case SURVEY -> {
                if (MiningSources.survey().ready()) afterGatherFailed(ctx, tsm, dispatchedItem, true);
            }
            case MINING -> {
                try {
                    miningTick(ctx, tsm);
                } finally {
                    if (stage != Stage.MINING) BaritoneOverrides.mining(false);
                }
            }
            case CRAFT -> craftTick(ctx, tsm);
            default -> { }
        }
    }

    /** 停止备货 / 世界切换时调用：取消挖矿、关掉合成界面。 */
    public void cancel(Minecraft mc) {
        if (this.stage == Stage.MINING) {
            this.baritone.cancelMining();
            BaritoneOverrides.mining(false);
        }
        this.crafting.cancel(mc);
        reset();
    }

    // ---- 主状态机回调 ----

    /** 派出去的那一项已经采集够了。 */
    public void onSubItemDone(GatherContext ctx, AutoMaterialGatherer tsm) {
        // 只认"我们确实在等"的回调：合成中、取料中冒出来的 satisfied 事件不能拿来推进计划，
        // 否则会把正开着的合成界面丢在那里不管。
        if (this.stage != Stage.DISPATCHED && this.stage != Stage.MINING) return;
        if (optimized != null) {
            ctx.clearLooseAcquisition();
            optimizedSteps.removeFirst();
            stage = Stage.EXECUTE_PLAN;
            return;
        }
        if (this.dispatchedItem == null) return;
        boolean wasRoot = this.dispatchedIsRoot;
        this.dispatchedItem = null;
        this.dispatchedNode = null;

        if (wasRoot || this.plan.isEmpty()) {
            finish(ctx, tsm);
            return;
        }
        Frame frame = this.plan.current();
        if (frame != null) frame.nextChild++;
        this.stage = Stage.GATHER;
    }

    /**
     * 「把材料从背包内的潜影盒里取出来」这一趟做完了（成功、失败或被中止都会回调）。
     *
     * <p>回到 GATHER 重新走一遍合成决策：盒子里取出来的材料这下是散装的了，直接进合成；
     * 还有别的子材料躺在盒里就再取一次（{@code unpackAttempts} 记着次数，有上限），
     * 实在取不出来就按"没有可用工作站"收场，不会来回开关盒子。
     */
    public void onUnpackFinished(GatherContext ctx, AutoMaterialGatherer tsm) {
        if (this.plan.isEmpty()) {
            if (this.dispatchedItem == null) finish(ctx, tsm);
            return;
        }
        this.stage = Stage.GATHER;
    }

    /** 派出去的那一项在缓存里没有。 */
    public void onSubItemUnavailable(GatherContext ctx, AutoMaterialGatherer tsm) {
        if (this.stage != Stage.DISPATCHED) return;
        if (optimized != null) {
            BlockPos source = ctx.boundLooseSource();
            if (source != null) failedSources.add(source);
            recoverOptimized(ctx, tsm, "changed");
            return;
        }
        Item item = this.dispatchedItem;
        if (item == null) {
            failChain(ctx, tsm, this.rootItem);
            return;
        }
        afterGatherFailed(ctx, tsm, item, true);
    }

    // ---- 计划推进 ----

    private void gatherTick(GatherContext ctx, AutoMaterialGatherer tsm) {
        if (boundCloseWaitTicks > 0) {
            boundCloseWaitTicks--;
            return;
        }
        if (verifyClosedMenu) {
            verifyClosedMenu = false;
            if (ctx.client.player.containerMenu != ctx.client.player.inventoryMenu) {
                tsm.setState(State.STOPPED, "playercontrolpp.message.baritone.transfer_interrupted");
                return;
            }
        }
        if (wholeOrderReserves != null) {
            startWholeOrderCapture(ctx);
            return;
        }
        Frame frame = this.plan.current();
        if (frame == null) {
            finish(ctx, tsm);
            return;
        }

        // 这一批的目标已经达到（别的帧顺手做了出来、或玩家自己补上了）：直接收工。
        // 否则会拿着已经满足的数量再开一次工作台，白摆一次料。
        int batchLimit = frame.optimizedBatchTarget > 0 ? frame.optimizedBatchTarget : frame.targetTotal;
        if (ctx.countHeld(frame.item) >= batchLimit) {
            popFrame(ctx, tsm);
            return;
        }

        if (frame.parent == null && optimizeBatches
                && Configs.BaritoneSettings.USE_SUPPLY_SOLVER.getBooleanValue()) {
            startOptimized(ctx, tsm, frame);
            return;
        }

        if (!prepareIngredients(ctx, tsm, frame)) return;

        while (frame.nextChild < frame.ingredients.size()) {
            Map.Entry<Item, Integer> ingredient = frame.ingredients.get(frame.nextChild);
            Item childItem = ingredient.getKey();
            int childNeed = ingredient.getValue();
            remember(ctx, childItem);
            int target = RecipeAllocation.target(reservedFor(ctx, frame, childItem), childNeed);
            if (ctx.countHeld(childItem) >= target) {
                frame.nextChild++;
                continue;
            }
            RawNode childNode = null;
            for (RawNode child : frame.node.children()) {
                if (child.itemId().equals(name(childItem))) {
                    childNode = child;
                    break;
                }
            }
            if (childNode == null) childNode = litematlist.getRawMaterialTree(childItem, childNeed, resolveDepth());
            dispatchGather(ctx, tsm, childItem, childNode, childNeed);
            return;
        }
        // 子帧可能消耗了共同原料，开站前重新检查全部约束。
        for (Map.Entry<Item, Integer> ingredient : frame.ingredients) {
            if (ctx.countHeld(ingredient.getKey()) < RecipeAllocation.target(
                    reservedFor(ctx, frame, ingredient.getKey()), ingredient.getValue())) {
                frame.nextChild = 0;
                return;
            }
        }
        if (frame.warmingRecipe) {
            frame.warmingRecipe = false;
            frame.recipeWarmupComplete = true;
            frame.ingredients = null;
            frame.nextChild = 0;
            return;
        }
        startCraft(ctx, tsm, frame);
    }

    /** 配方未解锁或来源调查未完成时保留本帧，后续 tick 继续，不把等待当失败。 */
    private boolean prepareIngredients(GatherContext ctx, AutoMaterialGatherer tsm, Frame frame) {
        if (frame.warmingRecipe && frame.nextChild > 0) {
            RecipePlanner planner = new RecipePlanner(ctx, item -> reservedFor(ctx, frame, item));
            RecipeAllocation unlocked = planner.choose(frame.item, frame.batchTarget - ctx.countHeld(frame.item));
            if (planner.awaitingSurvey()) return false;
            if (unlocked != null) {
                frame.allocation = unlocked;
                frame.ingredients = new ArrayList<>(unlocked.ingredients().entrySet());
                frame.nextChild = 0;
                frame.warmingRecipe = false;
                frame.recipeWarmupComplete = true;
            }
        }
        if (frame.ingredients != null) return true;

        int batchLimit = frame.optimizedBatchTarget > 0 ? frame.optimizedBatchTarget : frame.targetTotal;
        frame.batchTarget = Math.min(batchLimit, RecipeAllocation.target(ctx.countHeld(frame.item), frame.need));
        if ("stonecutting".equals(frame.node.recipeType())) {
            frame.ingredients = treeIngredients(frame);
            return true;
        }
        RecipePlanner planner = new RecipePlanner(ctx, item -> reservedFor(ctx, frame, item));
        frame.allocation = planner.choose(frame.item, frame.batchTarget - ctx.countHeld(frame.item));
        if (planner.awaitingSurvey()) return false;
        if (frame.allocation != null) {
            frame.ingredients = new ArrayList<>(frame.allocation.ingredients().entrySet());
            return true;
        }
        if (frame.recipeWarmupComplete) {
            if (++frame.recipeWaitTicks < RECIPE_UNLOCK_WAIT_TICKS) return false;
            failChain(ctx, tsm, frame.item);
            return false;
        }

        // 未解锁时先按树取料，再读真实图案；优先可获得的材料，绝不猜格子合成。
        frame.warmingRecipe = true;
        frame.ingredients = treeIngredients(frame);
        frame.ingredients.sort(Comparator.comparingDouble(entry ->
                planner.ingredientCost(entry.getKey(), entry.getValue())));
        if (planner.awaitingSurvey()) {
            frame.ingredients = null;
            frame.warmingRecipe = false;
            return false;
        }
        return true;
    }

    private static List<Map.Entry<Item, Integer>> treeIngredients(Frame frame) {
        Map<Item, Integer> inputs = new LinkedHashMap<>();
        for (RawNode child : frame.node.children()) {
            Item item = resolveItem(child.itemId());
            if (item != null) inputs.merge(item,
                    RawMaterialPlan.scaleCount(child.count(), frame.need, frame.node.count()), RecipeAllocation::target);
        }
        return new ArrayList<>(inputs.entrySet());
    }

    private static int reservedFor(GatherContext ctx, Frame frame, Item item) {
        int reserve = ctx.targetFor(item);
        if (ctx.remainderStock != null) reserve = Math.max(reserve, ctx.delivery.accounted(item, ctx.remainderStock.carriedFloor(item)));
        return RawMaterialPlan.reservedFor(frame, item, reserve);
    }

    private void dispatchGather(GatherContext ctx, AutoMaterialGatherer tsm, Item item,
                                RawNode node, int need) {
        remember(ctx, item);
        this.dispatchedItem = item;
        this.dispatchedNode = node;
        this.dispatchedNeed = need;
        this.dispatchedIsRoot = false;
        this.dispatchedTarget = RecipeAllocation.target(reservedFor(ctx, this.plan.current(), item), need);
        this.stage = Stage.DISPATCHED;

        ctx.setTarget(item, this.dispatchedTarget);
        startGatherSearch(ctx, tsm);
    }

    private static void startGatherSearch(GatherContext ctx, AutoMaterialGatherer tsm) {
        ctx.currentPosIndex = 0;
        ctx.chestRetryCount = 0;
        ctx.foundPositions.clear();
        ctx.exhaustedPositions.clear();
        ctx.adjacentContainerTargets = null;
        ctx.adjacentTryIndex = 0;
        tsm.setState(State.SEARCHING);
    }

    private void startOptimized(GatherContext ctx, AutoMaterialGatherer tsm, Frame frame) {
        int held = ctx.countHeld(rootItem);
        if (frame.optimizedBatchTarget == 0) {
            frame.optimizedBatchTarget = Math.min(frame.targetTotal, RecipeAllocation.target(held, frame.need));
        }
        if (held >= frame.optimizedBatchTarget) {
            popFrame(ctx, tsm);
            return;
        }
        int target = Math.min(frame.optimizedBatchTarget,
                RecipeAllocation.target(held, OptimizedCraftBatch.MAX_OUTPUT_PER_WINDOW));
        optimized = new OptimizedCraftBatch(ctx, rootItem, frame.node, target, failedSources);
        stage = Stage.OPTIMIZE;
    }

    private void optimizeTick(GatherContext ctx, AutoMaterialGatherer tsm) {
        if (wholeOrderReserves == null && windowComplete(ctx, tsm)) return;
        switch (optimized.advance(ctx)) {
            case PENDING -> { }
            case READY -> {
                reportPlan(ctx);
                optimizedSteps.addAll(optimized.steps());
                stage = Stage.EXECUTE_PLAN;
            }
            case LIMIT -> fallbackOptimized(ctx, tsm, "limit");
            case NO_PLAN -> fallbackOptimized(ctx, tsm, "no_plan");
            case UNAVAILABLE -> fallbackOptimized(ctx, tsm, "unsupported");
            case INVALID_FLOORS -> tsm.setState(State.STOPPED, SOLVER_MESSAGE + "whole_floors");
            case STALE -> recoverOptimized(ctx, tsm, "changed");
        }
    }

    private void reportPlan(GatherContext ctx) {
        if (wholeOrderReserves != null && optimized.feasibleAtLimit()) {
            String key = optimized.partialDelivery() ? "whole_timed_partial" : "whole_timed_full";
            MessageUtil.sendActionBar(ctx.client, SOLVER_MESSAGE + key);
        } else if (optimized.withinFivePercent()) {
            String key = optimized.partialDelivery() ? "whole_near_partial" : "whole_near_full";
            MessageUtil.sendActionBar(ctx.client, SOLVER_MESSAGE + key);
        } else if (optimized.partialDelivery()) {
            MessageUtil.sendActionBar(ctx.client, SOLVER_MESSAGE + "partial_ready");
        } else if (optimized.feasibleAtLimit() && !feasibleLimitShown) {
            feasibleLimitShown = true;
            MessageUtil.sendActionBar(ctx.client, SOLVER_MESSAGE + "feasible_limit", name(rootItem));
        }
    }

    private void executePlan(GatherContext ctx, AutoMaterialGatherer tsm) {
        boolean noWorkLeft = optimizedSteps.isEmpty() && !optimized.hasSegments();
        if ((wholeOrderReserves == null || noWorkLeft) && windowComplete(ctx, tsm)) return;
        OptimizedCraftBatch.Progress refresh = optimized.refreshRecipes(ctx);
        if (refresh == OptimizedCraftBatch.Progress.PENDING) return;
        if (refresh == OptimizedCraftBatch.Progress.STALE) {
            recoverOptimized(ctx, tsm, "changed");
            return;
        }
        if (optimizedSteps.isEmpty() && optimized.hasSegments()) {
            List<Step> segment = optimized.nextSegment();
            if (segment == null) handleCraftInventoryFull(ctx, tsm);
            else optimizedSteps.addAll(segment);
            return;
        }
        if (optimizedSteps.isEmpty()) {
            recoverOptimized(ctx, tsm, "changed");
            return;
        }
        if (ctx.client.player.containerMenu != ctx.client.player.inventoryMenu
                || !ctx.client.player.inventoryMenu.getCarried().isEmpty()) {
            tsm.setState(State.STOPPED, "playercontrolpp.message.baritone.transfer_interrupted");
            return;
        }

        Step next = optimizedSteps.getFirst();
        if (next instanceof Fetch fetch) {
            ctx.extraStorableItems.addAll(fetch.items().keySet());
            if (!new CraftInventory(ctx.client.player.getInventory()::getItem).canReceive(fetch.items())) {
                handleCraftInventoryFull(ctx, tsm);
                return;
            }
            ctx.bindLooseAcquisition(fetch.container(), fetch.items());
            stage = Stage.DISPATCHED;
            startGatherSearch(ctx, tsm);
        } else if (next instanceof Craft craft) {
            startExactCraft(ctx, tsm, craft);
        }
    }

    private boolean windowComplete(GatherContext ctx, AutoMaterialGatherer tsm) {
        if (!optimized.isComplete(ctx)) return false;
        if (wholeOrderReserves != null) {
            if (optimized.partialDelivery()) {
                continueWithRemainder(ctx, tsm, "remainder", true);
                return true;
            }
            reset();
            tsm.onWholeOrderFinished();
            return true;
        }
        clearOptimized();
        stage = Stage.GATHER;
        if (ctx.countHeld(rootItem) >= plan.current().optimizedBatchTarget) popFrame(ctx, tsm);
        return true;
    }

    private void startExactCraft(GatherContext ctx, AutoMaterialGatherer tsm, Craft craft) {
        CraftingRecipes.Plan layout = optimized.bind(ctx, craft);
        if (layout == null) {
            recoverOptimized(ctx, tsm, "changed");
            return;
        }
        int available = availableOperations(ctx, craft);
        if (available == 0) {
            recoverOptimized(ctx, tsm, "changed");
            return;
        }
        remember(ctx, craft.item());
        ctx.extraStorableItems.addAll(craft.inputs().keySet());
        CraftInventory inventory = new CraftInventory(ctx.client.player.getInventory()::getItem,
                Configs.BaritoneSettings.SOLVER_PLACEMENT_LIMIT.getIntegerValue());
        exactOperations = inventory.largestPlacement(craft.withOperations(available));
        if (exactOperations == 0) {
            handleCraftInventoryFull(ctx, tsm);
            return;
        }
        Craft placement = craft.withOperations(exactOperations);
        WorkstationOrder.ExactPlacement fixed = new WorkstationOrder.ExactPlacement(placement,
                () -> availableOperations(ctx, placement) == placement.operations(),
                () -> optimized != null && optimized.isCurrent(ctx) && optimized.bind(ctx, craft) != null,
                () -> keepsExactReserves(ctx, craft));
        WorkstationOrder order = WorkstationOrder.fixed(layout, fixed, () -> ItemUtil.countPlainLoose(ctx.client.player, craft.item()));
        if (!crafting.start(ctx.client, order)) {
            fallbackOptimized(ctx, tsm, "unsupported");
            return;
        }
        stage = Stage.EXACT_CRAFT;
    }

    private int availableOperations(GatherContext ctx, Craft step) {
        Function<Item, Balance> balances = optimized.currentBalances(ctx);
        int available = step.operations();
        for (Map.Entry<Item, Integer> input : step.inputs().entrySet()) {
            available = Math.min(available, balances.apply(input.getKey()).usable() / input.getValue());
        }
        return available;
    }

    private boolean keepsExactReserves(GatherContext ctx, Craft step) {
        Function<Item, Balance> balance = optimized.currentBalances(ctx);
        for (Item input : step.inputs().keySet()) {
            Balance available = balance.apply(input);
            if (available.owned() < available.reserve()) return false;
        }
        return true;
    }

    private void exactCraftTick(GatherContext ctx, AutoMaterialGatherer tsm) {
        Craft craft = (Craft) optimizedSteps.getFirst();
        switch (crafting.tickExact(ctx.client, optimized.isCurrent(ctx))) {
            case ACTIVE -> { }
            case DONE -> {
                optimizedSteps.removeFirst();
                if (craft.operations() > exactOperations) {
                    optimizedSteps.addFirst(craft.withOperations(craft.operations() - exactOperations));
                }
                stage = Stage.EXECUTE_PLAN;
            }
            case FAILED -> {
                crafting.cancel(ctx.client);
                recoverOptimized(ctx, tsm, "changed");
            }
            case INVENTORY_FULL -> handleCraftInventoryFull(ctx, tsm);
        }
    }

    /** 绑定取料期间由主流程驱动容器。失效后先停止交互，再从实际库存重新开始。 */
    public boolean discardStaleAcquisition(GatherContext ctx, AutoMaterialGatherer tsm) {
        if (stage != Stage.DISPATCHED || optimized == null || optimized.isCurrent(ctx)) return false;
        tsm.cancelRawMaterialAcquisition();
        boundCloseWaitTicks = Configs.BaritoneSettings.CONTAINER_CLOSE_DELAY.getIntegerValue();
        verifyClosedMenu = true;
        recoverOptimized(ctx, tsm, "changed");
        return true;
    }

    private void recoverOptimized(GatherContext ctx, AutoMaterialGatherer tsm, String reason) {
        if (replanUsed || !Configs.BaritoneSettings.USE_SUPPLY_SOLVER.getBooleanValue()) {
            fallbackOptimized(ctx, tsm, reason);
            return;
        }
        replanUsed = true;
        clearOptimized();
        restoreRootTarget(ctx);
        stage = Stage.GATHER;
    }

    private void fallbackOptimized(GatherContext ctx, AutoMaterialGatherer tsm, String reason) {
        if (wholeOrderReserves != null) {
            continueWithRemainder(ctx, tsm, reason, "no_plan".equals(reason));
            return;
        }
        if (optimized.targetItems().size() > 1 && Configs.BaritoneSettings.USE_SUPPLY_SOLVER.getBooleanValue()) {
            // 逐项回退会把还没下单的目标所需原料当富余。结束这一组追溯，仍可从容器直接取得成品。
            ctx.tracedItems.addAll(optimized.targetItems());
            plan.clear();
            reason = "shared";
        }
        clearOptimized();
        restoreRootTarget(ctx);
        optimizeBatches = false;
        stage = Stage.GATHER;
        MessageUtil.sendActionBar(ctx.client, SOLVER_MESSAGE + reason, name(rootItem));
    }

    private void continueWithRemainder(GatherContext ctx, AutoMaterialGatherer tsm, String reason, boolean trustStock) {
        if (ctx.client.player.containerMenu != ctx.client.player.inventoryMenu
                || !ctx.client.player.inventoryMenu.getCarried().isEmpty()) {
            tsm.setState(State.STOPPED, "playercontrolpp.message.baritone.transfer_interrupted");
            return;
        }
        try {
            RemainderStock protection = optimized.remainderStock(ctx, trustStock);
            ctx.transferCooldown = Math.max(ctx.transferCooldown, boundCloseWaitTicks);
            restoreRootTarget(ctx);
            reset();
            tsm.continueWithRemainder(protection, reason);
        } catch (IllegalArgumentException invalid) {
            tsm.setState(State.STOPPED, SOLVER_MESSAGE + "whole_floors");
        }
    }

    private void restoreRootTarget(GatherContext ctx) {
        ctx.setTarget(rootItem, ctx.targetFor(rootItem));
    }

    private void clearOptimized() {
        if (optimized != null) optimized.cancel();
        optimized = null;
        optimizedSteps.clear();
    }

    private void startCraft(GatherContext ctx, AutoMaterialGatherer tsm, Frame frame) {
        remember(ctx, frame.item);
        Item input = firstChildItem(frame.node);
        int held = ctx.countHeld(frame.item);
        if (held >= frame.targetTotal) {           // 收集/取料这一圈里已经凑够了，别再开站
            popFrame(ctx, tsm);
            return;
        }
        // 只做"这一批"：到 held + need 就收手；targetTotal 是绝对终点（含清单预留量），封顶。
        int target = frame.batchTarget;
        // 合成消耗的是散装材料。子材料有可能在背包满时被自动存进了潜影盒，
        // 这时候先开盒把它们取出来，否则服务端摆料会因为"物品栏里没有"而失败。
        BoxedIngredient boxed = findBoxedIngredient(ctx, frame);
        if (boxed != null && frame.unpackAttempts < Math.max(MAX_UNPACKS_PER_FRAME, frame.ingredients.size() * 2)) {
            frame.unpackAttempts++;
            if (requestUnpack(ctx, boxed)) {
                this.stage = Stage.WAIT_UNPACK;
                return;
            }
        }

        int inputBudget = frame.ingredients.stream()
                .filter(entry -> entry.getKey() == input)
                .mapToInt(Map.Entry::getValue)
                .sum();
        WorkstationOrder order = new WorkstationOrder(frame.item, target, frame.node.recipeType(), input, inputBudget,
                frame.allocation == null ? null : frame.allocation.recipe(), () -> ctx.countHeld(frame.item), null, ctx.remainderStock);
        if (crafting.start(ctx.client, order)) {
            this.stage = Stage.CRAFT;
            MessageUtil.sendActionBar(ctx.client,
                    "playercontrolpp.message.baritone.raw_material_crafting", name(frame.item));
            return;
        }

        // 熔炼 / 锻造 / 没有工作站 / 没有可用配方：按约定只保留已经收集到的子材料，不做这一层合成。
        if (!this.craftingWarned) {
            this.craftingWarned = true;
            boolean supported = CraftingRecipes.isSupportedType(frame.node.recipeType());
            MessageUtil.sendActionBar(ctx.client, supported
                            ? "playercontrolpp.message.baritone.raw_material_no_workstation"
                            : "playercontrolpp.message.baritone.raw_material_no_recipe",
                    name(frame.item));
        }
        failChain(ctx, tsm, frame.item);
    }

    private void craftTick(GatherContext ctx, AutoMaterialGatherer tsm) {
        switch (this.crafting.tick(ctx.client)) {
            case ACTIVE -> { }
            case DONE -> {
                Frame frame = this.plan.current();
                if (frame != null && ctx.countHeld(frame.item) >= frame.batchTarget) popFrame(ctx, tsm);
                else failChain(ctx, tsm, frame == null ? rootItem : frame.item);
            }
            case FAILED -> {
                Frame frame = this.plan.current();
                MessageUtil.sendActionBar(ctx.client,
                        "playercontrolpp.message.baritone.raw_material_craft_failed",
                        name(frame != null ? frame.item : ctx.targetItem()));
                this.crafting.cancel(ctx.client);
                failChain(ctx, tsm, frame == null ? rootItem : frame.item);
            }
            case INVENTORY_FULL -> handleCraftInventoryFull(ctx, tsm);
        }
    }

    public void handleCraftInventoryFull(GatherContext ctx, AutoMaterialGatherer tsm) {
        // 先关闭工作站，再交给原有满包整理。腾出空间后可按剩余缺口再次追溯。
        crafting.cancel(ctx.client);
        restoreRootTarget(ctx);
        if (wholeOrderReserves != null) {
            // 已执行一部分后改走逐项，不重复等待规划。仍有效的快照会先扣去整单所有计划取料，
            // 宁可少取，也不能因尚未对账的操作重复使用库存额度。
            try {
                tsm.continueWithRemainder(optimized.remainderStock(ctx, true), "changed");
            } catch (IllegalArgumentException invalid) {
                tsm.setState(State.STOPPED, SOLVER_MESSAGE + "whole_floors");
                return;
            }
        }
        reset();
        tsm.onInventoryFull();
    }

    /** 某个子材料"散装不够、但盒里还有"时的取料需求。 */
    private record BoxedIngredient(Item item, int need) {}

    /**
     * @return 这一帧的某个子材料"散装不够、但盒里还有"的那一个；没有则 {@code null}。
     */
    private static BoxedIngredient findBoxedIngredient(GatherContext ctx, Frame frame) {
        if (ctx.client.player == null) return null;
        for (Map.Entry<Item, Integer> child : frame.ingredients) {
            Item item = child.getKey();
            int need = child.getValue();
            if (need <= 0) continue;
            int loose = ItemUtil.countLoose(ctx.client.player, item);
            if (ctx.remainderStock != null) {
                int locked = Math.min(ctx.remainderStock.carriedFloor(item), ItemUtil.countPlainLoose(ctx.client.player, item));
                need = RecipeAllocation.target(need, locked);
            }
            if (loose < need && ctx.countCarried(item) >= need) {
                return new BoxedIngredient(item, need);
            }
        }
        return null;
    }

    /**
     * 找背包里装着该材料的潜影盒，交给取盒子状态机把材料取出来（不归还，盒子本来就在背包里）。
     *
     * <p>只需把本批消耗量取成散装；预留可继续放在自己的盒内，总持有量在开站前已校验。
     */
    private boolean requestUnpack(GatherContext ctx, BoxedIngredient boxed) {
        if (ctx.client.player == null) return false;
        int desiredLoose = boxed.need();
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
            ItemStack stack = ctx.client.player.getInventory().getItem(i);
            if (!ItemUtil.isShulkerBox(stack) || !ItemUtil.containsInside(stack, boxed.item())) continue;
            // QuickShulker 开潜影盒要求数量恰好为 1（它注册时没设 ignoreSingleStackCheck），
            // 这种盒子直接就开不了，别浪费一轮开关。
            if (ShulkerBoxAccess.isQuickShulkerModeEnabled()
                    && !QuickShulkerIntegration.isOpenableShulkerBox(stack)) {
                continue;
            }
            if (this.shulkerAccess.startExtraction(ctx, i, null, Map.of(boxed.item(), desiredLoose))) {
                return true;
            }
        }
        return false;
    }

    private void popFrame(GatherContext ctx, AutoMaterialGatherer tsm) {
        Frame frame = plan.current();
        if (plan.finishFrame(frame != null && ctx.countHeld(frame.item) >= frame.targetTotal)) {
            finish(ctx, tsm);
            return;
        }
        this.stage = Stage.GATHER;
    }

    private void finish(GatherContext ctx, AutoMaterialGatherer tsm) {
        Item root = this.rootItem;

        // 计划跑完了但顶层物品仍没凑齐（合成失败、没工作站、节点只能收集子材料……）：
        // 记下来免得在"搜不到 → 再追溯"之间打转，并把这一路收集到的材料收进潜影盒。
        boolean unfinished = root != null && ctx.client.player != null
                && ctx.countHeld(root) < ctx.targetFor(root);
        if (unfinished) {
            ctx.tracedItems.add(root);
        }

        reset();

        // 追溯期间的当前目标是最后派出去的子材料，
        // 交还控制权之前必须还原成顶层物品，否则"这一项够了吗"会检查错对象。
        if (root != null) {
            ctx.setTarget(root, ctx.targetFor(root));
        }
        if (unfinished) {
            // 不设"存完直接下一个"：这一步还没决定这个物品是补齐了还是要去搜索。
            tsm.requestTraceStorage(false);
        }
        tsm.onRawMaterialTaskFinished();
    }

    /** 顶层沿用清单总目标；need 是缺口，不能再与清单预留相加。 */
    private static int rootTarget(GatherContext ctx, Item item, int need) {
        return Math.max(ctx.targetFor(item), need);
    }

    /** 整条链做不下去了：跳过顶层物品，并记下来免得反复重试。 */
    private void failChain(GatherContext ctx, AutoMaterialGatherer tsm, Item failedItem) {
        if (failedItem != null) {
            MessageUtil.sendActionBar(ctx.client,
                    "playercontrolpp.message.baritone.raw_material_missing", name(failedItem));
        }
        if (this.rootItem != null) {
            ctx.tracedItems.add(this.rootItem);
        }
        reset();
        // 合成没做成，这一路收集来的原材料先存进潜影盒（开了自动存盒才有意义），
        // 免得它们白占背包格子；存不进去就留着，由玩家自己处理。
        tsm.requestTraceStorage(true);
        tsm.skipCurrentItem();
    }

    /** 记下这一轮碰过的物品，供"合成失败后存盒"使用。 */
    private static void remember(GatherContext ctx, Item item) {
        if (item != null) {
            ctx.extraStorableItems.add(item);
        }
    }

    /**
     * 子材料在缓存里没找到之后的处置顺序。
     *
     * <p>顺序按"哪条路更容易拿到"排：
     * <ol>
     *   <li><b>能挖就先挖</b>：只有显式白名单里的物品才走这条（原木、圆石、矿石……）；</li>
     *   <li><b>再往下分解</b>：木板这类"不能挖、但有配方"的中间产物走这条，
     *       于是玩家要活塞时会去找原木而不是去挖木板；</li>
     *   <li>两条都走不通：提示"无法获得"并跳过，不再空等。</li>
     * </ol>
     *
     * @param allowMine false = 刚从挖矿回来（挖不到），不要再挖一次
     */
    private void afterGatherFailed(GatherContext ctx, AutoMaterialGatherer tsm, Item item, boolean allowMine) {
        if (allowMine && canMineHere() && MiningSources.isNaturallyObtainable(item)
                && !MiningSources.survey().ready()) {
            stage = Stage.SURVEY;
            return;
        }
        RawNode node = this.dispatchedNode;
        boolean isRoot = this.dispatchedIsRoot;
        this.dispatchedItem = null;

        if (allowMine && canMineHere() && !MiningSources.availableBlocks(ctx.client, item).isEmpty()) {
            startMining(ctx, tsm, item, this.dispatchedNeed, node, isRoot);
            return;
        }
        if (node != null && !node.children().isEmpty() && CraftingRecipes.isSupportedType(node.recipeType())) {
            Frame parent = this.plan.current();      // 正在等的那个帧（它的子材料失败了）
            if (parent == null) {
                // 计划栈空着却还有采集在跑，只能是状态错乱：按拿不到收场，别把帧悬在那儿。
                failChain(ctx, tsm, item);
                return;
            }
            // 子材料也一组一组地做：这一批要的量同样按堆叠上限切段，每段自己凑料、自己合成，
            // 最后一段弹出时才把父帧的这个子材料算作到手。
            int remaining = RawMaterialPlan.missingToProduce(this.dispatchedTarget, ctx.countHeld(item));
            if (remaining == 0) {
                parent.nextChild++;
                this.stage = Stage.GATHER;
                return;
            }
            int depth = 0;
            for (Frame ancestor = parent; ancestor != null; ancestor = ancestor.parent) {
                if (ancestor.item == item) {
                    failChain(ctx, tsm, item);
                    return;
                }
                if (++depth >= resolveDepth()) {
                    failChain(ctx, tsm, item);
                    return;
                }
            }
            plan.pushBatches(item, node, remaining, this.dispatchedTarget, parent);
            this.stage = Stage.GATHER;
            return;
        }

        // 既挖不到、也没有本模组支持的配方（熔炼/锻造/生物掉落）：明确告诉玩家为什么跳过，
        // 而不是只留一句"追溯失败"。同一轮里同一种材料只说一次。
        if (this.unobtainableWarned.add(item)) {
            MessageUtil.sendActionBar(ctx.client,
                    "playercontrolpp.message.baritone.raw_material_unobtainable", name(item));
        }
        failChain(ctx, tsm, item);
    }

    // ---- 世界内挖掘 ----

    private void startMining(GatherContext ctx, AutoMaterialGatherer tsm, Item item, int need,
                             RawNode node, boolean isRoot) {
        List<String> blocks = MiningSources.availableBlocks(ctx.client, item);
        if (blocks.isEmpty()) {
            failChain(ctx, tsm, item);
            return;
        }

        remember(ctx, item);
        this.dispatchedItem = item;
        this.dispatchedNode = node;
        this.dispatchedNeed = need;
        this.dispatchedIsRoot = isRoot;
        this.dispatchedTarget = isRoot ? rootTarget(ctx, item, need)
                : RecipeAllocation.target(reservedFor(ctx, this.plan.current(), item), need);
        this.mineLastCount = ctx.countHeld(item);
        this.mineStallTicks = 0;
        this.mineSourceIndex = 0;
        this.mineSources = blocks;
        this.mineOrigin = ctx.client.player.blockPosition();
        this.mineAttemptTicks = 0;
        this.stage = Stage.MINING;
        BaritoneOverrides.mining(true);

        // quantity 传 0（不限）：Baritone 数的是"掉落物是否匹配方块"，和我们真正要的物品不一定对得上
        // （例如挖石头掉的是圆石），达标与否由我们自己按物品数量判断。
        this.baritone.mine(blocks.get(0), 0);
        MessageUtil.sendActionBar(ctx.client,
                "playercontrolpp.message.baritone.raw_material_mining", name(item));
    }

    private void miningTick(GatherContext ctx, AutoMaterialGatherer tsm) {
        Item item = this.dispatchedItem;
        if (item == null) {
            finish(ctx, tsm);
            return;
        }

        int have = ctx.countHeld(item);
        int radius = Configs.BaritoneSettings.MINING_SEARCH_RADIUS.getIntegerValue();
        if (++mineAttemptTicks > Configs.BaritoneSettings.MINING_ATTEMPT_TICKS.getIntegerValue()
                || mineOrigin.distSqr(ctx.client.player.blockPosition()) > (long) radius * radius) {
            this.baritone.cancelMining();
            afterGatherFailed(ctx, tsm, item, false);
            return;
        }
        if (have >= this.dispatchedTarget) {
            this.baritone.cancelMining();
            onSubItemDone(ctx, tsm);
            return;
        }

        if (!this.baritone.isMining()) {
            // Baritone 自己收工了（没路径 / 没已知位置）：按"这一项挖不到"继续后面的处置。
            afterGatherFailed(ctx, tsm, item, false);
            return;
        }

        if (have > this.mineLastCount) {
            this.mineLastCount = have;
            this.mineStallTicks = 0;
        } else if (++this.mineStallTicks > Configs.BaritoneSettings.MINING_STALL_TICKS.getIntegerValue()) {
            // 挖不到东西：先换同一物品的另一种方块（铁矿 → 深层铁矿），都换完了才认输。
            // 阈值可配置——固定等一分钟在"根本不存在这种方块"时纯属浪费。
            this.baritone.cancelMining();
            List<String> blocks = this.mineSources;
            if (this.mineSourceIndex + 1 < blocks.size()) {
                this.mineSourceIndex++;
                this.mineStallTicks = 0;
                this.mineLastCount = have;
                this.baritone.mine(blocks.get(this.mineSourceIndex), 0);
                return;
            }
            afterGatherFailed(ctx, tsm, item, false);
        }
    }

    // ---- 工具 ----

    private void reset() {
        clearOptimized();
        wholeOrderReserves = null;
        wholeOrderWait = null;
        failedSources.clear();
        optimizeBatches = false;
        replanUsed = false;
        feasibleLimitShown = false;
        boundCloseWaitTicks = 0;
        verifyClosedMenu = false;
        this.stage = Stage.IDLE;
        this.plan.clear();
        this.rootItem = null;
        this.dispatchedItem = null;
        this.dispatchedNode = null;
        this.dispatchedNeed = 0;
        this.dispatchedTarget = 0;
        this.dispatchedIsRoot = false;
        this.mineLastCount = 0;
        this.mineStallTicks = 0;
        this.mineSourceIndex = 0;
        this.mineSources = List.of();
        this.mineOrigin = null;
        this.mineAttemptTicks = 0;
        this.craftingWarned = false;
        this.unobtainableWarned.clear();
    }

    /** 溯源层数：配置里指定了就用它；-1 = 跟随 LitematList 界面上的层数，读不到用它的默认值。 */
    private static int resolveDepth() {
        return LitematListIntegration.resolveRawDepth(Configs.BaritoneSettings.RAW_MATERIAL_MAX_DEPTH.getIntegerValue());
    }

    private static boolean canMineHere() {
        return Configs.BaritoneSettings.RAW_MATERIAL_CRAFT_MODE.getOptionListValue()
                == RawMaterialMode.WORLD_SEARCH;
    }

    private static Item firstChildItem(RawNode node) {
        for (RawNode child : node.children()) {
            Item item = resolveItem(child.itemId());
            if (item != null) return item;
        }
        return null;
    }

    private static Item resolveItem(String itemId) {
        if (itemId == null || itemId.isEmpty()) return null;
        try {
            return RegistryCompat.item(Identifier.parse(itemId));
        } catch (Throwable e) {
            return null;
        }
    }

    private static String name(Item item) {
        return item == null ? "?" : BuiltInRegistries.ITEM.getKey(item).toString();
    }
}
