package com.alonediamond.playercontrolpp.feature.automaterial.container;

import com.alonediamond.playercontrolpp.config.Configs;
import com.alonediamond.playercontrolpp.feature.automaterial.AutoMaterialGatherer.State;
import com.alonediamond.playercontrolpp.feature.automaterial.AutoMaterialGatherer;
import com.alonediamond.playercontrolpp.feature.automaterial.GatherContext;
import com.alonediamond.playercontrolpp.feature.automaterial.shulker.ShulkerBoxAccess;
import com.alonediamond.playercontrolpp.inventory.SlotTransfer;
import com.alonediamond.playercontrolpp.inventory.TransferSession;
import com.alonediamond.playercontrolpp.util.PlayerUtil;
import com.alonediamond.playercontrolpp.util.ItemUtil;

import net.minecraft.client.Minecraft;
import net.minecraft.world.inventory.AbstractContainerMenu;

/**
 * 执行当前容器的一次取物；选择规则与点击事务独立，目标推进交回主状态机。
 *
 * <p>一次开箱里会一直取到 {@link ContainerMaterialCollector} 返回 {@code null} 为止——
 * 它每次都在<b>全部缺料</b>里挑，所以一个装着多种所需材料的箱子，开一次就能取完。
 * 取空后只对当前目标排除该容器，换目标时仍可获取其中的其他材料。
 */
public final class ItemTransferExecutor {
    private final ShulkerBoxAccess shulkerAccess;
    private final TransferSession transfers = new TransferSession();

    public ItemTransferExecutor(ShulkerBoxAccess access) { shulkerAccess = access; }
    public void reset() { transfers.reset(); }

    public void transfer(GatherContext ctx, AutoMaterialGatherer task) {
        if (ctx.transferCooldown > 0) return;
        Minecraft mc = ctx.client;
        AbstractContainerMenu menu = mc.player.containerMenu;
        if (GatherMarks.excluded(ctx, ctx.currentContainerTarget)) {
            ctx.exhaustedPositions.add(ctx.currentContainerTarget);
            if (menu != mc.player.inventoryMenu) mc.player.closeContainer();
            task.setState(State.VERIFYING);
            return;
        }
        LooseAcquisition acquisition = ctx.looseAcquisition();
        boolean bound = acquisition != null;
        if (bound && (!acquisition.ownsMenu(menu) || !acquisition.blockCurrent(mc, ctx.currentContainerTarget))) {
            ContainerOpener.finishBoundVisit(ctx, task);
            return;
        }
        if (menu == mc.player.inventoryMenu) {
            task.setState(State.VERIFYING);
            return;
        }
        if (!bound && menu != ctx.sourceMenu) {
            task.setState(State.STOPPED, "playercontrolpp.message.baritone.transfer_interrupted");
            return;
        }
        transfers.bind(menu);
        if (!menu.getCarried().isEmpty()) {
            task.setState(State.STOPPED, "playercontrolpp.message.baritone.transfer_interrupted");
            return;
        }
        ContainerMaterialCollector.Selection selection = ContainerMaterialCollector.select(ctx, menu.slots, transfers::canAttempt);
        if (selection != null) {
            if (selection.unpack()) {
                if (PlayerUtil.isInventoryFull(mc.player)) {
                    task.onInventoryFull();
                    return;
                }
                shulkerAccess.startContainerBoxTake(ctx, selection.slot().index, ctx.currentContainerTarget);
                return;
            }
            if (bound) acquisition.spend(selection.slot().getItem().getItem(), selection.amount());
            boolean protectedStock = ctx.remainderStock != null && ItemUtil.isPlainLoose(selection.slot().getItem())
                    && ctx.remainderStock.protects(selection.slot().getItem().getItem());
            if (protectedStock) {
                ctx.remainderStock.spend(selection.slot().getItem().getItem(), Math.min(selection.amount(), selection.slot().getItem().getCount()));
            }
            TransferSession.Result result = transfers.attempt(selection.slot(), slot -> bound || protectedStock
                    ? SlotTransfer.toPlayerExact(mc, slot, selection.amount())
                    : SlotTransfer.toPlayer(mc, slot, selection.amount()));
            // 同一个容器内的两次点击之间用单独的间隔：它不受寻路影响，可以比跨容器更短。
            ctx.transferCooldown = Configs.BaritoneSettings.INTRA_CONTAINER_CLICK_DELAY.getIntegerValue();
            if (!bound && result == TransferSession.Result.UNCHANGED && PlayerUtil.isInventoryFull(mc.player)) {
                task.onInventoryFull();
            }
            return;
        }

        if (bound) {
            ContainerOpener.finishBoundVisit(ctx, task);
            return;
        }
        // 这个容器对"当前这几种缺料"已经没有东西可取了；换物品时清空，因为里面可能还有别的材料。
        if (ctx.currentContainerTarget != null) ctx.exhaustedPositions.add(ctx.currentContainerTarget);
        mc.player.closeContainer();
        ctx.transferCooldown = Configs.BaritoneSettings.CONTAINER_CLOSE_DELAY.getIntegerValue();
        task.setState(State.VERIFYING);
    }
}
