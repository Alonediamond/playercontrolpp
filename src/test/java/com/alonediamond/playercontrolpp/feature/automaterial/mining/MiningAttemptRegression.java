package com.alonediamond.playercontrolpp.feature.automaterial.mining;

import com.alonediamond.playercontrolpp.feature.automaterial.mining.MiningAttempt.Decision;
import net.minecraft.core.BlockPos;

import java.util.List;
import java.util.function.BooleanSupplier;

/** 用短时限核对挖掘的逐 tick 决策，不启动 Baritone 或读取玩家配置。 */
public final class MiningAttemptRegression {
    private static final List<String> SOURCES = List.of("minecraft:iron_ore", "minecraft:deepslate_iron_ore");
    private static final BooleanSupplier UNEXPECTED_QUERY = () -> {
        throw new AssertionError("达标或越界后不再查询 Baritone");
    };
    private static int checks;

    private MiningAttemptRegression() {}

    public static int run() {
        checks = 0;
        progressAndSourceChanges();
        timeLimitSpansSources();
        distanceAndCompletion();
        return checks;
    }

    private static void progressAndSourceChanges() {
        MiningAttempt attempt = new MiningAttempt(SOURCES, BlockPos.ZERO, 2, 8);
        check(attempt.currentSource().equals(SOURCES.getFirst()), "先挖首选来源");
        check(step(attempt, 2) == Decision.CONTINUE, "起始库存不计为进展");
        check(step(attempt, 2) == Decision.CONTINUE, "刚好达到停滞阈值仍等待");
        check(step(attempt, 3) == Decision.CONTINUE, "实际增长重置停滞计时");
        check(step(attempt, 1) == Decision.CONTINUE, "持有量下降不算进展");
        check(step(attempt, 3) == Decision.CONTINUE, "仅恢复到原有数量不重置停滞计时");
        check(step(attempt, 3) == Decision.SWITCH_SOURCE && attempt.currentSource().equals(SOURCES.get(1)),
                "超过停滞阈值后换到下一种矿源");
        check(step(attempt, 3) == Decision.CONTINUE, "换源后重新计算停滞时间");
        check(step(attempt, 3) == Decision.CONTINUE, "最后一个来源也享有完整等待时间");
        check(step(attempt, 3) == Decision.EXHAUSTED, "来源用完不能重试第一种矿源");
    }

    private static Decision step(MiningAttempt attempt, int held) {
        return attempt.tick(BlockPos.ZERO, held, () -> true, 4, 10, 2);
    }

    private static void timeLimitSpansSources() {
        MiningAttempt attempt = new MiningAttempt(SOURCES, BlockPos.ZERO, 2, 8);
        check(attempt.tick(BlockPos.ZERO, 2, () -> true, 4, 3, 1) == Decision.CONTINUE, "首个来源开始等待");
        check(attempt.tick(BlockPos.ZERO, 2, () -> true, 4, 3, 1) == Decision.SWITCH_SOURCE, "第二 tick 换源");
        check(attempt.tick(BlockPos.ZERO, 3, () -> true, 4, 3, 1) == Decision.CONTINUE, "总时限最后一 tick 仍可挖掘");
        check(attempt.tick(BlockPos.ZERO, 8, UNEXPECTED_QUERY, 4, 3, 1) == Decision.EXHAUSTED,
                "换源及物品增加不延长总时限，超时优先于达标");
    }

    private static void distanceAndCompletion() {
        BlockPos edge = new BlockPos(4, 0, 0);
        MiningAttempt distance = new MiningAttempt(SOURCES, BlockPos.ZERO, 2, 8);
        check(distance.tick(edge, 2, () -> true, 4, 10, 1) == Decision.CONTINUE, "半径边界仍能挖掘");
        check(distance.tick(edge, 2, () -> true, 4, 10, 1) == Decision.SWITCH_SOURCE, "在边界换源");
        check(distance.tick(new BlockPos(4, 0, 1), 8, UNEXPECTED_QUERY, 4, 10, 1) == Decision.EXHAUSTED,
                "换源不移动范围中心，越界优先于达标");

        MiningAttempt stopped = new MiningAttempt(SOURCES, BlockPos.ZERO, 2, 8);
        check(stopped.tick(edge, 7, () -> false, 4, 10, 1) == Decision.STOPPED,
                "Baritone 自行结束且未达标时交还配方流程");
        MiningAttempt complete = new MiningAttempt(SOURCES, BlockPos.ZERO, 2, 8);
        check(complete.tick(edge, 8, UNEXPECTED_QUERY, 4, 10, 1) == Decision.SATISFIED,
                "实际物品数达到总量时无需等待 Baritone");
    }

    private static void check(boolean passed, String scenario) {
        if (!passed) throw new AssertionError(scenario);
        checks++;
    }
}
