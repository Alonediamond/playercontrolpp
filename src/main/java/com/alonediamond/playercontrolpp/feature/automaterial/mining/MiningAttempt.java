package com.alonediamond.playercontrolpp.feature.automaterial.mining;

import com.alonediamond.playercontrolpp.config.Configs;
import net.minecraft.core.BlockPos;

import java.util.List;
import java.util.function.BooleanSupplier;

/** 同一种原料的一次挖掘。换矿源只重置停滞计时，总时限和半径始终从第一次出发算起。 */
public final class MiningAttempt {
    public enum Decision { CONTINUE, SWITCH_SOURCE, SATISFIED, EXHAUSTED, STOPPED }

    private final List<String> sources;
    private final BlockPos origin;
    private final int target;
    private int sourceIndex;
    private int lastCount;
    private int elapsedTicks;
    private int stalledTicks;

    public MiningAttempt(List<String> sources, BlockPos origin, int initialCount, int target) {
        if (sources.isEmpty()) throw new IllegalArgumentException("missing mining sources");
        this.sources = List.copyOf(sources);
        this.origin = origin.immutable();
        this.lastCount = initialCount;
        this.target = target;
    }

    public String currentSource() {
        return sources.get(sourceIndex);
    }

    public Decision tick(BlockPos position, int accounted, BooleanSupplier isMining) {
        // 允许玩家在挖掘途中调整范围和时限。
        return tick(position, accounted, isMining, Configs.BaritoneSettings.MINING_SEARCH_RADIUS.getIntegerValue(),
                Configs.BaritoneSettings.MINING_ATTEMPT_TICKS.getIntegerValue(),
                Configs.BaritoneSettings.MINING_STALL_TICKS.getIntegerValue());
    }

    Decision tick(BlockPos position, int accounted, BooleanSupplier isMining,
                  int radius, int attemptLimitTicks, int stallLimitTicks) {
        // 保持判定优先级。越界先停，数量达标时即使 Baritone 已自行结束也算成功。
        elapsedTicks++;
        if (elapsedTicks > attemptLimitTicks || origin.distSqr(position) > (long) radius * radius) {
            return Decision.EXHAUSTED;
        }
        if (accounted >= target) return Decision.SATISFIED;
        if (!isMining.getAsBoolean()) return Decision.STOPPED;

        if (accounted > lastCount) {
            lastCount = accounted;
            stalledTicks = 0;
            return Decision.CONTINUE;
        }
        stalledTicks++;
        if (stalledTicks <= stallLimitTicks) return Decision.CONTINUE;
        if (sourceIndex + 1 >= sources.size()) return Decision.EXHAUSTED;

        sourceIndex++;
        stalledTicks = 0;
        lastCount = accounted;
        return Decision.SWITCH_SOURCE;
    }
}
