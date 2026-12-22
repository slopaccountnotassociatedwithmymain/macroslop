package com.macroslop.mixin;

import com.macroslop.FreecamController;
import com.macroslop.MacroslopClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public class MouseHandlerMixin {
    @Shadow
    @Final
    private Minecraft minecraft;
    @Shadow
    private double accumulatedDX;
    @Shadow
    private double accumulatedDY;

    @Inject(method = "turnPlayer", at = @At("HEAD"), cancellable = true)
    private void macroslop$onTurnPlayer(double movementTime, CallbackInfo ci) {
        FreecamController fc = MacroslopClient.getFreecamController();
        if (fc != null && fc.isActive()) {
            fc.onMouseDelta(accumulatedDX, accumulatedDY, minecraft);
            accumulatedDX = 0.0;
            accumulatedDY = 0.0;
            ci.cancel();
            return;
        }
        if (MacroslopClient.getMacroController().isMouseLocked()) {
            accumulatedDX = 0.0;
            accumulatedDY = 0.0;
            ci.cancel();
            return;
        }
        if (MacroslopClient.getConfig() != null) {
            MacroslopClient.getController().onMouseMoved(accumulatedDX, accumulatedDY, MacroslopClient.getConfig());
        }
    }

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void macroslop$onScroll(long window, double xOffset, double yOffset, CallbackInfo ci) {
        FreecamController fc = MacroslopClient.getFreecamController();
        if (fc != null && fc.isActive() && minecraft != null && minecraft.gui.screen() == null) {
            fc.adjustSpeed(yOffset);
            ci.cancel();
        }
    }
}
