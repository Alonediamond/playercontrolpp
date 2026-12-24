package com.alonediamond.playercontrolpp.gui;

import com.alonediamond.playercontrolpp.compat.DrawCtx;
import com.alonediamond.playercontrolpp.route.Route;
import com.alonediamond.playercontrolpp.route.RouteManager;
import com.alonediamond.playercontrolpp.route.RouteNode;

import fi.dy.masa.malilib.util.StringUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

public class RouteListGui extends ListEditorScreen {

    private static final int LEFT_W = 180;
    private static final int RIGHT_X = 200;
    private static final int WPT_ROW_H = 24;
    // 导航点输入框布局：只有 X 和 Z（Y 忽略）
    private static final int FIELD_X = RIGHT_X + 50;
    private static final int FIELD_W = 62;
    private static final int FIELD_GAP = 12;

    private Route selectedRoute;
    private int rightScroll;

    private EditBox nameField;
    private final List<WaypointFields> waypointFields = new ArrayList<>();
    private EditBox radiusField;
    private EditBox loopField;
    private EditBox layerIncField;
    private boolean dirty;
    private final List<ButtonArea> routeButtons = new ArrayList<>();

    public RouteListGui(Screen parent) {
        super(parent, Component.nullToEmpty("Route Flow System"), LEFT_W);
    }

    @Override
    public void onClose() {
        if (dirty) RouteManager.getInstance().saveRoutes();
        super.onClose();
    }

    @Override
    protected void init() {
        super.init();
        this.rightScroll = 0;
        this.waypointFields.clear();

        // 左侧面板：增删
        this.addRenderableWidget(Button.builder(
                Component.nullToEmpty(StringUtils.translate("playercontrolpp.gui.route.add")),
                btn -> {
                    Route route = RouteManager.getInstance().addRoute(
                            StringUtils.translate("playercontrolpp.gui.route.new_route"));
                    selectedRoute = route;
                    dirty = true;
                    rebuildWaypointFields();
                    refreshFieldValues();
                })
                .bounds(LEFT_X, TOP, 85, 20)
                .build());

        this.addRenderableWidget(Button.builder(
                Component.nullToEmpty(StringUtils.translate("playercontrolpp.gui.route.remove")),
                btn -> {
                    if (selectedRoute != null) {
                        RouteManager.getInstance().removeRoute(selectedRoute);
                        selectedRoute = null;
                        dirty = true;
                        rebuildWaypointFields();
                    }
                })
                .bounds(LEFT_X + 90, TOP, 85, 20)
                .build());

        this.addRenderableWidget(Button.builder(
                Component.nullToEmpty(StringUtils.translate("playercontrolpp.gui.route.back")),
                btn -> onClose())
                .bounds(this.width - 55, 10, 45, 20)
                .build());

        // Name field
        nameField = new EditBox(font, FIELD_X, TOP, 140, 18, Component.empty());
        nameField.setResponder(s -> {
            if (selectedRoute != null) {
                selectedRoute.setName(s);
                dirty = true;
            }
        });
        this.addWidget(nameField);

        // Settings fields
        radiusField = new EditBox(font, FIELD_X, 0, 55, 18, Component.empty());
        radiusField.setResponder(s -> {
            if (selectedRoute != null) try {
                selectedRoute.setArrivalRadius(Double.parseDouble(s)); dirty = true;
            } catch (NumberFormatException ignored) {}
        });
        this.addWidget(radiusField);

        loopField = new EditBox(font, 0, 0, 45, 18, Component.empty());
        loopField.setResponder(s -> {
            if (selectedRoute != null) try {
                selectedRoute.setLoopCount(Integer.parseInt(s)); dirty = true;
            } catch (NumberFormatException ignored) {}
        });
        this.addWidget(loopField);

        layerIncField = new EditBox(font, 0, 0, 40, 18, Component.empty());
        layerIncField.setResponder(s -> {
            if (selectedRoute != null) try {
                selectedRoute.setLayerIncrement(Integer.parseInt(s)); dirty = true;
            } catch (NumberFormatException ignored) {}
        });
        this.addWidget(layerIncField);

        rebuildWaypointFields();
        refreshFieldValues();
    }

    // --- Waypoint management ---

    private void rebuildWaypointFields() {
        routeButtons.clear();
        for (WaypointFields wf : waypointFields) {
            for (EditBox tf : wf.fields) this.removeWidget(tf);
        }
        waypointFields.clear();
        if (selectedRoute == null) return;
        for (int i = 0; i < selectedRoute.getNodeCount(); i++) addWaypointRow(i);
    }

    private void addWaypointRow(int index) {
        WaypointFields wf = new WaypointFields(index);
        waypointFields.add(index, wf);
        for (EditBox tf : wf.fields) this.addWidget(tf);
    }

