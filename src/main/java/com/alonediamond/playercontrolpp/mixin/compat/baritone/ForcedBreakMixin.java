package com.alonediamond.playercontrolpp.mixin.compat.baritone;

import baritone.api.BaritoneAPI;
import baritone.api.utils.input.Input;
import com.alonediamond.playercontrolpp.integration.BaritoneOverrides;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 卡墙和临时障碍时 Baritone 的移动动作可能直接按左键，绕过寻路费用里的 allowBreak。 */
@Mixin(MultiPlayerGameMode.class)
public abstract class ForcedBreakMixin {
    @Inject(method = {"startDestroyBlock", "continueDestroyBlock"}, at = @At("HEAD"), cancellable = true)
    private void playercontrolpp$guardBreak(BlockPos pos, Direction face, CallbackInfoReturnable<Boolean> ci) {
        if (BaritoneOverrides.blockForcedBreak() && BaritoneAPI.getProvider().getPrimaryBaritone()
                .getInputOverrideHandler().isInputForcedDown(Input.CLICK_LEFT)) {
            ci.setReturnValue(false);
        }
    }
}
