package com.macroslop.mixin;

import com.macroslop.MacroslopClient;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public class GameRendererMixin {
    @Inject(method = "render", at = @At("HEAD"))
    private void macroslop$onRender(CallbackInfo ci) {
        if (MacroslopClient.getConfig() != null) {
            MacroslopClient.getController().onRenderFrame(MacroslopClient.getConfig());
            MacroslopClient.getMiningController().onRenderFrame();
            MacroslopClient.getRecorderController().onRenderFrame();
        }
    }
}