    private void refreshFieldValues() {
        boolean hasSel = selectedRoute != null;
        boolean showLayer = hasSel && selectedRoute.isLayerControlEnabled();
        nameField.setEditable(hasSel);
        radiusField.setEditable(hasSel);
        loopField.setEditable(hasSel);
        layerIncField.setEditable(showLayer);

        if (hasSel) {
            nameField.setValue(selectedRoute.getName());
            radiusField.setValue(String.format("%.1f", selectedRoute.getArrivalRadius()));
            loopField.setValue(String.valueOf(selectedRoute.getLoopCount()));
            layerIncField.setValue(String.valueOf(selectedRoute.getLayerIncrement()));
        } else {
            nameField.setValue("");
            radiusField.setValue("");
            loopField.setValue("");
            layerIncField.setValue("");
        }

        for (WaypointFields wf : waypointFields) {
            RouteNode node = selectedRoute.getNode(wf.nodeIndex);
            wf.fields.get(0).setValue(String.format("%.1f", node.x));
            wf.fields.get(1).setValue(String.format("%.1f", node.z));
        }
    }

    private int getRightContentHeight() {
        if (selectedRoute == null) return 0;
        int n = selectedRoute.getNodeCount();
        return 26 + 18 + n * WPT_ROW_H + 22 + 46 + 24 + 14;
    }

    // --- Render ---

    @Override
    protected void renderContent(DrawCtx context, int mouseX, int mouseY, float delta) {
        context.centeredText(font,
                Component.nullToEmpty(StringUtils.translate("playercontrolpp.gui.route.title")),
                this.width / 2, 12, 0xFFFFFFFF);

        drawList(context, RouteManager.getInstance().getRoutes(), selectedRoute, Route::getName);

        // --- Right panel ---
        if (selectedRoute == null) {
            context.text(font,
                    Component.nullToEmpty(StringUtils.translate("playercontrolpp.gui.route.no_selection")),
                    RIGHT_X + 10, TOP + 10, 0xFF888888,true);
            return;
        }

        int rightH = this.height - TOP - 10;
        int contentH = getRightContentHeight();
        int maxRightScroll = Math.max(0, contentH - rightH);
        if (rightScroll > maxRightScroll) rightScroll = maxRightScroll;
        if (rightScroll < 0) rightScroll = 0;

        int ry = TOP - rightScroll;

        // Name
        context.text(font,
                Component.nullToEmpty(StringUtils.translate("playercontrolpp.gui.route.name") + ":"),
                RIGHT_X, ry + 4, 0xFFFFFFFF,true);
        nameField.setX(FIELD_X);
        nameField.setY(ry + 2);
        context.renderWidget(nameField, mouseX, mouseY, delta);
        ry += 26;

        routeButtons.clear();
        ry = renderWaypoints(context, mouseX, mouseY, delta, ry);
        renderSettings(context, mouseX, mouseY, delta, ry);
    }

