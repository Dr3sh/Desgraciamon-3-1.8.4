package com.desgraciamon.afk.mixin;

import com.desgraciamon.afk.AfkManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.SleepStatus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.ArrayList;
import java.util.List;

@Mixin(SleepStatus.class)
public class SleepStatusMixin {
    @ModifyVariable(method = "update", at = @At("HEAD"), argsOnly = true)
    private List<ServerPlayer> filterAfkPlayersOnUpdate(List<ServerPlayer> players) {
        return filterNonAfk(players);
    }

    @ModifyVariable(method = "areEnoughDeepSleeping", at = @At("HEAD"), argsOnly = true)
    private List<ServerPlayer> filterAfkPlayersOnDeepSleep(List<ServerPlayer> players) {
        return filterNonAfk(players);
    }

    @Unique
    private static List<ServerPlayer> filterNonAfk(List<ServerPlayer> players) {
        if (players == null || players.isEmpty()) {
            return players;
        }
        List<ServerPlayer> active = new ArrayList<>(players.size());
        for (ServerPlayer player : players) {
            if (player != null && !AfkManager.isAfk(player.getUUID())) {
                active.add(player);
            }
        }
        return active;
    }
}
