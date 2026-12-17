package com.alonediamond.playercontrolpp.feature.automaterial.container;

import com.alonediamond.playercontrolpp.feature.automaterial.GatherContext;
import com.alonediamond.playercontrolpp.feature.automaterial.MarkDirectory;
import com.alonediamond.playercontrolpp.feature.automaterial.MarkDirectory.Use;
import com.alonediamond.playercontrolpp.compat.WorldMarkScope;
import com.alonediamond.playercontrolpp.config.Configs.BaritoneSettings;
import com.alonediamond.playercontrolpp.feature.automaterial.ScopedBlockMarks;
import com.alonediamond.playercontrolpp.feature.automaterial.ScopedBlockMarks.Availability;
import com.alonediamond.playercontrolpp.feature.automaterial.ScopedBlockMarks.Mark;
import com.alonediamond.playercontrolpp.inventory.ContainerMenus;
import com.alonediamond.playercontrolpp.util.MessageUtil;
import fi.dy.masa.malilib.config.options.ConfigStringList;
import fi.dy.masa.malilib.util.StringUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;

/** 黑名单只限制取物，归还借盒和向明确标记的交付箱写入不受影响。 */
public enum GatherMarks {
    BLACKLIST(BaritoneSettings.BLACKLIST, "blacklist"),
    BOX_SUPPLY(BaritoneSettings.BOX_SUPPLY, "box_supply"),
    DELIVERY(BaritoneSettings.DELIVERY, "delivery");

    private final ScopedBlockMarks marks;
    private final String label;
    private long revision = -1;
    private WorldMarkScope scope;
    private Set<BlockPos> positions = Set.of();

    GatherMarks(ConfigStringList config, String label) {
        this.marks = new ScopedBlockMarks(config);
        this.label = label;
    }

    public ScopedBlockMarks marks() { return marks; }
    public String label() { return label; }
    public Use use() { return this == BOX_SUPPLY ? Use.SOURCE : Use.NO_WITHDRAWAL; }

    /** 一次解析当前维度的标记，扫描仓库时不逐箱解析配置或生成世界 UUID。 */
    public Set<BlockPos> positions(WorldMarkScope current) {
        if (revision != ScopedBlockMarks.revision() || !Objects.equals(scope, current)) {
            Set<BlockPos> enabled = new HashSet<>();
            for (Mark mark : marks.entries(current)) {
                if (mark.enabled()) enabled.add(mark.pos());
            }
            scope = current;
            positions = Set.copyOf(enabled);
            revision = ScopedBlockMarks.revision();
        }
        return positions;
    }

    public static BlockPos otherHalf(BlockPos pos, BlockState state) {
        if (state.getBlock() instanceof ChestBlock && state.hasProperty(ChestBlock.TYPE)
                && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            return pos.relative(ChestBlock.getConnectedDirection(state));
        }
        return null;
    }

    public static boolean matches(Level level, BlockPos pos, Set<BlockPos> selected) {
        if (selected.isEmpty() || pos == null) return false;
        if (selected.contains(pos)) return true;
        BlockPos other = otherHalf(pos, level.getBlockState(pos));
        return other != null && selected.contains(other);
    }

    public static Set<BlockPos> blacklist(Minecraft mc) {
        return BLACKLIST.positions(WorldMarkScope.current(mc));
    }

    /** 同一任务已交付的容器在关闭自动交付或删标记后仍要排除，避免重复抵扣。 */
    public static Set<BlockPos> forbidden(GatherContext ctx) {
        Set<BlockPos> excluded = blacklist(ctx.client);
        Set<BlockPos> deposited = ctx.delivery.destinations();
        if (!BaritoneSettings.AUTO_DELIVER.getBooleanValue() && deposited.isEmpty()) return excluded;
        Set<BlockPos> combined = new HashSet<>(excluded);
        combined.addAll(deposited);
        if (BaritoneSettings.AUTO_DELIVER.getBooleanValue()) {
            combined.addAll(DELIVERY.positions(WorldMarkScope.current(ctx.client)));
        }
        return Set.copyOf(combined);
    }

    public static boolean blocked(Minecraft mc, BlockPos pos) {
        return matches(mc.level, pos, blacklist(mc));
    }

