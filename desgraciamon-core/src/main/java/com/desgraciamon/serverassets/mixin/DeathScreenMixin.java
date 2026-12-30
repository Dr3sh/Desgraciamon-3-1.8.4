package com.desgraciamon.serverassets.mixin;

import com.desgraciamon.serverassets.ServerAssetsClientState;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(DeathScreen.class)
public class DeathScreenMixin {

    @ModifyVariable(
        method = "<init>(Lnet/minecraft/network/chat/Component;Z)V",
        at = @At("HEAD"),
        argsOnly = true,
        ordinal = 0
    )
    private static Component desgraciamon$replaceEmojisInDeathCause(Component causeOfDeath) {
        if (causeOfDeath == null || !ServerAssetsClientState.hasAnyEmojis()) {
            return causeOfDeath;
        }
        return ServerAssetsClientState.processEmojis(causeOfDeath);
    }
}