    private int renderWaypoints(DrawCtx context, int mouseX, int mouseY, float delta, int ry) {
        context.text(font,
                Component.nullToEmpty("-- " + StringUtils.translate("playercontrolpp.gui.route.waypoints") + " --"),
                RIGHT_X + 10, ry + 2, 0xFFAAAAAA,true);
        ry += 18;

        // 导航点各行（只有 X + Z，没有 Y）
        List<RouteNode> nodes = selectedRoute.getNodes();
        int xFieldX = FIELD_X;
        int zFieldX = FIELD_X + FIELD_W + FIELD_GAP;

        for (int i = 0; i < nodes.size(); i++) {
            String label;
            if (i == 0) label = StringUtils.translate("playercontrolpp.gui.route.node_start");
            else if (i == nodes.size() - 1) label = StringUtils.translate("playercontrolpp.gui.route.node_end");
            else label = StringUtils.translate("playercontrolpp.gui.route.node_mid") + " " + i;

            context.text(font, Component.nullToEmpty(label),
                    RIGHT_X, ry + 4, 0xFFFFFFFF,true);

            // X field
            context.text(font, Component.nullToEmpty("X:"), xFieldX - 12, ry + 4, 0xFFCCCCCC,true);
            if (i < waypointFields.size()) {
                EditBox tf = waypointFields.get(i).fields.get(0);
                tf.setX(xFieldX);
                tf.setY(ry + 2);
                context.renderWidget(tf, mouseX, mouseY, delta);
            }

            // Z field
            context.text(font, Component.nullToEmpty("Z:"), zFieldX - 12, ry + 4, 0xFFCCCCCC,true);
            if (i < waypointFields.size()) {
                EditBox tf = waypointFields.get(i).fields.get(1);
                tf.setX(zFieldX);
                tf.setY(ry + 2);
                context.renderWidget(tf, mouseX, mouseY, delta);
            }

            int index = i;
            String setLabel = "[" + StringUtils.translate("playercontrolpp.gui.route.set_current") + "]";
            int setX = zFieldX + FIELD_W + 8;
            ButtonArea set = new ButtonArea(setX, ry, font.width(setLabel), WPT_ROW_H, () -> setWaypoint(index));
            routeButtons.add(set);
            context.text(font, Component.nullToEmpty(setLabel), setX, ry + 4,
                    set.contains(mouseX, mouseY) ? 0xFFFFFF55 : 0xFF55FFFF, true);

            if (i > 0 && i < nodes.size() - 1) {
                int deleteX = setX + set.width() + 8;
                ButtonArea delete = new ButtonArea(deleteX, ry, font.width("[X]"), WPT_ROW_H,
                        () -> removeWaypoint(index));
                routeButtons.add(delete);
                context.text(font, Component.nullToEmpty("[X]"), deleteX, ry + 4,
                        delete.contains(mouseX, mouseY) ? 0xFFFFFF55 : 0xFFFF5555, true);
            }
            ry += WPT_ROW_H;
        }

        // [+ 添加节点] 按钮
        String addLabel = "[+ " + StringUtils.translate("playercontrolpp.gui.route.add_node") + "]";
        int addX = zFieldX + FIELD_W + 10;
        ButtonArea add = new ButtonArea(addX, ry, font.width(addLabel), 16, this::addWaypointAtEnd);
        routeButtons.add(add);
        context.text(font, Component.nullToEmpty(addLabel), addX, ry + 2,
                add.contains(mouseX, mouseY) ? 0xFFFFFF55 : 0xFF55FF55, true);
        return ry + 22;
    }

    private void renderSettings(DrawCtx context, int mouseX, int mouseY, float delta, int ry) {
        // 设置第 1 行：到达半径 + 循环次数
        context.text(font,
                Component.nullToEmpty(StringUtils.translate("playercontrolpp.gui.route.arrival_radius") + ":"),
                RIGHT_X, ry + 4, 0xFFFFFFFF,true);
        radiusField.setX(FIELD_X);
        radiusField.setY(ry + 2);
        context.renderWidget(radiusField, mouseX, mouseY, delta);

        int lcLabelX = FIELD_X + 70;
        context.text(font,
                Component.nullToEmpty(StringUtils.translate("playercontrolpp.gui.route.loop_count") + ":"),
                lcLabelX, ry + 4, 0xFFFFFFFF,true);
        loopField.setX(lcLabelX + 48);
        loopField.setY(ry + 2);
        context.renderWidget(loopField, mouseX, mouseY, delta);
        ry += 24;

        // 设置第 2 行：图层增量（仅在图层控制开启时显示）
        if (selectedRoute.isLayerControlEnabled()) {
            context.text(font,
                    Component.nullToEmpty(StringUtils.translate("playercontrolpp.gui.route.layer_increment") + ":"),
                    RIGHT_X, ry + 4, 0xFFFFFFFF,true);
            layerIncField.setX(FIELD_X);
            layerIncField.setY(ry + 2);
            context.renderWidget(layerIncField, mouseX, mouseY, delta);
            ry += 24;
        }

        int sprintWidth = drawToggle(context, "sprint", RIGHT_X, ry, selectedRoute.isSprintEnabled(),
                this::toggleSprint);
        drawToggle(context, "layerctrl", RIGHT_X + sprintWidth + 20, ry, selectedRoute.isLayerControlEnabled(),
                this::toggleLayerControl);
        ry += 24;

        if (!selectedRoute.getDimensionId().isEmpty()) {
            context.text(font,
                    Component.nullToEmpty("Dim: " + selectedRoute.getDimensionId()),
                    RIGHT_X, ry + 2, 0xFF888888,true);
        }
    }

    private int drawToggle(DrawCtx context, String name, int x, int y, boolean enabled, Runnable toggle) {
        String state = StringUtils.translate(enabled ? "playercontrolpp.gui.route.on" : "playercontrolpp.gui.route.off");
        String label = "[" + StringUtils.translate("playercontrolpp.gui.route." + name) + ": " + state + "]";
        int width = font.width(label);
        context.text(font, Component.nullToEmpty(label), x, y + 4, enabled ? 0xFF55FF55 : 0xFF888888, true);
        routeButtons.add(new ButtonArea(x, y, width, WPT_ROW_H, toggle));
        return width;
    }

