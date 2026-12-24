package com.alonediamond.playercontrolpp.config;

import com.alonediamond.playercontrolpp.Playercontrolpp;
import com.alonediamond.playercontrolpp.event.ClientEventHandler;
import com.alonediamond.playercontrolpp.feature.AutoCacheNearbyContainersFeature;
import com.alonediamond.playercontrolpp.feature.AutoForwardFeature;
import com.alonediamond.playercontrolpp.feature.AutoWaterFillFeature;
import com.alonediamond.playercontrolpp.feature.ContainerHighlightFeature;
import com.alonediamond.playercontrolpp.feature.FeatureRegistry;
import com.alonediamond.playercontrolpp.feature.SchematicSelectionContainerCacheFeature;
import com.alonediamond.playercontrolpp.feature.automaterial.AutoMaterialGatherer;
import com.alonediamond.playercontrolpp.feature.automaterial.MarkDirectory;
import com.alonediamond.playercontrolpp.feature.automaterial.container.BlacklistSelection;
import com.alonediamond.playercontrolpp.feature.automaterial.mining.MiningSurveyFeature;
import com.alonediamond.playercontrolpp.feature.automaterial.restock.AutoRestockFeature;
import com.alonediamond.playercontrolpp.gui.PlayerControlppConfigGui;
import com.alonediamond.playercontrolpp.input.KeybindCallbacks;
import com.alonediamond.playercontrolpp.input.KeybindProvider;
import com.alonediamond.playercontrolpp.integration.BaritoneIntegration;
import com.alonediamond.playercontrolpp.integration.ChestTrackerIntegration;
import com.alonediamond.playercontrolpp.integration.LitematListIntegration;
import com.alonediamond.playercontrolpp.integration.LitematicaIntegration;
import com.alonediamond.playercontrolpp.integration.QuickShulkerIntegration;
import com.alonediamond.playercontrolpp.mixin.PlayercontrolppMixinPlugin;
import com.alonediamond.playercontrolpp.record.RecordingManager;
import com.alonediamond.playercontrolpp.route.RouteFlowRuntime;
import com.alonediamond.playercontrolpp.route.RouteManager;
import com.alonediamond.playercontrolpp.util.ModLog;

import fi.dy.masa.malilib.config.ConfigManager;
import fi.dy.masa.malilib.event.InitializationHandler;
import fi.dy.masa.malilib.event.InputEventHandler;
import fi.dy.masa.malilib.gui.config.registry.ConfigScreenRegistry;
import fi.dy.masa.malilib.interfaces.IInitializationHandler;
import fi.dy.masa.malilib.registry.Registry;
import fi.dy.masa.malilib.util.data.ModInfo;

public final class InitHandler implements IInitializationHandler {

    private static final InitHandler INSTANCE = new InitHandler();

    private InitHandler() {}

    public static void register() {
        InitializationHandler.getInstance().registerInitializationHandler(INSTANCE);
    }

    @Override
    public void registerModHandlers() {
        // malilib 在所有模组注册完后统一读配置并重建按键映射。
        ConfigManager.getInstance().registerConfigHandler(Playercontrolpp.MOD_ID, new Configs());
        registerConfigScreen(Registry.CONFIG_SCREEN);
        RouteManager.getInstance().loadRoutes();
        InputEventHandler.getKeybindManager().registerKeybindProvider(new KeybindProvider());
        KeybindCallbacks.register();
        RecordingManager.getInstance().loadRecordings();
        registerFeatures();
        ClientEventHandler.register();
        checkIntegrations();
    }

    static void registerConfigScreen(ConfigScreenRegistry screens) {
        screens.registerConfigScreenFactory(new ModInfo(
                Playercontrolpp.MOD_ID, Playercontrolpp.MOD_NAME, () -> new PlayerControlppConfigGui(null)));
    }

    private static void checkIntegrations() {
        checkCompatMixins("litematica",
                PlayercontrolppMixinPlugin.isLitematicaLoaded(), LitematicaIntegration.getInstance().isLoaded());
        checkCompatMixins("baritone",
                PlayercontrolppMixinPlugin.isBaritoneLoaded(), BaritoneIntegration.getInstance().isLoaded());
        checkCompatMixins("chesttracker",
                PlayercontrolppMixinPlugin.isChestTrackerLoaded(), ChestTrackerIntegration.getInstance().isLoaded());
        checkCompatMixins("quickshulker",
                PlayercontrolppMixinPlugin.isQuickShulkerLoaded(), QuickShulkerIntegration.getInstance().isLoaded());
        checkCompatMixins("litematlist",
                PlayercontrolppMixinPlugin.isLitematListLoaded(), LitematListIntegration.getInstance().isLoaded());
    }

    private static void checkCompatMixins(String modId, boolean modPresent, boolean mixinApplied) {
        if (modPresent && !mixinApplied) {
            ModLog.warn(
                    "Optional mod {} is present but its compat mixin did not apply; "
                            + "the related features will stay disabled", modId);
        }
    }

    /** 注册顺序决定 tick 和世界切换的通知顺序，移动输入在全部功能执行后统一提交。 */
    private void registerFeatures() {
        FeatureRegistry.register(AutoForwardFeature.FEATURE);
        FeatureRegistry.register(RouteFlowRuntime.getInstance());
        FeatureRegistry.register(RecordingManager.getInstance());
        FeatureRegistry.register(MarkDirectory.INSTANCE);
        FeatureRegistry.register(BlacklistSelection.INSTANCE);
        FeatureRegistry.register(MiningSurveyFeature.INSTANCE);
        FeatureRegistry.registerContainerTask(AutoMaterialGatherer.getInstance());
        FeatureRegistry.registerContainerTask(AutoCacheNearbyContainersFeature.FEATURE);
        FeatureRegistry.registerContainerTask(SchematicSelectionContainerCacheFeature.FEATURE);
        FeatureRegistry.register(AutoWaterFillFeature.FEATURE);
        FeatureRegistry.registerContainerTask(AutoRestockFeature.getInstance());
        // 高亮最后读取本 tick 的任务状态，不参与互斥判断。
        FeatureRegistry.register(ContainerHighlightFeature.getInstance());
    }
}
