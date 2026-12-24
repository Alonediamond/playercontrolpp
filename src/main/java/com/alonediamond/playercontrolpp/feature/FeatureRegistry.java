package com.alonediamond.playercontrolpp.feature;

import com.alonediamond.playercontrolpp.util.MessageUtil;
import com.alonediamond.playercontrolpp.util.ModLog;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.List;

/**
 * 按 tick 顺序排列的 {@link ClientFeature} 列表。
 *
 * <p>注册顺序就是 tick 顺序和世界切换的通知顺序，有意义——顺序与原因见 {@code InitHandler}。
 *
 * <p>某个功能抛异常只记日志并跳过，不让它掀掉整个 tick 回调（那会让它后面的功能全部静默失效）。
 */
public final class FeatureRegistry {

    private static final List<ClientFeature> FEATURES = new ArrayList<>();
    private static final List<ClientFeature> CONTAINER_TASKS = new ArrayList<>();

    private FeatureRegistry() {}

    public static void register(ClientFeature feature) {
        FEATURES.add(feature);
    }

    /** 只给需要独占容器的任务登记互斥关系，tick 仍按原注册顺序执行一次。 */
    public static void registerContainerTask(ClientFeature feature) {
        register(feature);
        CONTAINER_TASKS.add(feature);
    }

    /** 各入口先处理自身的停止操作，启动前再检查其他任务，无需维护额外的占用标志。 */
    public static boolean containerTaskActive() {
        return anyActive(CONTAINER_TASKS);
    }

    public static void tickAll(Minecraft mc) {
        boolean playerDied = mc.player != null && mc.player.isDeadOrDying();
        boolean stopped = false;
        for (ClientFeature feature : FEATURES) {
            try {
                boolean wasActive = playerDied && feature.isActive();
                feature.onClientTick(mc);
                stopped |= wasActive && !feature.isActive();
            } catch (Exception e) {
                ModLog.error("功能 {} 在客户端 tick 中抛出异常",
                        feature.getClass().getName(), e);
            }
        }
        if (stopped) MessageUtil.sendStopped(mc, "playercontrolpp.message.stop_reason.player_died");
    }

    public static void notifyWorldChange() {
        boolean stopped = false;
        for (ClientFeature feature : FEATURES) {
            try {
                boolean wasActive = feature.isActive();
                feature.onWorldChange();
                stopped |= wasActive && !feature.isActive();
            } catch (Exception e) {
                ModLog.error("功能 {} 在世界切换中抛出异常",
                        feature.getClass().getName(), e);
            }
        }
        if (stopped) {
            MessageUtil.sendStopped(Minecraft.getInstance(), "playercontrolpp.message.stop_reason.world_change");
        }
    }

    /** @return 是否有任一已注册功能自报正在运行。 */
    public static boolean anyActive() {
        return anyActive(FEATURES);
    }

    private static boolean anyActive(List<ClientFeature> features) {
        for (ClientFeature feature : features) {
            if (feature.isActive()) return true;
        }
        return false;
    }
}
