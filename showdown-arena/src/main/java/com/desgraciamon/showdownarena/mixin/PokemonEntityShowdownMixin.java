package com.desgraciamon.showdownarena.mixin;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.desgraciamon.showdownarena.ShowdownXpGuard;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PokemonEntity.class)
public abstract class PokemonEntityShowdownMixin {

    @Inject(method = "dropAllDeathLoot", at = @At("HEAD"), cancellable = true)
    private void showdownArena$cancelDropAllDeathLoot(ServerLevel world, DamageSource source, CallbackInfo ci) {
        if (ShowdownXpGuard.isShowdownTempPokemon((PokemonEntity) (Object) this)) {
            ci.cancel();
        }
    }

    @Inject(method = "dropExperience", at = @At("HEAD"), cancellable = true)
    private void showdownArena$cancelDropExperience(Entity entity, CallbackInfo ci) {
        if (ShowdownXpGuard.isShowdownTempPokemon((PokemonEntity) (Object) this)) {
            ci.cancel();
        }
    }

    @Inject(method = "offerHeldItem", at = @At("HEAD"), cancellable = true, remap = false)
    private void showdownArena$cancelOfferHeldItem(Player player, ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
        if (ShowdownXpGuard.isShowdownTempPokemon((PokemonEntity) (Object) this)) {
            cir.setReturnValue(false);
        }
    }
}
