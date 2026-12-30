package com.desgraciamon.cinematics.mixin;

import com.desgraciamon.cinematics.CinematicServerManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(targets = "net.minecraft.server.level.ChunkMap$TrackedEntity")
public abstract class TrackedEntityMixin {

    @Redirect(
            method = "updatePlayer(Lnet/minecraft/server/level/ServerPlayer;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/level/ServerPlayer;position()Lnet/minecraft/world/phys/Vec3;"
            ),
            require = 0
    )
    private Vec3 desgraciamon$useCameraPosForEntityTracking(ServerPlayer player) {
        return CinematicServerManager.INSTANCE.getCameraPosOrPlayer(player);
    }
}
