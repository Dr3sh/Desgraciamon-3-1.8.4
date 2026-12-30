package com.desgraciamon.network.mixin;

import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * Lowers the PlayerList UPDATE_LATENCY tab-list broadcast interval from 600 ticks (30s)
 * to 100 ticks (5s) so latency bars stay synchronized with the fast ping probe.
 */
@Mixin(PlayerList.class)
public class PlayerListPingBroadcastMixin {
    @ModifyConstant(method = "tick", constant = @Constant(intValue = 600))
    private int dm_reduceLatencyBroadcastTicks(int original) {
        return 100;
    }
}
