package com.alonediamond.playercontrolpp.gui;

import com.alonediamond.playercontrolpp.compat.DrawCtx;
import com.alonediamond.playercontrolpp.compat.ScreenCompat;
import com.alonediamond.playercontrolpp.record.InputRecorder;
import com.alonediamond.playercontrolpp.record.RecordingFile;
import com.alonediamond.playercontrolpp.record.RecordingManager;

import fi.dy.masa.malilib.util.StringUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;

public class RecordingListGui extends ListEditorScreen {

    private static final int LEFT_W = 200;
    private static final int RIGHT_X = 220;
    private static final int LABEL_W = 58;
    private static final int FIELD_X = RIGHT_X + LABEL_W + 4;
    private static final int ROW_H = 24;

    private RecordingFile selectedRecording;

    private EditBox nameField;
    private EditBox playCountField;
    private Button playButton;
    private Button loopButton;
    private Button stopButton;
    private boolean loopMode;
    private boolean dirty;

    public RecordingListGui(Screen parent) {
        super(parent, Component.nullToEmpty("Recording & Playback"), LEFT_W);
    }

    @Override
    public void onClose() {
        if (dirty) RecordingManager.getInstance().saveRecordings();
        super.onClose();
    }

    @Override
    protected void init() {
        super.init();

        // 开始/停止录制
        this.addRenderableWidget(Button.builder(
                Component.nullToEmpty(StringUtils.translate("playercontrolpp.gui.recording.start_recording")),
                btn -> {
                    InputRecorder rec = RecordingManager.getInstance().getRecorder();
                    if (rec.isRecording()) {
                        RecordingFile rf = rec.stopRecording();
                        RecordingManager.getInstance().addRecording(rf);
                        selectedRecording = rf;
                        dirty = true;
                        refreshFields();
                    } else {
                        if (!rec.startRecording(
                                StringUtils.translate("playercontrolpp.gui.recording.new_recording"))) {
                            return;
                        }
                        ScreenCompat.setScreen(Minecraft.getInstance(), null); // 退出所有界面
                    }
                })
                .bounds(LEFT_X, TOP, 90, 20)
                .build());

        // Delete
        this.addRenderableWidget(Button.builder(
                Component.nullToEmpty(StringUtils.translate("playercontrolpp.gui.route.remove")),
                btn -> {
                    if (selectedRecording != null) {
                        RecordingManager.getInstance().removeRecording(selectedRecording);
                        selectedRecording = null;
                        dirty = true;
                        refreshFields();
                    }
                })
                .bounds(LEFT_X + 100, TOP, 90, 20)
                .build());

        // Back
        this.addRenderableWidget(Button.builder(
                Component.nullToEmpty(StringUtils.translate("playercontrolpp.gui.route.back")),
                btn -> onClose())
                .bounds(this.width - 55, 10, 45, 20)
                .build());

        playButton = this.addRenderableWidget(Button.builder(
                Component.nullToEmpty(StringUtils.translate("playercontrolpp.gui.recording.play")),
                btn -> playSelection())
                .bounds(0, 0, 45, 20)
                .build());
        playButton.visible = false;

        // 循环模式开关 —— 未选中录制时隐藏
        loopButton = Button.builder(loopLabel(), btn -> {
            loopMode = !loopMode;
            if (selectedRecording != null) {
                selectedRecording.setLoop(loopMode);
                dirty = true;
            }
            btn.setMessage(loopLabel());
        }).bounds(0, 0, 60, 20).build();
        loopButton.visible = false;
        this.addRenderableWidget(loopButton);

        stopButton = this.addRenderableWidget(Button.builder(
                Component.nullToEmpty(StringUtils.translate("playercontrolpp.gui.recording.stop")),
                btn -> RecordingManager.getInstance().getPlayer().stop())
                .bounds(0, 0, 45, 20)
                .build());
        stopButton.visible = false;

        nameField = new EditBox(font, FIELD_X, 0, 130, 18, Component.empty());
        nameField.setResponder(s -> {
            if (selectedRecording != null) {
                selectedRecording.setName(s);
                dirty = true;
            }
        });
        this.addWidget(nameField);

        playCountField = new EditBox(font, FIELD_X, 0, 50, 18, Component.empty());
        this.addWidget(playCountField);

        refreshFields();
    }

    private void playSelection() {
        if (selectedRecording == null) return;
        if (RecordingManager.getInstance().getPlayer().start(selectedRecording, playCount())) {
            ScreenCompat.setScreen(Minecraft.getInstance(), null);
        }
    }

    private int playCount() {
        if (loopMode) return 0; // 0 表示一直播放到手动停止。
        try {
            return Integer.parseInt(playCountField.getValue());
        } catch (NumberFormatException ignored) {
            return 1;
        }
    }

