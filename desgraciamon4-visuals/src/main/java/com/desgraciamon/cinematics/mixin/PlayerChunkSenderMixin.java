package com.desgraciamon.cinematics.mixin;

import com.desgraciamon.cinematics.CinematicServerManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.PlayerChunkSender;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(PlayerChunkSender.class)
public abstract class PlayerChunkSenderMixin {

    @Redirect(
            method = "sendNextChunks(Lnet/minecraft/server/level/ServerPlayer;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/level/ServerPlayer;chunkPosition()Lnet/minecraft/world/level/ChunkPos;"
            ),
            require = 0
    )
    private ChunkPos desgraciamon$useCameraChunkPosInSender(ServerPlayer player) {
        return CinematicServerManager.INSTANCE.getCameraChunkPosOrPlayer(player);
    }
}
