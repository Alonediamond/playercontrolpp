package com.alonediamond.playercontrolpp.feature.automaterial.container;

import com.alonediamond.playercontrolpp.compat.ScreenCompat;
import com.alonediamond.playercontrolpp.config.Configs;
import com.alonediamond.playercontrolpp.feature.automaterial.AutoMaterialGatherer.State;
import com.alonediamond.playercontrolpp.feature.automaterial.AutoMaterialGatherer;
import com.alonediamond.playercontrolpp.feature.automaterial.GatherContext;
import com.alonediamond.playercontrolpp.feature.automaterial.navigation.BaritonePathingController;
import com.alonediamond.playercontrolpp.feature.automaterial.shulker.MixedBoxReturn;
import com.alonediamond.playercontrolpp.input.SimulatedInput;
import com.alonediamond.playercontrolpp.inventory.ContainerMenus;
import com.alonediamond.playercontrolpp.interaction.BlockInteraction;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;

import java.util.ArrayList;
import java.util.List;

/**
 * 打开容器：瞄准、重试，以及在目标其实是双箱另一半时回退去试相邻方块。
 */
public final class ContainerOpener {

    /** 同一个方块尝试几次后才去试它的邻居。 */
    private static final int MAX_OPEN_ATTEMPTS = 3;
    /** 一个容器坐标上总共试过几个不同方块后彻底放弃。 */
    private static final int MAX_CHEST_RETRIES = 3;
    /** 点击后等容器界面的 tick 数。 */
    private static final int OPEN_WAIT_TICKS = 10;
    /** 右键回退路径用的较短等待，它反应更快。 */
    private static final int FALLBACK_WAIT_TICKS = 6;

    /** 打开 {@code target} 处的容器。OPENING_CONTAINER 转换的入口。 */
    public void openContainerAt(BlockPos target, GatherContext ctx) {
        openContainerWithRetry(target, 0, ctx);
    }

    /**
     * 通过 {@code useItemOn()} 发送一个明确的 BlockHitResult 来开容器，绕过客户端射线检测，
     * 相邻的容器就抢不走这次点击。
     */
    public void openContainerWithRetry(BlockPos target, int attemptNumber, GatherContext ctx) {
        ctx.sourceMenu = null;
        ctx.currentContainerTarget = target;
        ctx.openAttemptCount = attemptNumber;

        // 上一次尝试的回退路径按下的键现在已经过期了。
        releaseKeys();

        boolean bound = ctx.looseAcquisition() != null;
        // 六邻回退与已排队的目标也要按最新标记复查。归还借盒不取物，可原路归还。
        if ((ctx.mixedBoxReturnSlot < 0 && GatherMarks.excluded(ctx, target))
                || (bound && !ctx.looseAcquisition().beginOpen(ctx.client, target))) {
            ctx.transferCooldown = 1;
            ctx.containerJustOpened = true;
            return;
        }
        try {
            BlockInteraction.lookAt(ctx.client.player, target);
            BlockInteraction.useNearestFace(ctx.client, target);

            ctx.transferCooldown = OPEN_WAIT_TICKS;
            ctx.containerJustOpened = true;

        } catch (Exception e) {
            // useItemOn 直接失败了——退回让原版自己的射线检测来做，办法是按住右键。
            // 这个按住登记在 SimulatedInput 上，opener 停止时会被释放，不会把右键按死。
            if (!bound && GatherMarks.forbidden(ctx).isEmpty()) SimulatedInput.hold(ctx.client.options.keyUse, this);
            ctx.transferCooldown = FALLBACK_WAIT_TICKS;
            ctx.containerJustOpened = true;
        }
    }

    /** 松开本 opener 按住的所有键。由状态机的终态调用。 */
    public void releaseKeys() {
        SimulatedInput.releaseAll(this);
    }

    /**
     * 开容器冷却结束时运行：容器界面出现了吗？里面有我们还需要的东西吗？
     */
    public void checkOpenResult(GatherContext ctx, AutoMaterialGatherer gatherer, BaritonePathingController pathing) {
        Minecraft mc = ctx.client;

        // 点击已经有了结果（成或不成），两种情况都不再按住右键。
        releaseKeys();

        if (ContainerMenus.isOpen(mc) && !BlockInteraction.lastUseWas(ctx.currentContainerTarget)) {
            gatherer.setState(State.STOPPED, "playercontrolpp.message.baritone.transfer_interrupted");
            return;
        }
        if (ctx.mixedBoxReturnSlot < 0 && GatherMarks.excluded(ctx, ctx.currentContainerTarget)) {
            ContainerMenus.close(mc);
            ctx.exhaustedPositions.add(ctx.currentContainerTarget);
            gatherer.setState(State.VERIFYING);
            return;
        }
        if (ctx.looseAcquisition() != null) {
            checkBoundOpenResult(ctx, gatherer);
            return;
        }
        // 归还借盒时跳过取料判断，沿用归还流程的重试规则。
        if (ctx.mixedBoxReturnSlot >= 0) {
            MixedBoxReturn.opened(ctx, gatherer, this);
            return;
        }

        if (ContainerMenus.isOpen(mc) && ScreenCompat.getScreen(mc) instanceof AbstractContainerScreen<?>) {
            if (containerHasAnyMissingItem(ctx)) {
                ctx.sourceMenu = mc.player.containerMenu;
                gatherer.setState(State.TRANSFERRING_ITEM);
                ctx.transferCooldown = 4;
                ctx.openAttemptCount = 0;
            } else {
                mc.player.closeContainer();
                // 关箱后等多久再继续由配置决定：延迟高的服务器上太快去开下一个箱子会被丢包。
                ctx.transferCooldown = Configs.BaritoneSettings
                        .CONTAINER_CLOSE_DELAY.getIntegerValue();
                retryAdjacentOrFail(ctx, gatherer, pathing);
            }
        } else {
            ctx.openAttemptCount++;
            if (ctx.openAttemptCount < MAX_OPEN_ATTEMPTS) {
                openContainerWithRetry(ctx.currentContainerTarget, ctx.openAttemptCount, ctx);
            } else {
                retryAdjacentOrFail(ctx, gatherer, pathing);
            }
        }
    }

