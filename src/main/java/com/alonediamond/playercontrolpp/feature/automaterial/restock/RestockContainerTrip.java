package com.alonediamond.playercontrolpp.feature.automaterial.restock;

import com.alonediamond.playercontrolpp.compat.ScreenCompat;
import com.alonediamond.playercontrolpp.config.Configs;
import com.alonediamond.playercontrolpp.config.choice.RestockContainerSource;
import com.alonediamond.playercontrolpp.feature.automaterial.ScopedBlockMarks.Availability;
import com.alonediamond.playercontrolpp.feature.automaterial.container.CachedContainerSource;
import com.alonediamond.playercontrolpp.feature.automaterial.container.GatherMarks;
import com.alonediamond.playercontrolpp.integration.BaritoneIntegration;
import com.alonediamond.playercontrolpp.interaction.BlockInteraction;
import com.alonediamond.playercontrolpp.util.ItemUtil;
import com.alonediamond.playercontrolpp.util.MessageUtil;
import com.alonediamond.playercontrolpp.util.ModLog;
import com.alonediamond.playercontrolpp.util.PlayerUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 一趟世界容器续料。候选来源在出发前确定，途中和取物时仍按当前标记检查禁取。 */
final class RestockContainerTrip {
    enum Result { ACTIVE, DONE, INVENTORY_FULL, INTERRUPTED }
    private enum Phase { PATHING, RETRY_OPEN, OPENING, TRANSFERRING }

    private static final int OPEN_WAIT_TICKS = 12; // 每次点击后等待菜单的 tick 数
    private static final int MAX_OPEN_ATTEMPTS = 3; // 每个容器包含首次点击的尝试上限
    private static final int PATHING_SETTLE_TICKS = 5; // 启动寻路后暂不检查卡住和提前结束
    private static final int PATHING_STUCK_LIMIT = 120; // 连续停留超过此 tick 数时换箱
    private static final double STUCK_EPSILON_SQ = 0.04; // 每 tick 位移不足 0.2 格视为停留
    private static final double NEARBY_DISTANCE_SQ = 36.0; // 寻路停止时在 6 格内补尝试一次

    private final BaritoneIntegration baritone = BaritoneIntegration.getInstance();
    private final MarkedContainerManager containerManager = MarkedContainerManager.getInstance();
    private final RestockInventory inventory;
    private final RestockCycle cycle;
    private final List<BlockPos> candidates = new ArrayList<>();
    private int nextCandidate;

    private boolean markedContainerTrip;
    private Phase phase;
    private BlockPos target;
    private AbstractContainerMenu sourceMenu;
    private int pathingTicks;
    private int stuckTicks;
    private Vec3 lastPlayerPos;
    private int openCooldown;
    private int openAttempts;

    RestockContainerTrip(RestockInventory inventory, RestockCycle cycle) {
        this.inventory = inventory;
        this.cycle = cycle;
    }

    static boolean usesCache() {
        return Configs.Restocks.RESTOCK_CONTAINER_SOURCE.getOptionListValue() == RestockContainerSource.CHEST_TRACKER;
    }

    BlockPos target() {
        return target;
    }

    String debugStatus() {
        return "RestockContainerTrip=" + phase + " target=" + target + " openAttempts=" + openAttempts;
    }

    void clear() {
        candidates.clear();
        nextCandidate = 0;
        target = null;
        sourceMenu = null;
        phase = null;
    }

    /** 这里只选候选，失败返回提示键。候选可用后才由主流程取消暂停中的 builder。 */
    String prepare(Minecraft mc, List<RestockMaterials.Need> needs) {
        clear();
        markedContainerTrip = !usesCache();
        return markedContainerTrip ? prepareMarked(mc) : prepareCached(mc, needs);
    }

    private String prepareMarked(Minecraft mc) {
        MarkedContainerManager.Targets targets = containerManager.pickTargets(mc);
        if (targets.isEmpty()) {
            return targets.filtered() > 0 ? "playercontrolpp.message.restock.all_containers_filtered"
                    : "playercontrolpp.message.restock.no_containers";
        }
        if (targets.filtered() > 0) {
            MessageUtil.sendActionBar(mc, "playercontrolpp.message.restock.containers_filtered",
                    targets.disabled(), targets.tooFar(), targets.invalid());
        }
        candidates.addAll(targets.positions());
        return null;
    }

    private String prepareCached(Minecraft mc, List<RestockMaterials.Need> needs) {
        CachedContainerSource source = new CachedContainerSource();
        CachedContainerSource.Scope scope = source.scope(Configs.Restocks.RESTOCK_CONTAINER_MAX_DISTANCE.getIntegerValue());
        if (scope.error() != null) return scope.error();

        Set<BlockPos> found = new HashSet<>();
        for (RestockMaterials.Need need : needs) {
            if (ItemUtil.countLoose(mc.player, need.item()) >= need.target()) continue;
            found.addAll(source.find(mc, need.item(), scope.range(), false,
                    inventory.canUseShulkers(), GatherMarks.blacklist(mc)));
        }
        if (found.isEmpty()) return "playercontrolpp.message.restock.cache_empty";

        candidates.addAll(found);
        candidates.sort(Comparator.comparingDouble(pos -> pos.distSqr(mc.player.blockPosition())));
        return null;
    }

