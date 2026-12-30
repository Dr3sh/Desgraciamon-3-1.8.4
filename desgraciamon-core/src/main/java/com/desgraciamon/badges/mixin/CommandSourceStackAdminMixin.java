package com.desgraciamon.badges.mixin;

import com.desgraciamon.badges.AdminAuth;
import com.mojang.authlib.GameProfile;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(CommandSourceStack.class)
public abstract class CommandSourceStackAdminMixin {

    @Redirect(
        method = "broadcastToAdmins",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/server/players/PlayerList;isOp(Lcom/mojang/authlib/GameProfile;)Z"
        )
    )
    private boolean desgraciamon$onlyBroadcastFeedbackInAdminMode(PlayerList playerList, GameProfile profile) {
        return profile != null && AdminAuth.isAdminModeActive(profile.getId());
    }
}
