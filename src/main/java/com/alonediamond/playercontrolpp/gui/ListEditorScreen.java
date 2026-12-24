package com.alonediamond.playercontrolpp.gui;

//#if MC < 12110
//$$ import com.mojang.blaze3d.platform.InputConstants;
//#endif

//#if MC >= 12110
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
//#endif

import com.alonediamond.playercontrolpp.compat.DrawCtx;
import com.alonediamond.playercontrolpp.compat.ScreenCompat;
import net.minecraft.client.Minecraft;
//#if MC >= 260000
import net.minecraft.client.gui.GuiGraphicsExtractor;
//#else
//$$ import net.minecraft.client.gui.GuiGraphics;
//#endif
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.function.Function;

/** 路径与录制编辑页共用左栏和跨版本输入。右侧编辑与保存由各自页面负责。 */
abstract class ListEditorScreen extends Screen {
    protected static final int TOP = 40;
    protected static final int LEFT_X = 10;
    private static final int LIST_TOP = TOP + 30;
    private static final int ROW_HEIGHT = 20;

    private final Screen parent;
    private final int listWidth;
    private int firstRow;

    protected ListEditorScreen(Screen parent, Component title, int listWidth) {
        super(title);
        this.parent = parent;
        this.listWidth = listWidth;
    }

    @Override
    public void onClose() {
        if (parent != null) ScreenCompat.setScreen(Minecraft.getInstance(), parent);
        else super.onClose();
    }

    @Override
    protected void init() {
        super.init();
        firstRow = 0;
    }

    private int visibleRows() {
        return (height - LIST_TOP - 10) / ROW_HEIGHT;
    }

    protected final void scrollList(double amount, int size) {
        int maxScroll = Math.max(0, size - visibleRows());
        firstRow = Math.max(0, Math.min(firstRow - (int) amount, maxScroll));
    }

    protected final int listIndexAt(double mouseX, double mouseY, int size) {
        if (mouseX < LEFT_X || mouseX > LEFT_X + listWidth) return -1;
        int end = Math.min(size, firstRow + visibleRows());
        for (int i = firstRow; i < end; i++) {
            int y = LIST_TOP + (i - firstRow) * ROW_HEIGHT;
            if (mouseY >= y && mouseY <= y + ROW_HEIGHT) return i;
        }
        return -1;
    }

    protected final <T> void drawList(DrawCtx context, List<T> rows, T selected, Function<T, String> name) {
        int visible = visibleRows();
        context.fill(LEFT_X, LIST_TOP, LEFT_X + listWidth, LIST_TOP + visible * ROW_HEIGHT, 0x20FFFFFF);
        int end = Math.min(rows.size(), firstRow + visible);
        for (int i = firstRow; i < end; i++) {
            int y = LIST_TOP + (i - firstRow) * ROW_HEIGHT;
            T row = rows.get(i);
            int background = row == selected ? 0x40FFFFFF : 0;
            int color = row == selected ? 0xFF55FF55 : 0xFFCCCCCC;
            context.fill(LEFT_X + 1, y, LEFT_X + listWidth - 1, y + ROW_HEIGHT - 1, background);
            context.text(font, Component.nullToEmpty(name.apply(row)), LEFT_X + 4, y + 5, color, true);
        }
    }

    protected abstract void renderContent(DrawCtx context, int mouseX, int mouseY, float delta);
    protected abstract boolean handleClick(double mouseX, double mouseY);
    protected abstract EditBox focusedField();

    //#if MC >= 260000
    @Override
    public void extractBackground(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        renderDimBackground(new DrawCtx(context));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        super.extractRenderState(context, mouseX, mouseY, delta);
        renderContent(new DrawCtx(context), mouseX, mouseY, delta);
    }
    //#else
    //$$ @Override
    //$$ public void renderBackground(GuiGraphics context, int mouseX, int mouseY, float delta) {
    //$$     renderDimBackground(new DrawCtx(context));
    //$$ }
    //$$
    //$$ @Override
    //$$ public void render(GuiGraphics context, int mouseX, int mouseY, float delta) {
    //$$     super.render(context, mouseX, mouseY, delta);
    //$$     renderContent(new DrawCtx(context), mouseX, mouseY, delta);
    //$$ }
    //#endif

    // 避免在同一帧第二次请求原版模糊背景，1.21.10 和 1.21.11 会在这里崩溃。
    private void renderDimBackground(DrawCtx context) {
        context.fill(0, 0, width, height, 0x80000000);
    }

    //#if MC >= 12110
    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean isDragging) {
        if (handleClick(click.x(), click.y())) return true;
        return super.mouseClicked(click, isDragging);
    }
    //#else
    //$$ @Override
    //$$ public boolean mouseClicked(double mouseX, double mouseY, int button) {
    //$$     if (handleClick(mouseX, mouseY)) return true;
    //$$     return super.mouseClicked(mouseX, mouseY, button);
    //$$ }
    //#endif

    //#if MC >= 12110
    @Override
    public boolean charTyped(CharacterEvent input) {
        EditBox focused = focusedField();
        return focused != null ? focused.charTyped(input) : super.charTyped(input);
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        EditBox focused = focusedField();
        if (input.isEscape() && focused == null) {
            onClose();
            return true;
        }
        return focused != null ? focused.keyPressed(input) : super.keyPressed(input);
    }
    //#else
    //$$ @Override
    //$$ public boolean charTyped(char chr, int modifiers) {
    //$$     EditBox focused = focusedField();
    //$$     return focused != null ? focused.charTyped(chr, modifiers) : super.charTyped(chr, modifiers);
    //$$ }
    //$$
    //$$ @Override
    //$$ public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
    //$$     EditBox focused = focusedField();
    //$$     if (keyCode == InputConstants.KEY_ESCAPE && focused == null) {
    //$$         onClose();
    //$$         return true;
    //$$     }
    //$$     return focused != null
    //$$             ? focused.keyPressed(keyCode, scanCode, modifiers)
    //$$             : super.keyPressed(keyCode, scanCode, modifiers);
    //$$ }
    //#endif
}
