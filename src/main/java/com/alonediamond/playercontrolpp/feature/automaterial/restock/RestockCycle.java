package com.alonediamond.playercontrolpp.feature.automaterial.restock;

/** 续料进度。换菜单、开始下一轮和停止任务分别清理不同范围的计数。 */
final class RestockCycle {
    private static final int TRANSFER_DELAY_TICKS = 2; // 相邻两次取物最少相隔的 tick 数
    private static final int MAX_DRY_TICKS = 8; // 连续未取到物品的检查次数，不含冷却
    private static final int MAX_SHULKERS = 3; // 每轮从所有容器合计带回的含料盒上限
    private static final int MAX_NO_GAIN_CYCLES = 3; // 连续无进展达到此轮数就停止

    private int noGainCycles;
    private boolean leftForContainers;
    private boolean gained;
    private int shulkersTaken;
    private boolean tookFromMenu;
    private int transferCooldown;
    private int dryTicks;

    void reset() {
        noGainCycles = 0;
        begin();
    }

    void begin() {
        leftForContainers = false;
        gained = false;
        shulkersTaken = 0;
        beginMenu();
    }

    /** 取消 builder 后才记为出门。本轮不能再次出门，也不能直接恢复旧蓝图。 */
    void leaveForContainers() {
        leftForContainers = true;
    }

    boolean leftForContainers() {
        return leftForContainers;
    }

    void beginMenu() {
        tookFromMenu = false;
        transferCooldown = 0;
        dryTicks = 0;
    }

    /** 在菜单检查前递减，归零的同一 tick 允许取物。 */
    void tickCooldown() {
        if (transferCooldown > 0) transferCooldown--;
    }

    boolean coolingDown() {
        return transferCooldown > 0;
    }

    boolean canTakeShulker() {
        return shulkersTaken < MAX_SHULKERS;
    }

    void recordShulker() {
        shulkersTaken++;
        recordTake();
    }

    void recordTake() {
        gained = true;
        tookFromMenu = true;
        transferCooldown = TRANSFER_DELAY_TICKS;
        dryTicks = 0;
    }

    boolean tookFromMenu() {
        return tookFromMenu;
    }

    boolean recordMissAndCheckLimit() {
        return ++dryTicks >= MAX_DRY_TICKS;
    }

    boolean gained() {
        return gained;
    }

    /** 没有散装缺口时只整理快捷栏，这种暂停与出门空手而归共用无进展计数。 */
    void finishHotbarOnly(int promoted) {
        gained = promoted > 0;
        finish();
    }

    void finish() {
        noGainCycles = gained ? 0 : noGainCycles + 1;
    }

    boolean stalled() {
        return noGainCycles >= MAX_NO_GAIN_CYCLES;
    }
}
