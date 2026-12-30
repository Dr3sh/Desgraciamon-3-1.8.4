package com.desgraciamon.serverassets.mixin;

import com.desgraciamon.serverassets.ServerAssetsClientState;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlayerTabOverlay.class)
public class PlayerTabOverlayBadgeMixin {

    @Inject(method = "getNameForDisplay", at = @At("RETURN"), cancellable = true)
    private void desgraciamon$processTabNameEmojis(CallbackInfoReturnable<Component> cir) {
        Component original = cir.getReturnValue();
        if (original != null && ServerAssetsClientState.hasAnyEmojis()) {
            Component processed = ServerAssetsClientState.processEmojis(original);
            if (processed != original) {
                cir.setReturnValue(processed);
            }
        }
    }
}
