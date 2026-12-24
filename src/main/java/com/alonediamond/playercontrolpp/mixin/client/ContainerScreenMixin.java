package com.alonediamond.playercontrolpp.mixin.client;

import com.alonediamond.playercontrolpp.feature.ContainerGuiSuppressor;
//#if MC >= 260200
import net.minecraft.client.gui.Gui;
//#else
//$$ import net.minecraft.client.Minecraft;
//#endif
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 菜单已在 setScreen 前绑定到玩家。缓存期间只拦截容器界面，内容包仍能更新菜单。
 * 26.2 起 setScreen 移入 Gui，每个构建只编译实际存在的目标。
 */
//#if MC >= 260200
@Mixin(Gui.class)
//#else
//$$ @Mixin(Minecraft.class)
//#endif
public abstract class ContainerScreenMixin {
    @Shadow
    public abstract void setScreen(Screen screen);

    @Inject(method = "setScreen", at = @At("HEAD"), cancellable = true)
    private void playercontrolpp$suppressContainerScreen(Screen screen, CallbackInfo ci) {
        if (!ContainerGuiSuppressor.shouldSuppress(screen)) return;

        // null 始终放行，确保旧界面的 removed 和其他模组的关闭回调仍按原版顺序执行。
        setScreen(null);
        ci.cancel();
    }
}