    /** 旧配置可能冲突，或两个单箱后来才合成双箱。取料标记始终让位于禁取和交付标记。 */
    public static boolean blockedSource(Minecraft mc, BlockPos pos) {
        WorldMarkScope current = WorldMarkScope.current(mc);
        return matches(mc.level, pos, BLACKLIST.positions(current))
                || matches(mc.level, pos, DELIVERY.positions(current));
    }

    public static boolean excluded(GatherContext ctx, BlockPos pos) {
        Minecraft mc = ctx.client;
        return blocked(mc, pos) || matches(mc.level, pos, ctx.delivery.destinations())
                || BaritoneSettings.AUTO_DELIVER.getBooleanValue() && matches(mc.level, pos, DELIVERY.positions(WorldMarkScope.current(mc)));
    }

    public Availability availability(Level level, BlockPos pos) {
        return ScopedBlockMarks.availability(level, pos, target -> this == BLACKLIST
                ? ContainerMenus.isMarkedStorage(level, target)
                : ContainerMenus.isPlainStorageBlock(level.getBlockState(target).getBlock()));
    }

    public void mark(Minecraft mc) {
        WorldMarkScope current = WorldMarkScope.current(mc);
        if (current == null || mc.player == null) {
            MessageUtil.sendActionBar(mc, "playercontrolpp.message.marks.requires_world");
            return;
        }
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
        BlockPos pos = hit.getBlockPos();
        String name = StringUtils.translate("playercontrolpp.gui.marks." + label);
        if (removeMarked(mc.level, current, pos)) {
            MessageUtil.sendActionBar(mc, "playercontrolpp.message.marks.removed", name, pos.toShortString());
        } else if (availability(mc.level, pos) == Availability.VALID) {
            if (MarkDirectory.rejectConflict(mc, current, use(), pos)) return;
            marks.add(current, pos);
            MessageUtil.sendActionBar(mc, "playercontrolpp.message.marks.added", name, pos.toShortString());
        } else {
            MessageUtil.sendActionBar(mc, this == BLACKLIST ? "playercontrolpp.message.restock.mark_wrong_block"
                    : "playercontrolpp.message.marks.plain_storage");
        }
    }

    private boolean removeMarked(Level level, WorldMarkScope scope, BlockPos pos) {
        if (this != BLACKLIST) return marks.remove(scope, pos);
        // 选区可能保存了两半，手动坐标也可能只标了一半。对准任意一半都能一次解除。
        BlockPos other = otherHalf(pos, level.getBlockState(pos));
        List<Mark> remaining = new ArrayList<>(marks.entries(scope));
        if (!remaining.removeIf(mark -> mark.pos().equals(pos) || mark.pos().equals(other))) return false;
        marks.replace(scope, remaining);
        return true;
    }

    static int addBlacklisted(WorldMarkScope scope, Level level, Collection<BlockPos> positions) {
        if (scope == null) return 0;
        List<Mark> result = new ArrayList<>(BLACKLIST.marks.entries(scope));
        Set<BlockPos> seen = new HashSet<>();
        for (Mark mark : result) seen.add(mark.pos());
        int before = result.size();
        Predicate<BlockPos> conflict = MarkDirectory.conflicts(scope, level, Use.NO_WITHDRAWAL);
        for (BlockPos pos : positions) {
            if (seen.add(pos) && !conflict.test(pos)) result.add(new Mark(pos.immutable(), true));
        }
        if (result.size() > before) BLACKLIST.marks.replace(scope, result);
        return result.size() - before;
    }

    public boolean usable(GatherContext ctx, BlockPos pos) {
        Minecraft mc = ctx.client;
        return positions(WorldMarkScope.current(mc)).contains(pos)
                && availability(mc.level, pos) != Availability.INVALID
                && (this != BOX_SUPPLY || !blockedSource(mc, pos) && !matches(mc.level, pos, ctx.delivery.destinations()));
    }

    public List<BlockPos> nearestFirst(GatherContext ctx) {
        Minecraft mc = ctx.client;
        BlockPos origin = mc.player.blockPosition();
        return positions(WorldMarkScope.current(mc)).stream().filter(pos -> usable(ctx, pos))
                .sorted(Comparator.comparingDouble(pos -> pos.distSqr(origin))).toList();
    }
}
