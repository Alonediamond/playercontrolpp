package com.alonediamond.playercontrolpp.route;

import com.alonediamond.playercontrolpp.feature.ClientFeature;
import com.alonediamond.playercontrolpp.integration.LitematicaIntegration;
import com.alonediamond.playercontrolpp.util.MessageUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/** 切换路径时先停掉上一条。前进和疾跑请求始终由当前唯一的执行器决定。 */
public final class RouteFlowRuntime implements ClientFeature {
    private static final RouteFlowRuntime INSTANCE = new RouteFlowRuntime();
    private RouteExecutor current;

    private RouteFlowRuntime() {}

    public static RouteFlowRuntime getInstance() { return INSTANCE; }

    @Override
    public boolean isActive() {
        return current != null && current.isActive();
    }

    public boolean isSprintRequested() {
        return isActive() && current.getRoute().isSprintEnabled();
    }

    public boolean startRoute(Route route) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.level == null) return false;
        if (route.getDimensionId().isEmpty()) {
            route.setDimension(client.level.dimension());
        }

        stopAllRoutes();
        RouteExecutor next = new RouteExecutor(route);
        next.start();
        if (!next.isActive()) return false;
        current = next;
        MessageUtil.sendActionBar(client, "playercontrolpp.message.route.started");
        return true;
    }

    public void toggleRoute(Route route) {
        if (isCurrent(route)) stopRoute(route);
        else startRoute(route);
    }

    private boolean isCurrent(Route route) {
        return current != null && current.getRoute().getId().equals(route.getId());
    }

    public void stopRoute(Route route) {
        if (!isCurrent(route)) return;
        stopAllRoutes();
        Minecraft client = Minecraft.getInstance();
        if (client.player != null) {
            MessageUtil.sendActionBar(client, "playercontrolpp.message.route.stopped");
        }
    }

    public void stopAllRoutes() {
        if (current == null) return;
        current.stop();
        current = null;
    }

    @Override
    public void onClientTick(Minecraft client) {
        if (current == null) return;
        LocalPlayer player = client.player;
        if (player == null || player.isDeadOrDying()) {
            stopAllRoutes();
            return;
        }

        current.tick(client);
        // 执行器只在需要继续下一趟时请求换层，每次请求只消费一次。
        Route route = current.getRoute();
        if (route.isLayerControlEnabled() && current.consumeLayerIncrementPending()) {
            LitematicaIntegration.getInstance().incrementLayer(route.getLayerIncrement());
        }
        switch (current.getState()) {
            case COMPLETED -> finish(client, "playercontrolpp.message.route.completed");
            case FAILED -> finish(client, "playercontrolpp.message.route.failed");
            case IDLE -> stopAllRoutes();
            case MOVING, STUCK_JUMP -> jumpIfRequested(player);
        }
    }

    private void finish(Minecraft client, String message) {
        MessageUtil.sendActionBar(client, message);
        stopAllRoutes();
    }

    private void jumpIfRequested(LocalPlayer player) {
        if (current.needsJump()) {
            player.jumpFromGround();
            current.clearJump();
        }
    }

    @Override
    public void onWorldChange() {
        stopAllRoutes();
    }
}
