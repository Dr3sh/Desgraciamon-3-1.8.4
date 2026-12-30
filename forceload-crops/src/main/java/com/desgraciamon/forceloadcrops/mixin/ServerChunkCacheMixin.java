package com.desgraciamon.forceloadcrops.mixin;

import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerChunkCache.class)
public abstract class ServerChunkCacheMixin {

    @Shadow
    @Final
    private ServerLevel level;

    @Shadow
    @Final
    public ChunkMap chunkMap;

    @Inject(method = "tickChunks", at = @At("TAIL"))
    private void forceloadCrops$tickForcedChunks(CallbackInfo ci) {
        if (!this.level.tickRateManager().runsNormally()) {
            return;
        }

        LongSet forcedChunks = this.level.getForcedChunks();
        if (forcedChunks.isEmpty()) {
            return;
        }

        int randomTickSpeed = this.level.getGameRules().getInt(GameRules.RULE_RANDOMTICKING);
        ChunkMapAccessor accessor = (ChunkMapAccessor) this.chunkMap;

        LongIterator iterator = forcedChunks.iterator();
        while (iterator.hasNext()) {
            long chunkLong = iterator.nextLong();
            if (!this.level.shouldTickBlocksAt(chunkLong)) {
                continue;
            }

            ChunkHolder holder = accessor.forceloadCrops$getVisibleChunkIfPresent(chunkLong);
            if (holder == null) {
                continue;
            }

            LevelChunk chunk = holder.getTickingChunk();
            if (chunk == null) {
                continue;
            }

            ChunkPos pos = chunk.getPos();
            if (this.level.isNaturalSpawningAllowed(pos) && accessor.forceloadCrops$anyPlayerCloseEnoughForSpawning(pos)) {
                continue;
            }

            this.level.tickChunk(chunk, randomTickSpeed);
        }
    }
}
