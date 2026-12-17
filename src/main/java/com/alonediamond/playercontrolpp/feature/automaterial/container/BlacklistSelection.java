package com.alonediamond.playercontrolpp.feature.automaterial.container;

import com.alonediamond.playercontrolpp.compat.WorldMarkScope;
import com.alonediamond.playercontrolpp.feature.ClientFeature;
import com.alonediamond.playercontrolpp.integration.LitematicaIntegration;
import com.alonediamond.playercontrolpp.integration.LitematicaIntegration.SelectionBounds;
import com.alonediamond.playercontrolpp.inventory.ContainerMenus;
import com.alonediamond.playercontrolpp.util.MessageUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** 只读取当前选区内已加载的容器，不开菜单，也不请求加载区块。 */
public final class BlacklistSelection implements ClientFeature {
    public static final BlacklistSelection INSTANCE = new BlacklistSelection();
    private static final String MESSAGE = "playercontrolpp.message.blacklist.";
    // 每 tick 最多探测 1024 个区块，按整区块检查约 2 ms 的软预算。
    private static final int CHUNKS_PER_TICK = 1024;
    private static final long TICK_BUDGET_NANOS = 2_000_000L;

    private Scan scan;

    private BlacklistSelection() {}

    public void start(Minecraft mc) {
        if (mc.player == null || mc.player.isDeadOrDying() || mc.level == null) return;
        WorldMarkScope scope = WorldMarkScope.current(mc);
        if (scope == null) {
            MessageUtil.sendActionBar(mc, "playercontrolpp.message.marks.requires_world");
            return;
        }
        LitematicaIntegration litematica = LitematicaIntegration.getInstance();
        if (!litematica.isLoaded()) {
            MessageUtil.sendActionBar(mc, MESSAGE + "selection_missing_mod");
            return;
        }
        List<SelectionBounds> boxes = litematica.getCurrentSelectionBounds();
        if (boxes.isEmpty()) {
            MessageUtil.sendActionBar(mc, "playercontrolpp.message.schematic_cache.no_selection");
            return;
        }
        scan = new Scan(mc.level, scope, boxes);
        MessageUtil.sendActionBar(mc, MESSAGE + "selection_scanning");
    }

    @Override
    public boolean isActive() {
        return scan != null;
    }

    @Override
    public void onWorldChange() {
        scan = null;
    }

    @Override
    public void onClientTick(Minecraft mc) {
        Scan current = scan;
        if (current == null) return;
        // 只有正常完成本 tick 且仍有剩余区块时才保留任务，异常或中断不提交部分结果。
        scan = null;
        if (mc.level != current.level || mc.player == null || mc.player.isDeadOrDying()) return;
        if (!current.advance()) {
            scan = current;
            return;
        }
        if (!current.scope.equals(WorldMarkScope.current(mc))) return;
        int added = GatherMarks.addBlacklisted(current.scope, current.level, current.positions);
        MessageUtil.sendActionBar(mc, MESSAGE + (current.unloaded ? "selection_partial" : "selection_done"), added);
    }

    private static final class Scan {
        private final ClientLevel level;
        private final WorldMarkScope scope;
        private final List<SelectionBounds> boxes;
        // 子区可在同一区块内覆盖不同高度，按实际容器坐标去重。
        private final Set<BlockPos> positions = new LinkedHashSet<>();
        private int index;
        private int chunkX;
        private int chunkZ;
        private boolean unloaded;

        private Scan(ClientLevel level, WorldMarkScope scope, List<SelectionBounds> boxes) {
            this.level = level;
            this.scope = scope;
            this.boxes = List.copyOf(boxes);
            beginBox();
        }

        private void beginBox() {
            BlockPos min = boxes.get(index).min();
            chunkX = min.getX() >> 4;
            chunkZ = min.getZ() >> 4;
        }

        private boolean advance() {
            long start = System.nanoTime();
            for (int i = 0; i < CHUNKS_PER_TICK; i++) {
                SelectionBounds box = boxes.get(index);
                LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
                if (chunk == null) {
                    unloaded = true;
                } else {
                    collect(chunk, box.min(), box.max());
                }
                if (++chunkX > (box.max().getX() >> 4)) {
                    chunkX = box.min().getX() >> 4;
                    if (++chunkZ > (box.max().getZ() >> 4)) {
                        if (++index == boxes.size()) return true;
                        beginBox();
                    }
                }
                if (System.nanoTime() - start >= TICK_BUDGET_NANOS) break;
            }
            return false;
        }

        private void collect(LevelChunk chunk, BlockPos min, BlockPos max) {
            // 读取方块实体可能顺带移除已失效的条目，不能直接遍历原映射。
            for (BlockPos pos : List.copyOf(chunk.getBlockEntities().keySet())) {
                if (pos.getX() < min.getX() || pos.getX() > max.getX()
                        || pos.getY() < min.getY() || pos.getY() > max.getY()
                        || pos.getZ() < min.getZ() || pos.getZ() > max.getZ()) continue;
                if (ContainerMenus.isMarkedStorage(level, pos)) positions.add(pos.immutable());
            }
        }
    }
}
