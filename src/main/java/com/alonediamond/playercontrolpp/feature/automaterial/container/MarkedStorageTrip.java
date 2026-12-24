package com.alonediamond.playercontrolpp.feature.automaterial.container;

import com.alonediamond.playercontrolpp.config.Configs.BaritoneSettings;
import com.alonediamond.playercontrolpp.feature.automaterial.GatherContext;
import com.alonediamond.playercontrolpp.integration.BaritoneIntegration;
import com.alonediamond.playercontrolpp.interaction.BlockInteraction;
import com.alonediamond.playercontrolpp.interaction.ContainerOpenWait;
import com.alonediamond.playercontrolpp.inventory.ContainerMenus;
import com.alonediamond.playercontrolpp.util.MessageUtil;
import com.alonediamond.playercontrolpp.util.PlayerUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.level.block.Block;

import java.util.ArrayDeque;
import java.util.Deque;

/** 取空盒和交付共用寻路、开箱、对账和关箱流程，不修改正在收集的材料目标。 */
public final class MarkedStorageTrip {
    public enum Purpose { SUPPLY, MAKE_ROOM, FINISH }
    public enum Result { ACTIVE, DONE, NO_SPACE, INTERRUPTED }
    private enum Phase { NEXT, TRAVEL, OPEN, TRANSFER, VERIFY, CLOSE }

    private static final int START_GRACE_TICKS = 40; // 等待 Baritone 接管寻路
    private static final int STALL_TICKS = 100; // 距目标没有明显进展
    private static final int VERIFY_TICKS = 5; // 不凭同 tick 点击预测记账
    private static final int OPEN_TIMEOUT_TICKS = 20; // 初次打开最多等一秒
    private static final int EMPTY_GRACE_TICKS = 4; // 空箱也允许交付，先等容器内容到达
    private static final int OPEN_ATTEMPTS = 2; // 每个坐标最多交互两次
    private final ContainerOpenWait opening = new ContainerOpenWait(OPEN_TIMEOUT_TICKS, EMPTY_GRACE_TICKS);
    private final BaritoneIntegration baritone = BaritoneIntegration.getInstance();
    private final Deque<BlockPos> pending = new ArrayDeque<>();
    private Purpose purpose;
    private Phase phase;
    private GatherMarks category;
    private BlockPos target;
    private Block block;
    private ChestMenu menu;
    private StorageTransfer transfer;
    private int cooldown;
    private int stalled;
    private int attempts;
    private double closest;
    private boolean moved;
    private int supplyRemaining;

    public boolean isActive() { return phase != null; }
    public BlockPos target() { return target; }
    public Purpose purpose() { return purpose; }

    public String debugStatus() {
        return "MarkedStorageTrip=" + purpose + "/" + phase + " target=" + target + " cooldown=" + cooldown;
    }

    public boolean start(GatherContext ctx, Purpose reason) {
        if (isActive() || ctx.mixedBoxReturnSlot >= 0 || ctx.looseAcquisition() != null) return false;
        boolean supply = reason == Purpose.SUPPLY;
        if (supply) {
            if (!BaritoneSettings.AUTO_STORE_TO_SHULKER.getBooleanValue()
                    || !BaritoneSettings.FETCH_EMPTY_BOXES.getBooleanValue()) return false;
            // 以出发时的空格数固定本趟上限。每拿一个就重新对剩余空格折半，会累计拿超过一半。
            supplyRemaining = BoxSupplyPlan.estimate(ctx, BaritoneSettings.AUTO_DELIVER.getBooleanValue());
            if (supplyRemaining <= 0) return false;
        } else if (!BaritoneSettings.AUTO_DELIVER.getBooleanValue() || !StorageTransfer.hasDelivery(ctx)) {
            return false;
        }
        category = supply ? GatherMarks.BOX_SUPPLY : GatherMarks.DELIVERY;
        pending.addAll(category.nearestFirst(ctx));
        if (pending.isEmpty() && reason == Purpose.MAKE_ROOM) return false;
        purpose = reason;
        moved = false;
        phase = Phase.NEXT;
        cooldown = Math.max(ctx.transferCooldown, BaritoneSettings.CONTAINER_CLOSE_DELAY.getIntegerValue());
        baritone.cancelPathing();
        if (!pending.isEmpty()) {
            MessageUtil.sendActionBar(ctx.client, supply ? "playercontrolpp.message.storage.supply"
                    : "playercontrolpp.message.storage.delivery");
        }
        return true;
    }

    private boolean wantsBoxes(GatherContext ctx) {
        return supplyRemaining > 0 && BaritoneSettings.AUTO_STORE_TO_SHULKER.getBooleanValue()
                && BaritoneSettings.FETCH_EMPTY_BOXES.getBooleanValue()
                && BoxSupplyPlan.estimate(ctx, BaritoneSettings.AUTO_DELIVER.getBooleanValue()) > 0;
    }

