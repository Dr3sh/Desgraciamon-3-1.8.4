package com.desgraciamon.afk.mixin;

import com.cobblemon.mod.common.net.messages.server.battle.BattleSelectActionsPacket;
import com.cobblemon.mod.common.net.serverhandling.battle.BattleSelectActionsHandler;
import com.desgraciamon.afk.AfkManager;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = BattleSelectActionsHandler.class, remap = false)
public class BattleSelectActionsHandlerMixin {
    @Inject(
        method = "handle(Lcom/cobblemon/mod/common/net/messages/server/battle/BattleSelectActionsPacket;Lnet/minecraft/server/MinecraftServer;Lnet/minecraft/class_3222;)V",
        at = @At("HEAD")
    )
    private void onBattleSelectActions(
        BattleSelectActionsPacket packet,
        MinecraftServer server,
        ServerPlayer player,
        CallbackInfo ci
    ) {
        if (server != null && player != null) {
            AfkManager.markActive(server, player);
        }
    }
}