    private void refreshFields() {
        boolean hasSel = selectedRecording != null;
        loopMode = hasSel && selectedRecording.isLoop();
        loopButton.setMessage(loopLabel());
        nameField.setEditable(hasSel);
        playCountField.setEditable(hasSel && !loopMode);

        if (hasSel) {
            nameField.setValue(selectedRecording.getName());
            playCountField.setValue("1");
        } else {
            nameField.setValue("");
            playCountField.setValue("");
        }
    }

    /** 循环开关的显示文本。 */
    private Component loopLabel() {
        String key = loopMode
                ? "playercontrolpp.gui.recording.loop_on"
                : "playercontrolpp.gui.recording.loop_off";
        return Component.nullToEmpty(StringUtils.translate(key));
    }

    @Override
    protected void renderContent(DrawCtx context, int mouseX, int mouseY, float delta) {
        // Title
        context.text(font,
                Component.nullToEmpty(StringUtils.translate("playercontrolpp.gui.recording.title")),
                this.width / 2, 12, 0xFFFFFFFF,true);

        drawList(context, RecordingManager.getInstance().getRecordings(), selectedRecording, RecordingFile::getName);

        // ---- 右侧面板 ----
        // 状态行
        InputRecorder recorder = RecordingManager.getInstance().getRecorder();
        String status;
        int statusColor = 0xFF55FFFF;
        if (recorder.isRecording()) {
            status = StringUtils.translate("playercontrolpp.gui.recording.recording");
        } else if (RecordingManager.getInstance().getPlayer().isBusy()) {
            status = StringUtils.translate("playercontrolpp.gui.recording.playing");
        } else {
            status = StringUtils.translate("playercontrolpp.gui.recording.idle");
            statusColor = 0xFF888888;
        }
        context.text(font, Component.nullToEmpty(status), RIGHT_X + 4, TOP + 4, statusColor,true);

        if (selectedRecording == null) {
            playButton.visible = false;
            stopButton.visible = false;
            loopButton.visible = false;
            return;
        }

        // 选中了录制则显示 播放/停止
        int ry = TOP + 30;

        // 名称标签 + 输入框
        context.text(font,
                Component.nullToEmpty(StringUtils.translate("playercontrolpp.gui.route.name") + ":"),
                RIGHT_X, ry + 4, 0xFFFFFFFF,true);
        nameField.setX(FIELD_X);
        nameField.setY(ry + 2);
        context.renderWidget(nameField, mouseX, mouseY, delta);
        ry += ROW_H;

        // Duration info
        int durationSecs = selectedRecording.getDurationTicks() / 20;
        String info = StringUtils.translate("playercontrolpp.gui.recording.frames") + ": " +
                durationSecs + "s  (" + selectedRecording.getDurationTicks() + " ticks)";
        context.text(font, Component.nullToEmpty(info), RIGHT_X + 4, ry + 4, 0xFFCCCCCC,true);
        ry += ROW_H;

        // 播放次数标签 + 输入框（循环模式下输入框禁用）
        context.text(font,
                Component.nullToEmpty(StringUtils.translate("playercontrolpp.gui.recording.play_count") + ":"),
                RIGHT_X, ry + 4, 0xFFFFFFFF,true);
        playCountField.setX(FIELD_X);
        playCountField.setY(ry + 2);
        playCountField.setEditable(!loopMode);
        context.renderWidget(playCountField, mouseX, mouseY, delta);
        // 循环开关紧跟在次数输入框右侧
        loopButton.setX(FIELD_X + 56);
        loopButton.setY(ry + 1);
        loopButton.visible = true;
        loopButton.setMessage(loopLabel());
        ry += ROW_H + 4;

        playButton.setX(FIELD_X);
        playButton.setY(ry);
        playButton.visible = true;
        stopButton.setX(FIELD_X + 55);
        stopButton.setY(ry);
        stopButton.visible = true;
        ry += ROW_H;

        // Dimension
        if (!selectedRecording.getDimension().isEmpty()) {
            context.text(font,
                    Component.nullToEmpty("Dim: " + selectedRecording.getDimension()),
                    RIGHT_X + 4, ry + 2, 0xFF888888,true);
        }
    }

    @Override
    protected boolean handleClick(double mouseX, double mouseY) {
        List<RecordingFile> recordings = RecordingManager.getInstance().getRecordings();
        int index = listIndexAt(mouseX, mouseY, recordings.size());
        if (index < 0) return false;
        selectedRecording = recordings.get(index);
        refreshFields();
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double hAmount, double vAmount) {
        scrollList(vAmount, RecordingManager.getInstance().getRecordings().size());
        return true;
    }

    @Override
    protected EditBox focusedField() {
        if (nameField.isFocused()) return nameField;
        if (playCountField.isFocused()) return playCountField;
        return null;
    }
}