    public Result tick(GatherContext ctx) {
        Minecraft mc = ctx.client;
        if (cooldown > 0) {
            cooldown--;
            return Result.ACTIVE;
        }
        if (!mc.player.containerMenu.getCarried().isEmpty()) return Result.INTERRUPTED;
        if (phase != Phase.NEXT && phase != Phase.CLOSE && phase != Phase.VERIFY
                && !category.usable(ctx, target)) {
            return close(mc);
        }
        switch (phase) {
            case NEXT -> {
                if (ContainerMenus.isOpen(mc)) return Result.INTERRUPTED;
                boolean more = purpose == Purpose.SUPPLY ? wantsBoxes(ctx)
                        : BaritoneSettings.AUTO_DELIVER.getBooleanValue() && StorageTransfer.hasDelivery(ctx);
                if (!more || pending.isEmpty()) {
                    if (purpose == Purpose.SUPPLY && more) MessageUtil.sendActionBar(mc, "playercontrolpp.message.storage.short");
                    if ((purpose == Purpose.MAKE_ROOM && !moved) || (purpose == Purpose.FINISH && more)) {
                        return Result.NO_SPACE;
                    }
                    return Result.DONE;
                }
                target = pending.removeFirst();
                if (!category.usable(ctx, target)) return Result.ACTIVE;
                stalled = 0;
                attempts = 0;
                closest = distance(mc);
                if (!inReach(mc)) baritone.pathTo(target);
                phase = Phase.TRAVEL;
            }
            case TRAVEL -> {
                if (ContainerMenus.isOpen(mc)) return Result.INTERRUPTED;
                if (inReach(mc)) {
                    baritone.cancelPathing();
                    block = mc.level.getBlockState(target).getBlock();
                    if (!ContainerMenus.isPlainStorageBlock(block) || mc.player.isSecondaryUseActive()) return close(mc);
                    BlockInteraction.lookAt(mc.player, target);
                    BlockInteraction.useNearestFace(mc, target);
                    attempts++;
                    opening.begin();
                    phase = Phase.OPEN;
                } else if (distance(mc) < closest - 0.25) {
                    closest = distance(mc);
                    stalled = 0;
                } else if (++stalled >= STALL_TICKS || stalled >= START_GRACE_TICKS && !baritone.isPathing()) {
                    return close(mc);
                }
            }
            case OPEN -> {
                if (ContainerMenus.isOpen(mc) && !BlockInteraction.lastUseWas(target)) return Result.INTERRUPTED;
                switch (opening.tick(mc)) {
                    case WAITING -> { return Result.ACTIVE; }
                    case TIMED_OUT -> {
                        if (attempts >= OPEN_ATTEMPTS || !inReach(mc)) return close(mc);
                        phase = Phase.TRAVEL;
                    }
                    case READY -> {
                        if (!(mc.player.containerMenu instanceof ChestMenu chest)
                                || chest.getRowCount() != 3 && chest.getRowCount() != 6) return Result.INTERRUPTED;
                        menu = chest;
                        phase = Phase.TRANSFER;
                    }
                }
            }
            case TRANSFER -> {
                if (!ownsMenu(mc)) return Result.INTERRUPTED;
                if (purpose == Purpose.SUPPLY) {
                    if (!wantsBoxes(ctx)) return close(mc);
                    transfer = StorageTransfer.emptyBox(ctx, menu);
                } else {
                    if (!BaritoneSettings.AUTO_DELIVER.getBooleanValue()) return close(mc);
                    transfer = StorageTransfer.delivery(ctx, menu);
                }
                if (transfer == null) return close(mc);
                if (!transfer.click(mc)) return Result.INTERRUPTED;
                cooldown = Math.max(VERIFY_TICKS, BaritoneSettings.INTRA_CONTAINER_CLICK_DELAY.getIntegerValue());
                phase = Phase.VERIFY;
            }
            case VERIFY -> {
                if (!ownsMenu(mc) || !transfer.verified()) return Result.INTERRUPTED;
                if (purpose == Purpose.SUPPLY) supplyRemaining--;
                else ctx.delivery.confirm(transfer.credit(), target, GatherMarks.otherHalf(target, mc.level.getBlockState(target)));
                moved = true;
                transfer = null;
                phase = Phase.TRANSFER;
            }
            case CLOSE -> {
                if (ContainerMenus.isOpen(mc)) return Result.INTERRUPTED;
                target = null;
                phase = Phase.NEXT;
            }
        }
        return Result.ACTIVE;
    }

    private boolean ownsMenu(Minecraft mc) {
        return menu != null && mc.player.containerMenu == menu && mc.level.getBlockState(target).getBlock() == block
                && inReach(mc);
    }

    private double distance(Minecraft mc) {
        return BlockInteraction.distanceToBlockSq(mc.player.getEyePosition(), target);
    }

    private boolean inReach(Minecraft mc) { return distance(mc) <= PlayerUtil.blockReachSq(mc.player); }

    private Result close(Minecraft mc) {
        baritone.cancelPathing();
        ContainerMenus.close(mc);
        menu = null;
        cooldown = BaritoneSettings.CONTAINER_CLOSE_DELAY.getIntegerValue();
        phase = Phase.CLOSE;
        return Result.ACTIVE;
    }

    public void reset() {
        pending.clear();
        phase = null;
        menu = null;
        transfer = null;
        target = null;
        block = null;
        purpose = null;
    }
}
