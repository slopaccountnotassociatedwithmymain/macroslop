package com.macroslop.mixin;

import com.macroslop.FreecamController;
import com.macroslop.MacroslopClient;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
public class KeyboardHandlerMixin {
    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void macroslop$onKeyPress(long window, int action, KeyEvent event, CallbackInfo ci) {
        FreecamController fc = MacroslopClient.getFreecamController();
        if (fc != null && fc.isActive() && event != null) {
            if (fc.handlePhysicalKey(event.key(), action)) {
                ci.cancel();
            }
        }
    }
}
