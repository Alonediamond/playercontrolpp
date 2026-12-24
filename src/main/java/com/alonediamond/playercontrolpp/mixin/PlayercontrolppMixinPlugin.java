package com.alonediamond.playercontrolpp.mixin;

import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/**
 * Mixin 配置插件：把「可选联动模组在不在」的判断提前到 Mixin 的类变换阶段做掉。
 *
 * <p>所有 {@code mixin/compat.*} 下的 mixin 都只在本插件放行时才会注入：联动模组在场，
 * integration 里 stub 的默认空实现被覆写成直连实现；模组不在，mixin 根本不会进入 JVM。
 * 最终进运行时的字节码里只有被选中的那一套实现，联动调用既没有反射也没有运行时检查。
 *
 * <p>判定在 {@link #onLoad}（mixin 配置加载期，早于一切类变换）里一次性算好并缓存，
 * {@link #shouldApplyMixin} 只做包段字符串分发。判定结果同时是 {@code InitHandler}
 * 启动自检的基准。
 */
public class PlayercontrolppMixinPlugin implements IMixinConfigPlugin {

    /**
     * 自定义渲染管线从 1.21.11 起才用得上（更早的版本拿不到
     * {@code RenderType.CompositeState}，见 {@code HighlightPipelines} 的说明），
     * 打开 {@code RenderType.create} 的 Invoker 也就只在那些版本注入。
     */
    //#if MC >= 12111
    private static final boolean CUSTOM_RENDER_PIPELINES = true;
    //#else
    //$$ private static final boolean CUSTOM_RENDER_PIPELINES = false;
    //#endif

    private static boolean litematicaLoaded;
    private static boolean baritoneLoaded;
    private static boolean chestTrackerLoaded;
    private static boolean quickShulkerLoaded;
    private static boolean litematListLoaded;
    private static boolean inventoryProfilesLoaded;

    @Override
    public void onLoad(String mixinPackage) {
        litematicaLoaded = isLoaded("litematica");
        // Baritone 的几个常见 fork 只改了 ModID，API 与官方一致，一并识别。
        baritoneLoaded = isLoaded("baritone") || isLoaded("zbaritone") || isLoaded("baritone-meteor");
        chestTrackerLoaded = isLoaded("chesttracker");
        quickShulkerLoaded = isLoaded("quickshulker");
        litematListLoaded = isLoaded("litematlist");
        inventoryProfilesLoaded = isLoaded("inventoryprofilesnext");
    }

    private static boolean isLoaded(String modId) {
        return FabricLoader.getInstance().isModLoaded(modId);
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        // 前面补一个点，包段匹配对全限定名与 mixins.json 里的相对名都成立。
        String name = "." + mixinClassName;
        if (name.contains(".client.MixinRenderTypeAccessor")) return CUSTOM_RENDER_PIPELINES;
        if (name.contains(".compat.litematica.")) return litematicaLoaded;
        if (name.contains(".compat.baritone.")) return baritoneLoaded;
        if (name.contains(".compat.chesttracker.")) return chestTrackerLoaded;
        if (name.contains(".compat.quickshulker.")) return quickShulkerLoaded;
        if (name.contains(".compat.litematlist.")) return litematListLoaded;
        if (name.contains(".compat.ipn.")) return inventoryProfilesLoaded;
        // 模组自身的 mixin（MixinLocalPlayer 等）不受联动开关控制。
        return true;
    }

    // ---- 供 InitHandler 自检用 ----

    public static boolean isLitematicaLoaded() { return litematicaLoaded; }

    public static boolean isBaritoneLoaded() { return baritoneLoaded; }

    public static boolean isChestTrackerLoaded() { return chestTrackerLoaded; }

    public static boolean isQuickShulkerLoaded() { return quickShulkerLoaded; }

    public static boolean isLitematListLoaded() { return litematListLoaded; }

    @Override
    public String getRefMapperConfig() { return null; }

    @Override
    public List<String> getMixins() { return null; }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
