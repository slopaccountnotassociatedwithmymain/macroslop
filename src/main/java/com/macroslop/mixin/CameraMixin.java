package com.macroslop.mixin;

import com.macroslop.FreecamController;
import com.macroslop.MacroslopClient;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow
    private boolean detached;

    @Shadow
    protected abstract void setRotation(float yRot, float xRot);

    @Shadow
    protected abstract void setPosition(double x, double y, double z);

    @Inject(method = "alignWithEntity", at = @At("TAIL"))
    private void macroslop$onAlignWithEntity(float partialTicks, CallbackInfo ci) {
        FreecamController fc = MacroslopClient.getFreecamController();
        if (fc != null && fc.isActive()) {
            fc.onCameraFrame();
            this.detached = true;
            this.setRotation(fc.getYaw(), fc.getPitch());
            this.setPosition(fc.getX(), fc.getY(), fc.getZ());
        }
    }
}
