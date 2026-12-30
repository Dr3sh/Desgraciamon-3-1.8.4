package com.desgraciamon.forceloadcrops.mixin;

import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ChunkMap.class)
public interface ChunkMapAccessor {

    @Invoker("anyPlayerCloseEnoughForSpawning")
    boolean forceloadCrops$anyPlayerCloseEnoughForSpawning(ChunkPos chunkPos);

    @Invoker("getVisibleChunkIfPresent")
    ChunkHolder forceloadCrops$getVisibleChunkIfPresent(long chunkPos);
}
