package com.macroslop.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import com.macroslop.MacroslopClient;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyMapping.class)
public class KeyMappingMixin {
    @Inject(method = "set", at = @At("HEAD"))
    private static void macroslop$onPhysicalKeyHead(InputConstants.Key key, boolean down, CallbackInfo ci) {
        if (MacroslopClient.getConfig() != null) {
            MacroslopClient.getKeyHolder().onPhysicalKeyEvent(key, down, MacroslopClient.getConfig());
        }
    }

    @Inject(method = "set", at = @At("TAIL"))
    private static void macroslop$onPhysicalKeyTail(InputConstants.Key key, boolean down, CallbackInfo ci) {
        if (!down && MacroslopClient.getConfig() != null) {
            MacroslopClient.getKeyHolder().reapplyIfHeld(key);
            MacroslopClient.getMacroController().reapplyIfHeld(key);
            MacroslopClient.getMiningController().reapplyIfHeld(key);
            MacroslopClient.getRecorderController().reapplyIfHeld(key);
        }
    }
}
