package com.alonediamond.playercontrolpp.integration;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** 临时覆盖只在本次任务有效。Baritone 保存其他设置时，也必须写出玩家本来的值。 */
public final class BaritoneOverrides {
    private static final List<OverrideValue<?>> active = new ArrayList<>();
    private static boolean protectingGather;
    private static boolean protectingBuild;
    private static boolean mining;
    private static int pickupStart = -1;

    private BaritoneOverrides() {}

    private static final class OverrideValue<T> {
        private final Supplier<T> read;
        private final Consumer<T> write;
        private final Supplier<T> replacement;
        private T original;
        private T applied;
        private boolean installed;

        private OverrideValue(Supplier<T> read, Consumer<T> write, Supplier<T> replacement) {
            this.read = read;
            this.write = write;
            this.replacement = replacement;
        }

        private void apply() {
            if (installed) return;
            original = read.get();
            applied = replacement.get();
            write.accept(applied);
            installed = true;
        }

        private void restore() {
            // 只撤销自己写入的引用。玩家在任务中显式改过的设置应保留。
            if (installed && read.get() == applied) write.accept(original);
            installed = false;
        }
    }

    public static <T> void install(Supplier<T> read, Consumer<T> write, Supplier<T> value) {
        OverrideValue<T> entry = new OverrideValue<>(read, write, value);
        active.add(entry);
        entry.apply();
    }

    public static void protect(boolean gather) {
        protectingGather = gather;
        protectingBuild = !gather;
    }

    public static boolean blockForcedBreak() {
        return pickupStart >= 0 || protectingBuild || protectingGather && !mining;
    }

    public static boolean mining() { return mining && pickupStart < 0; }

    /** 回收是备货内的短途移动。仅撤掉本次追加的选项，保留外层寻路保护。 */
    public static boolean beginPickup() {
        if (pickupStart >= 0) return false;
        pickupStart = active.size();
        return true;
    }

    public static void endPickup() {
        if (pickupStart < 0) return;
        while (active.size() > pickupStart) active.removeLast().restore();
        pickupStart = -1;
    }

    /** 切换前取消旧目标，避免沿用按允许破坏计算出来的路径。 */
    public static void mining(boolean enabled) {
        if (!protectingGather || mining == enabled) return;
        suspend();
        mining = enabled;
        resume();
    }

    public static void suspend() {
        for (OverrideValue<?> entry : active.reversed()) entry.restore();
    }

    public static void resume() {
        for (OverrideValue<?> entry : active) entry.apply();
    }

    public static void clear() {
        suspend();
        active.clear();
        pickupStart = -1;
        protectingGather = protectingBuild = mining = false;
    }
}
