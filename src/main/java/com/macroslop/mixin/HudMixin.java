package com.macroslop.mixin;

import com.macroslop.MacroslopClient;
import com.macroslop.ui.StudioHudEditorScreen;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
public class HudMixin {
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void macroslop$onHudRender(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.gui.screen() instanceof StudioHudEditorScreen) {
            return;
        }
        com.macroslop.ModernUi.resetStatusSlots();
        if (MacroslopClient.getConfig() != null) {
            MacroslopClient.getKeyHolder().renderHud(graphics, MacroslopClient.getConfig());
            MacroslopClient.getMacroController().renderHud(graphics, MacroslopClient.getConfig());
            MacroslopClient.getFishingController().renderHud(graphics, MacroslopClient.getConfig());
            MacroslopClient.getMiningController().renderHud(graphics, MacroslopClient.getConfig());
            MacroslopClient.getRecorderController().renderHud(graphics, MacroslopClient.getConfig());
            MacroslopClient.getRouteRecorder().renderHud(graphics, MacroslopClient.getConfig());
            MacroslopClient.getFreecamController().renderHud(graphics, MacroslopClient.getConfig());
            MacroslopClient.getTimerController().renderHud(graphics, MacroslopClient.getConfig());
            MacroslopClient.getStatsHud().renderHud(graphics, MacroslopClient.getConfig());
            MacroslopClient.getPlayerAlert().renderHud(graphics, MacroslopClient.getConfig());
            MacroslopClient.getFailsafes().renderHud(graphics, MacroslopClient.getConfig());
        }
    }
}