    private void checkBoundOpenResult(GatherContext ctx, AutoMaterialGatherer task) {
        LooseAcquisition acquisition = ctx.looseAcquisition();
        if (!acquisition.blockCurrent(ctx.client, ctx.currentContainerTarget)) {
            finishBoundVisit(ctx, task);
            return;
        }
        AbstractContainerMenu menu = ctx.client.player.containerMenu;
        if (menu instanceof ChestMenu chest && (chest.getRowCount() == 3 || chest.getRowCount() == 6)) {
            acquisition.acceptMenu(menu);
            if (containerHasAnyMissingItem(ctx)) {
                task.setState(State.TRANSFERRING_ITEM);
                ctx.transferCooldown = 4;
                ctx.openAttemptCount = 0;
                return;
            }
        } else if (menu == ctx.client.player.inventoryMenu && ++ctx.openAttemptCount < MAX_OPEN_ATTEMPTS) {
            openContainerWithRetry(acquisition.source(), ctx.openAttemptCount, ctx);
            return;
        }
        finishBoundVisit(ctx, task);
    }

    static void finishBoundVisit(GatherContext ctx, AutoMaterialGatherer task) {
        ctx.exhaustedPositions.add(ctx.looseAcquisition().source());
        if (ctx.looseAcquisition().ownsMenu(ctx.client.player.containerMenu)) {
            ctx.client.player.closeContainer();
            ctx.transferCooldown = Configs.BaritoneSettings.CONTAINER_CLOSE_DELAY.getIntegerValue();
        }
        task.setState(State.VERIFYING);
    }

    /** 当前目标打不开、或打开了但没有有用的东西时调用。 */
    public void retryAdjacentOrFail(GatherContext ctx, AutoMaterialGatherer gatherer,
                                     BaritonePathingController pathing) {
        if (ctx.adjacentContainerTargets == null) {
            // 记住原目标：接下来 openContainerAt() 会把 currentContainerTarget 换成每一个邻居，
            // 全部试完之后要排除的是这个原目标，不是最后那个邻居。
            ctx.adjacentOriginTarget = ctx.currentContainerTarget;
            ctx.adjacentContainerTargets = getAdjacentContainerTargets(ctx.currentContainerTarget);
            ctx.adjacentContainerTargets.removeIf(pos -> GatherMarks.excluded(ctx, pos));
            ctx.adjacentTryIndex = 0;
        }

        if (ctx.adjacentTryIndex < ctx.adjacentContainerTargets.size()) {
            BlockPos adjPos = ctx.adjacentContainerTargets.get(ctx.adjacentTryIndex);
            ctx.adjacentTryIndex++;
            ctx.openAttemptCount = 0;
            openContainerAt(adjPos, ctx);
            return;
        }

        BlockPos origin = ctx.adjacentOriginTarget != null
                ? ctx.adjacentOriginTarget
                : ctx.currentContainerTarget;
        ctx.adjacentContainerTargets = null;
        ctx.adjacentTryIndex = 0;
        ctx.adjacentOriginTarget = null;
        ctx.openAttemptCount = 0;
        // 原坐标（连同试过的邻居）对本物品确认无货，记入排除表；
        // 不记的话 SEARCHING 重建列表后还会回到它，开箱-关箱循环永不前进。
        if (origin != null) {
            ctx.exhaustedPositions.add(origin);
        }
        ctx.chestRetryCount++;
        if (ctx.chestRetryCount >= MAX_CHEST_RETRIES) {
            ctx.chestRetryCount = 0;
            ctx.currentPosIndex++;
            if (ctx.currentPosIndex >= ctx.foundPositions.size()) {
                gatherer.onCurrentTargetUnavailable();
            } else {
                pathing.navigateTo(ctx.foundPositions.get(ctx.currentPosIndex), ctx, gatherer, this);
            }
        } else {
            gatherer.setState(State.SEARCHING);
        }
    }

    /** 关掉当前打开的容器界面。 */
    public void closeAnyContainer(Minecraft mc) {
        if (mc != null && mc.player != null && mc.player.containerMenu != mc.player.inventoryMenu) {
            mc.player.closeContainer();
        }
    }

    /** 目标本身加它的六个邻居——覆盖双箱和轻微瞄偏。 */
    private List<BlockPos> getAdjacentContainerTargets(BlockPos target) {
        List<BlockPos> adj = new ArrayList<>(7);
        adj.add(target);
        adj.add(target.west());
        adj.add(target.east());
        adj.add(target.north());
        adj.add(target.south());
        adj.add(target.above());
        adj.add(target.below());
        return adj;
    }

    private boolean containerHasAnyMissingItem(GatherContext ctx) {
        return ContainerMaterialCollector.select(ctx, ctx.client.player.containerMenu.slots, slot -> true) != null;
    }
}
