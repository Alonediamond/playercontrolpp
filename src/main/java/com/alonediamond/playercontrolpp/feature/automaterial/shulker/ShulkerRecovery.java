package com.alonediamond.playercontrolpp.feature.automaterial.shulker;

import com.alonediamond.playercontrolpp.compat.ScreenCompat;
import com.alonediamond.playercontrolpp.config.Configs.BaritoneSettings;
import com.alonediamond.playercontrolpp.integration.BaritoneIntegration;
import com.alonediamond.playercontrolpp.integration.BaritoneOverrides;
import com.alonediamond.playercontrolpp.inventory.SlotTransfer;
import com.alonediamond.playercontrolpp.util.ItemUtil;
import com.alonediamond.playercontrolpp.util.PlayerUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** 只跟随这次挖盒产生的掉落物。实体消失不代表玩家收到了盒子，入包仍由存取流程核对。 */
final class ShulkerRecovery {
    private static final int WAIT_TICKS = 10; // 先等待原版拾取延迟
    private static final int FIND_TICKS = 30; // 超过这个窗口不再认领新掉落实体
    private static final int REPATH_TICKS = 6; // 掉落物滚动时限制重新提交目标的频率
    private static final int SPAWN_RADIUS = 3; // 只在挖掘位置附近认领，单位为格
    private static final int MAX_DISTANCE = 8; // 相对玩家和挖掘位置的最大追踪距离，单位为格
    private final BaritoneIntegration baritone = BaritoneIntegration.getInstance();
    private final DropClaim claim = new DropClaim();
    private final List<ItemStack> contents = new ArrayList<>();
    private ItemEntity tracked;
    private BlockPos lastSeen;
    private BlockPos origin;
    private boolean followed;
    private BlockPos goal;
    private int lastPathTick;
    private boolean pathFailed;

    void prepare(Minecraft mc, BlockPos pos) {
        clear();
        origin = mc.player.blockPosition().immutable();
        for (Slot slot : mc.player.containerMenu.slots) {
            if (!SlotTransfer.isPlayerSlot(mc, slot) && slot.hasItem()) contents.add(slot.getItem().copy());
        }
        for (ItemEntity entity : mc.level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(MAX_DISTANCE))) {
            claim.existing.add(entity.getUUID());
        }
    }

    static ItemStack shell(ItemStack stack) {
        ItemStack copy = stack.copy();
        copy.remove(DataComponents.CONTAINER);
        return copy;
    }

    static boolean matches(ItemStack box, ItemStack identity, List<ItemStack> expected) {
        if (!ItemUtil.isShulkerBox(box) || box.getCount() != 1
                || !ItemStack.isSameItemSameComponents(shell(box), identity)) return false;
        List<ItemStack> actual = ItemUtil.contentsOf(box);
        if (actual.size() != expected.size()) return false;
        for (int i = 0; i < actual.size(); i++) {
            ItemStack stack = actual.get(i);
            ItemStack wanted = expected.get(i);
            if (stack.getCount() != wanted.getCount() || !ItemStack.isSameItemSameComponents(stack, wanted)) return false;
        }
        return true;
    }

    boolean accepts(ItemStack box, ItemStack identity) {
        return !claim.ambiguous && matches(box, identity, contents);
    }

    BlockPos lastSeen() { return lastSeen; }

    void tick(Minecraft mc, BlockPos mined, ItemStack identity, int ticks) {
        if (tracked == null && claim.searching(ticks)) findDrop(mc, mined, identity);
        if (tracked == null || !tracked.isAlive() || !accepts(tracked.getItem(), identity)) {
            stopWalking();
            return;
        }
        lastSeen = tracked.blockPosition().immutable();
        if (pathFailed || !BaritoneSettings.FOLLOW_SHULKER_DROP.getBooleanValue()
                || ScreenCompat.getScreen(mc) != null || mc.player.containerMenu != mc.player.inventoryMenu
                || tracked.position().distanceToSqr(Vec3.atCenterOf(mined)) > MAX_DISTANCE * MAX_DISTANCE
                || tracked.position().distanceToSqr(mc.player.position()) > MAX_DISTANCE * MAX_DISTANCE
                || mc.player.blockPosition().equals(lastSeen)) {
            stopWalking();
            return;
        }
        if (!shouldRepath(ticks, lastPathTick, goal, lastSeen)) return;
        lastPathTick = ticks;
        if (baritone.walkToRecoveryPosition(lastSeen)) {
            goal = lastSeen;
            followed = true;
        } else {
            pathFailed = true;
        }
    }

    private void findDrop(Minecraft mc, BlockPos mined, ItemStack identity) {
        AABB area = new AABB(mined).inflate(SPAWN_RADIUS);
        for (ItemEntity drop : mc.level.getEntitiesOfClass(ItemEntity.class, area)) {
            if (!matches(drop.getItem(), identity, contents)) continue;
            if (claim.consider(drop.getUUID())) tracked = drop;
            if (claim.ambiguous) {
                tracked = null;
                return;
            }
        }
    }

    static boolean shouldRepath(int ticks, int lastPathTick, BlockPos goal, BlockPos seen) {
        return ticks >= WAIT_TICKS && ticks - lastPathTick >= REPATH_TICKS && !seen.equals(goal);
    }

    /** 旧实体不能认领。同一轮出现两个内容相同的新实体后，即使只剩一个也无法确认归属。 */
    static final class DropClaim {
        final Set<UUID> existing = new HashSet<>();
        private UUID candidate;
        private boolean ambiguous;

        boolean searching(int ticks) {
            return !ambiguous && candidate == null && ticks <= FIND_TICKS;
        }

        boolean consider(UUID id) {
            if (ambiguous || existing.contains(id)) return false;
            if (candidate != null && !candidate.equals(id)) {
                ambiguous = true;
                return false;
            }
            candidate = id;
            return true;
        }

        void reset() {
            candidate = null;
            ambiguous = false;
            existing.clear();
        }
    }

    boolean canReach(Minecraft mc, BlockPos source) {
        return mc.player.getEyePosition().distanceToSqr(Vec3.atCenterOf(source)) <= PlayerUtil.blockReachSq(mc.player);
    }

    boolean returnIfNeeded(Minecraft mc, BlockPos source) {
        stopWalking();
        if (!followed || canReach(mc, source) || !BaritoneSettings.FOLLOW_SHULKER_DROP.getBooleanValue()
                || origin.distSqr(mc.player.blockPosition()) > MAX_DISTANCE * MAX_DISTANCE
                || !baritone.walkToRecoveryPosition(origin)) return false;
        goal = origin;
        return true;
    }

    private void stopWalking() {
        if (goal == null) return;
        baritone.cancelPathing();
        BaritoneOverrides.endPickup();
        goal = null;
    }

    void clear() {
        stopWalking();
        tracked = null;
        lastSeen = null;
        lastPathTick = 0;
        origin = null;
        followed = pathFailed = false;
        claim.reset();
        contents.clear();
    }
}
