package com.macroslop.mixin;

import com.macroslop.MacroslopClient;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public class ClientPacketListenerMixin {
    @Inject(method = "handleParticleEvent", at = @At("HEAD"))
    private void macroslop$onParticleEvent(ClientboundLevelParticlesPacket packet, CallbackInfo ci) {
        if (packet != null && packet.particle() != null) {
            MacroslopClient.getMiningController().onParticleEvent(
                    packet.particle().getType(),
                    packet.x(),
                    packet.y(),
                    packet.z());
        }
    }
}
