package com.desgraciamon.showdownarena.mixin;

import com.desgraciamon.showdownarena.ShowdownXpGuard;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerPlayer.class)
public abstract class PlayerXpSuppressMixin {

    @Inject(method = "giveExperiencePoints", at = @At("HEAD"), cancellable = true)
    private void showdownArena$suppressXpPoints(int points, CallbackInfo ci) {
        if (ShowdownXpGuard.isSuppressed()) {
            ci.cancel();
        }
    }

    @Inject(method = "giveExperienceLevels", at = @At("HEAD"), cancellable = true)
    private void showdownArena$suppressXpLevels(int levels, CallbackInfo ci) {
        if (ShowdownXpGuard.isSuppressed()) {
            ci.cancel();
        }
    }
}
