package com.desgraciamon.cinematics.mixin;

import com.desgraciamon.cinematics.CinematicServerManager;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.entity.EntityAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ChunkMap.class)
public abstract class ChunkMapMixin {

    @Redirect(
            method = "move(Lnet/minecraft/server/level/ServerPlayer;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/core/SectionPos;of(Lnet/minecraft/world/level/entity/EntityAccess;)Lnet/minecraft/core/SectionPos;"
            )
    )
    private SectionPos desgraciamon$useCameraSectionPosInMove(EntityAccess entity) {
        if (entity instanceof ServerPlayer player) {
            return CinematicServerManager.INSTANCE.getCameraSectionPosOrPlayer(player);
        }
        return SectionPos.of(entity);
    }

    @Redirect(
            method = "updatePlayerPos(Lnet/minecraft/server/level/ServerPlayer;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/core/SectionPos;of(Lnet/minecraft/world/level/entity/EntityAccess;)Lnet/minecraft/core/SectionPos;"
            )
    )
    private SectionPos desgraciamon$useCameraSectionPosInUpdatePlayerPos(EntityAccess entity) {
        if (entity instanceof ServerPlayer player) {
            return CinematicServerManager.INSTANCE.getCameraSectionPosOrPlayer(player);
        }
        return SectionPos.of(entity);
    }
}
