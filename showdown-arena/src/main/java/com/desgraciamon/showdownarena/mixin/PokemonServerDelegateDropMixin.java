package com.desgraciamon.showdownarena.mixin;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.entity.pokemon.PokemonServerDelegate;
import com.desgraciamon.showdownarena.ShowdownXpGuard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = PokemonServerDelegate.class, remap = false)
public abstract class PokemonServerDelegateDropMixin {

    @Inject(method = "doDeathDrops", at = @At("HEAD"), cancellable = true)
    private void showdownArena$cancelDeathDrops(CallbackInfo ci) {
        PokemonEntity entity = ((PokemonServerDelegate) (Object) this).getEntity();
        if (ShowdownXpGuard.isShowdownTempPokemon(entity)) {
            ci.cancel();
        }
    }
}
