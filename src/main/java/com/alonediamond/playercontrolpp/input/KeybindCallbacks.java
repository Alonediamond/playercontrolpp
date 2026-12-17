package com.alonediamond.playercontrolpp.input;

import com.alonediamond.playercontrolpp.compat.ScreenCompat;
import com.alonediamond.playercontrolpp.config.Configs.Hotkeys;
import com.alonediamond.playercontrolpp.feature.AutoCacheNearbyContainersFeature;
import com.alonediamond.playercontrolpp.feature.AutoForwardFeature;
import com.alonediamond.playercontrolpp.feature.AutoWaterFillFeature;
import com.alonediamond.playercontrolpp.feature.QuickTurnFeature;
import com.alonediamond.playercontrolpp.feature.SchematicSelectionContainerCacheFeature;
import com.alonediamond.playercontrolpp.feature.automaterial.AutoMaterialGatherer;
import com.alonediamond.playercontrolpp.feature.automaterial.container.BlacklistSelection;
import com.alonediamond.playercontrolpp.feature.automaterial.container.GatherMarks;
import com.alonediamond.playercontrolpp.feature.automaterial.crafting.CraftStationManager;
import com.alonediamond.playercontrolpp.feature.automaterial.restock.AutoRestockFeature;
import com.alonediamond.playercontrolpp.gui.PlayerControlppConfigGui;
import com.alonediamond.playercontrolpp.record.InputRecorder;
import com.alonediamond.playercontrolpp.record.RecordingFile;
import com.alonediamond.playercontrolpp.record.RecordingManager;
import fi.dy.masa.malilib.hotkeys.IHotkeyCallback;
import fi.dy.masa.malilib.hotkeys.KeyAction;
import fi.dy.masa.malilib.util.StringUtils;
import net.minecraft.client.Minecraft;

import java.util.function.Consumer;

public final class KeybindCallbacks {
    private KeybindCallbacks() {}

    public static void register() {
        Hotkeys.OPEN_CONFIG_GUI.getKeybind().setCallback(
                inGame(mc -> ScreenCompat.setScreen(mc, new PlayerControlppConfigGui(null))));
        Hotkeys.AUTO_FORWARD.getKeybind().setCallback(inGame(AutoForwardFeature::toggle));
        Hotkeys.QUICK_TURN.getKeybind().setCallback(inGame(QuickTurnFeature::execute));
        Hotkeys.RECORDING_TOGGLE.getKeybind().setCallback((action, key) -> toggleRecording(action));
        Hotkeys.BARITONE_AUTO_GATHER.getKeybind().setCallback(inGame(mc -> AutoMaterialGatherer.getInstance().toggle()));
        Hotkeys.AUTO_CACHE_NEARBY_CONTAINERS.getKeybind().setCallback(inGame(AutoCacheNearbyContainersFeature::toggle));
        Hotkeys.CACHE_SCHEMATIC_SELECTION_CONTAINERS.getKeybind().setCallback(
                inGame(SchematicSelectionContainerCacheFeature::startOrCancel));
        Hotkeys.WATER_FILL_TOGGLE.getKeybind().setCallback(inGame(AutoWaterFillFeature::toggle));
        Hotkeys.ONE_CLICK_BUILD_RESTOCK.getKeybind().setCallback(onPress(AutoRestockFeature::onOneClickBuild));
        registerMarkKeys();
    }

    private static void registerMarkKeys() {
        Hotkeys.MARK_CONTAINER.getKeybind().setCallback(onPress(AutoRestockFeature::onMarkContainer));
        Hotkeys.MARK_CRAFTING_TABLE.getKeybind().setCallback(markStation(CraftStationManager.Kind.CRAFTING_TABLE));
        Hotkeys.MARK_STONECUTTER.getKeybind().setCallback(markStation(CraftStationManager.Kind.STONECUTTER));
        Hotkeys.MARK_BLACKLIST.getKeybind().setCallback(mark(GatherMarks.BLACKLIST));
        Hotkeys.MARK_BOX_SUPPLY.getKeybind().setCallback(mark(GatherMarks.BOX_SUPPLY));
        Hotkeys.MARK_DELIVERY.getKeybind().setCallback(mark(GatherMarks.DELIVERY));
        Hotkeys.BLACKLIST_SELECTION.getKeybind().setCallback(
                onPress(() -> BlacklistSelection.INSTANCE.start(Minecraft.getInstance())));
    }

    private static IHotkeyCallback mark(GatherMarks group) {
        return onPress(() -> group.mark(Minecraft.getInstance()));
    }

    private static IHotkeyCallback markStation(CraftStationManager.Kind kind) {
        return onPress(() -> CraftStationManager.getInstance().mark(kind));
    }

    private static IHotkeyCallback onPress(Runnable handler) {
        return (action, key) -> {
            if (action != KeyAction.PRESS) return false;
            handler.run();
            return true;
        };
    }

    private static IHotkeyCallback inGame(Consumer<Minecraft> handler) {
        return (action, key) -> {
            if (action != KeyAction.PRESS) return false;
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null) return false;
            handler.accept(mc);
            return true;
        };
    }

    private static boolean toggleRecording(KeyAction action) {
        if (action != KeyAction.PRESS) return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return false;
        RecordingManager manager = RecordingManager.getInstance();
        InputRecorder recorder = manager.getRecorder();
        if (recorder.isRecording()) {
            RecordingFile recording = recorder.stopRecording();
            manager.addRecording(recording);
            return true;
        }
        // 回放或加载中的录制请求由录制器拒绝，此时保留当前界面。
        if (!recorder.startRecording(StringUtils.translate("playercontrolpp.gui.recording.new_recording"))) return false;
        ScreenCompat.setScreen(mc, null);
        return true;
    }
}
