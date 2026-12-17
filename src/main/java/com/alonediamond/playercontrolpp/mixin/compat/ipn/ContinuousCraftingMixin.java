package com.alonediamond.playercontrolpp.mixin.compat.ipn;

import com.alonediamond.playercontrolpp.interaction.WorkstationClick;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** IPN 按结果槽编号安排下一轮补料。自动取产物时跳过这次通知，保留原版点击和玩家配置。 */
@Pseudo
@Mixin(targets = {
        "org.anti_ad.mc.ipnext.event.ContinuousCraftingHandler",
        "org.anti_ad.mc.ipnext.event.CuttersDispatcher"
}, remap = false)
public abstract class ContinuousCraftingMixin {
    @Inject(method = "onCrafted()V", at = @At("HEAD"), cancellable = true, require = 0)
    private void playercontrolpp$skipAutomatedRefill(CallbackInfo ci) {
        if (WorkstationClick.isAutomated()) ci.cancel();
    }
}
