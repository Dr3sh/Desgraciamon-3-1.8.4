package com.desgraciamon.network.mixin;

import net.minecraft.Util;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lightweight, non-invasive ping probe using vanilla Ping/Pong packets every 4 seconds
 * so tab list latency updates rapidly without touching KeepAlive timeout semantics.
 */
@Mixin(ServerCommonPacketListenerImpl.class)
public abstract class ServerCommonPacketListenerPingMixin {
    @Unique
    private static final int DM_PING_PREFIX = 0x444D0000;
    @Unique
    private static final long DM_PING_INTERVAL_MS = 4000L;
    @Unique
    private static final long DM_PING_TIMEOUT_MS = 10000L;

    @Shadow
    private int latency;
    @Shadow
    private boolean closed;

    @Shadow
    protected abstract boolean isSingleplayerOwner();

    @Shadow
    public abstract void send(Packet<?> packet);

    @Unique
    private volatile long dm_lastPingProbeTime = 0L;
    @Unique
    private volatile boolean dm_pingProbePending = false;
    @Unique
    private volatile int dm_pingProbeId = 0;
    @Unique
    private int dm_pingProbeSeq = 0;

    @Inject(method = "keepConnectionAlive", at = @At("TAIL"))
    private void dm_sendFastPingProbe(CallbackInfo ci) {
        if (!((Object) this instanceof ServerGamePacketListenerImpl) || this.closed || this.isSingleplayerOwner()) {
            return;
        }
        long now = Util.getMillis();
        if (this.dm_pingProbePending) {
            if (now - this.dm_lastPingProbeTime >= DM_PING_TIMEOUT_MS) {
                this.dm_pingProbePending = false;
            }
            return;
        }
        if (this.dm_lastPingProbeTime == 0L || now - this.dm_lastPingProbeTime >= DM_PING_INTERVAL_MS) {
            int nextSeq = (this.dm_pingProbeSeq + 1) & 0xFFFF;
            this.dm_pingProbeSeq = nextSeq;
            int id = DM_PING_PREFIX | nextSeq;
            this.dm_pingProbeId = id;
            this.dm_lastPingProbeTime = now;
            this.dm_pingProbePending = true;
            this.send(new ClientboundPingPacket(id));
        }
    }

    @Inject(method = "handlePong", at = @At("HEAD"))
    private void dm_handleFastPong(ServerboundPongPacket packet, CallbackInfo ci) {
        if (!this.dm_pingProbePending || packet.getId() != this.dm_pingProbeId) {
            return;
        }
        this.dm_pingProbePending = false;
        long rtt = Util.getMillis() - this.dm_lastPingProbeTime;
        if (rtt < 0L || rtt > 9999L) {
            return;
        }
        int measured = (int) rtt;
        int prev = this.latency;
        this.latency = (prev <= 0) ? measured : (prev + measured) / 2;
    }
}
