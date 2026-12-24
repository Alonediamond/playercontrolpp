package com.alonediamond.playercontrolpp.feature.automaterial.restock;

/** 续料的菜单、出门和跨轮计数不依赖 MC 窗口或 Baritone 实例。 */
public final class RestockCycleRegression {
    private static int checks;

    public static int run() {
        checks = 0;
        transferDelayAndDryLimit();
        returnWithShulkers();
        consecutiveNoGainCycles();
        return checks;
    }

    private static void transferDelayAndDryLimit() {
        RestockCycle cycle = new RestockCycle();
        cycle.begin();
        for (int miss = 1; miss <= 7; miss++) {
            check(!cycle.recordMissAndCheckLimit(), "前七次未取到不换箱");
        }
        cycle.recordTake();
        check(cycle.tookFromMenu() && cycle.gained(), "取到散装同时记入菜单与本轮进度");
        cycle.tickCooldown();
        check(cycle.coolingDown(), "成功取物后下一 tick 不得再次点击");
        cycle.tickCooldown();
        check(!cycle.coolingDown(), "相隔两 tick 即可再次取物");
        for (int miss = 1; miss <= 7; miss++) {
            check(!cycle.recordMissAndCheckLimit(), "取物成功后空转次数从头计算");
        }
        check(cycle.recordMissAndCheckLimit(), "连续八次未取到才换箱");
        cycle.beginMenu();
        check(!cycle.tookFromMenu() && !cycle.recordMissAndCheckLimit(), "新菜单不继承旧菜单的结果");
        check(cycle.gained(), "换箱保留本轮已取到的进度");
    }

    private static void returnWithShulkers() {
        RestockCycle cycle = new RestockCycle();
        cycle.begin();
        cycle.beginMenu();
        cycle.recordTake();
        check(!cycle.leftForContainers(), "身上开盒不取消 builder，仍可安排容器行程");
        cycle.leaveForContainers();
        for (int box = 1; box <= 3; box++) {
            cycle.beginMenu();
            check(cycle.canTakeShulker() && !cycle.coolingDown(), "不同箱子共用本轮盒子额度，点击冷却独立");
            cycle.recordShulker();
        }
        cycle.beginMenu();
        check(!cycle.canTakeShulker(), "一轮最多取三个含料盒");
        check(cycle.leftForContainers(), "拆带回的盒子仍算已出门，不能再出发或恢复旧蓝图");
        cycle.finish();
        cycle.begin();
        check(!cycle.leftForContainers() && cycle.canTakeShulker() && !cycle.gained(), "下一轮重置出门和取物进度");
        cycle.recordShulker();
        check(cycle.gained() && cycle.coolingDown(), "只取到盒子也算本轮进展并进入冷却");
    }

    private static void consecutiveNoGainCycles() {
        RestockCycle cycle = new RestockCycle();
        cycle.begin();
        cycle.finishHotbarOnly(0);
        cycle.begin();
        cycle.finish();
        check(!cycle.stalled(), "快捷栏和取物连续两轮无进展仍可重试");
        cycle.begin();
        cycle.finishHotbarOnly(1);
        cycle.begin();
        cycle.finish();
        check(!cycle.stalled(), "整理快捷栏有进展后重新计数");
        cycle.begin();
        cycle.recordTake();
        cycle.finish();
        for (int round = 1; round <= 3; round++) {
            cycle.begin();
            cycle.finish();
            check(cycle.stalled() == (round == 3), "取到物品后须再次连续三轮无进展才停止");
        }
        cycle.reset();
        check(!cycle.stalled() && !cycle.gained(), "停止任务清空跨轮计数");
    }

    private static void check(boolean passed, String scenario) {
        if (!passed) throw new AssertionError(scenario);
        checks++;
    }
}
