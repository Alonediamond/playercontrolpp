package com.alonediamond.playercontrolpp.mixin.compat.baritone;

import baritone.api.utils.SettingsUtil;
import com.alonediamond.playercontrolpp.integration.BaritoneOverrides;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 玩家在运行中使用 #set 也不会把临时寻路和建造规则写入 Baritone 配置。 */
@Mixin(value = SettingsUtil.class, remap = false)
public abstract class BaritoneSaveMixin {
    @Inject(method = "save", at = @At("HEAD"), require = 0)
    private static void playercontrolpp$beforeSave(CallbackInfo ci) {
        BaritoneOverrides.suspend();
    }

    // 混淆后的 save 会复用参数槽存迭代器，返回处不能再读取 Settings 参数。
    @Inject(method = "save", at = @At("RETURN"), require = 0)
    private static void playercontrolpp$afterSave(CallbackInfo ci) {
        BaritoneOverrides.resume();
    }
}