    Result start(Minecraft mc, int materialCount) {
        MessageUtil.sendActionBar(mc, "playercontrolpp.message.restock.gathering", materialCount, candidates.size());
        return navigate(mc);
    }

    boolean targetBlocked(Minecraft mc) {
        return blocked(mc, target);
    }

    private boolean blocked(Minecraft mc, BlockPos pos) {
        return markedContainerTrip ? GatherMarks.blockedSource(mc, pos) : GatherMarks.blocked(mc, pos);
    }

    private Availability availability(Minecraft mc, BlockPos pos) {
        return markedContainerTrip ? containerManager.availability(mc.level, pos) : Availability.VALID;
    }

    private Result navigate(Minecraft mc) {
        while (nextCandidate < candidates.size()) {
            BlockPos candidate = candidates.get(nextCandidate++);
            if (blocked(mc, candidate) || availability(mc, candidate) == Availability.INVALID) continue;
            target = candidate;
            sourceMenu = null;
            pathingTicks = 0;
            stuckTicks = 0;
            openAttempts = 0;
            lastPlayerPos = mc.player.position();
            baritone.pathTo(target);
            phase = Phase.PATHING;
            return Result.ACTIVE;
        }
        return Result.DONE;
    }

    Result skipTarget(Minecraft mc) {
        baritone.cancelPathing();
        return nextContainer(mc);
    }

    private Result nextContainer(Minecraft mc) {
        if (mc.player != null) mc.player.closeContainer();
        return navigate(mc);
    }

    Result tick(Minecraft mc) {
        return switch (phase) {
            case PATHING -> tickPathing(mc);
            case RETRY_OPEN -> tryOpenContainerClick(mc);
            case OPENING -> tickOpening(mc);
            case TRANSFERRING -> tickTransferring(mc);
        };
    }

    private Result tickPathing(Minecraft mc) {
        pathingTicks++;
        Availability status = availability(mc, target);
        if (status == Availability.INVALID) return skipTarget(mc);
        if (status == Availability.VALID
                && mc.player.blockPosition().distSqr(target) <= PlayerUtil.blockReachSq(mc.player)) {
            baritone.cancelPathing();
            return tryOpenContainerClick(mc);
        }

        if (pathingTicks <= PATHING_SETTLE_TICKS) return Result.ACTIVE;
        Vec3 pos = mc.player.position();
        if (pos.distanceToSqr(lastPlayerPos) < STUCK_EPSILON_SQ) {
            if (++stuckTicks > PATHING_STUCK_LIMIT) return skipTarget(mc);
        } else {
            stuckTicks = 0;
        }
        lastPlayerPos = pos;
        if (baritone.isPathing()) return Result.ACTIVE;

        // 寻路停止也可能表示找不到路，远处的箱子直接跳过。
        stuckTicks = 0;
        if (mc.player.blockPosition().distSqr(target) < NEARBY_DISTANCE_SQ) return tryOpenContainerClick(mc);
        return nextContainer(mc);
    }

    private Result tryOpenContainerClick(Minecraft mc) {
        if (availability(mc, target) != Availability.VALID) return nextContainer(mc);
        openAttempts++;
        try {
            BlockInteraction.lookAt(mc.player, target);
            BlockInteraction.useNearestFace(mc, target);
            openCooldown = OPEN_WAIT_TICKS;
            phase = Phase.OPENING;
        } catch (RuntimeException error) {
            // 发包前就失败时没有待检查的菜单。下个 tick 再尝试，只有换箱才重置次数。
            if (openAttempts >= MAX_OPEN_ATTEMPTS) {
                ModLog.warn("续料开箱失败，跳过 {}（已尝试 {} 次）", target, openAttempts, error);
                return nextContainer(mc);
            }
            phase = Phase.RETRY_OPEN;
        }
        return Result.ACTIVE;
    }

    private Result tickOpening(Minecraft mc) {
        if (openCooldown > 0) {
            openCooldown--;
            return Result.ACTIVE;
        }
        if (!(ScreenCompat.getScreen(mc) instanceof AbstractContainerScreen<?>)) {
            if (openAttempts >= MAX_OPEN_ATTEMPTS) return nextContainer(mc);
            return tryOpenContainerClick(mc);
        }

        if (!BlockInteraction.lastUseWas(target)) return Result.INTERRUPTED;
        cycle.beginMenu();
        sourceMenu = mc.player.containerMenu;
        phase = Phase.TRANSFERRING;
        return Result.ACTIVE;
    }

    private Result tickTransferring(Minecraft mc) {
        if (mc.player.containerMenu != sourceMenu || sourceMenu == mc.player.inventoryMenu
                || !(ScreenCompat.getScreen(mc) instanceof AbstractContainerScreen<?>)) {
            return nextContainer(mc);
        }
        if (PlayerUtil.isInventoryFull(mc.player)) return Result.INVENTORY_FULL;
        if (cycle.coolingDown() || inventory.takeFromContainer(mc, sourceMenu)) return Result.ACTIVE;
        if (!cycle.recordMissAndCheckLimit()) return Result.ACTIVE;
        if (!cycle.tookFromMenu()) {
            MessageUtil.sendActionBar(mc, "playercontrolpp.message.restock.container_no_match");
        }
        return nextContainer(mc);
    }
}