    @Override
    protected boolean handleClick(double mouseX, double mouseY) {
        List<Route> routes = RouteManager.getInstance().getRoutes();
        int index = listIndexAt(mouseX, mouseY, routes.size());
        if (index >= 0) {
            selectedRoute = routes.get(index);
            rebuildWaypointFields();
            refreshFieldValues();
            return true;
        }

        if (selectedRoute == null) return false;
        for (ButtonArea button : routeButtons) {
            if (button.contains(mouseX, mouseY)) {
                button.onClick().run();
                return true;
            }
        }
        return false;
    }

    private void toggleSprint() {
        selectedRoute.setSprintEnabled(!selectedRoute.isSprintEnabled());
        dirty = true;
    }

    private void toggleLayerControl() {
        selectedRoute.setLayerControlEnabled(!selectedRoute.isLayerControlEnabled());
        dirty = true;
        refreshFieldValues();
    }

    private void setWaypoint(int index) {
        Minecraft client = Minecraft.getInstance();
        LocalPlayer player = client.player;
        if (player == null || client.level == null) return;
        RouteNode node = selectedRoute.getNode(index);
        node.x = player.getX();
        node.y = player.getY();
        node.z = player.getZ();
        selectedRoute.setDimension(client.level.dimension());
        dirty = true;
        refreshFieldValues();
    }

    /** 在终点前插入一个导航点，位置取最后一段的中点。 */
    private void addWaypointAtEnd() {
        if (selectedRoute == null) return;
        List<RouteNode> nodes = selectedRoute.getNodes();
        int insertIdx = nodes.size() - 1;
        RouteNode newNode = new RouteNode();
        if (insertIdx > 0) {
            RouteNode cur = nodes.get(insertIdx - 1);
            RouteNode next = nodes.get(insertIdx);
            newNode.x = (cur.x + next.x) / 2.0;
            newNode.y = (cur.y + next.y) / 2.0;
            newNode.z = (cur.z + next.z) / 2.0;
        }
        if (!selectedRoute.insertNode(insertIdx, newNode)) return;
        dirty = true;
        rebuildWaypointFields();
        refreshFieldValues();
    }

    /** 删除一个中间导航点。起点和终点不可删。 */
    private void removeWaypoint(int index) {
        if (selectedRoute == null) return;
        if (index <= 0 || index >= selectedRoute.getNodeCount() - 1) return;
        if (!selectedRoute.removeNode(index)) return;
        dirty = true;
        rebuildWaypointFields();
        refreshFieldValues();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double hAmount, double vAmount) {
        if (mouseX >= RIGHT_X) {
            int maxScroll = Math.max(0, getRightContentHeight() - (this.height - TOP - 10));
            rightScroll = Math.max(0, Math.min(rightScroll - (int) vAmount * 20, maxScroll));
        } else {
            scrollList(vAmount, RouteManager.getInstance().getRoutes().size());
        }
        return true;
    }

    // --- Keyboard ---

    @Override
    protected EditBox focusedField() {
        if (nameField.isFocused()) return nameField;
        if (radiusField.isFocused()) return radiusField;
        if (loopField.isFocused()) return loopField;
        if (layerIncField.isFocused()) return layerIncField;
        for (WaypointFields wf : waypointFields) {
            for (EditBox tf : wf.fields) {
                if (tf.isFocused()) return tf;
            }
        }
        return null;
    }

    // --- Helpers ---

    private record ButtonArea(int x, int y, int width, int height, Runnable onClick) {
        boolean contains(double mouseX, double mouseY) {
            return mouseX >= x && mouseX <= x + width && mouseY >= y && mouseY <= y + height;
        }
    }

    private class WaypointFields {
        int nodeIndex;
        List<EditBox> fields = new ArrayList<>(2);

        WaypointFields(int nodeIndex) {
            this.nodeIndex = nodeIndex;
            int xFieldX = FIELD_X;
            int zFieldX = FIELD_X + FIELD_W + FIELD_GAP;

            // X field
            EditBox xf = new EditBox(font, xFieldX, 0, FIELD_W, 18, Component.empty());
            final int idx = nodeIndex;
            xf.setResponder(s -> {
                if (selectedRoute != null && idx < selectedRoute.getNodeCount()) {
                    try {
                        selectedRoute.getNode(idx).x = Double.parseDouble(s);
                        dirty = true;
                    }
                    catch (NumberFormatException ignored) {}
                }
            });
            fields.add(xf);

            // Z field
            EditBox zf = new EditBox(font, zFieldX, 0, FIELD_W, 18, Component.empty());
            zf.setResponder(s -> {
                if (selectedRoute != null && idx < selectedRoute.getNodeCount()) {
                    try {
                        selectedRoute.getNode(idx).z = Double.parseDouble(s);
                        dirty = true;
                    }
                    catch (NumberFormatException ignored) {}
                }
            });
            fields.add(zf);
        }
    }
}
