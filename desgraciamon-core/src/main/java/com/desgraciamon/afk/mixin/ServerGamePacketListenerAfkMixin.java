package com.desgraciamon.afk.mixin;

import com.desgraciamon.afk.AfkManager;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;
import net.minecraft.network.protocol.game.ServerboundChatPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPaddleBoatPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Locale;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerGamePacketListenerAfkMixin {

    @Shadow
    public ServerPlayer player;

    @Inject(method = "handleMovePlayer", at = @At("HEAD"))
    private void desgraciamon$afkOnMovePlayer(ServerboundMovePlayerPacket packet, CallbackInfo ci) {
        ServerPlayer p = this.player;
        if (p != null && p.server != null && p.server.isSameThread()) {
            AfkManager.onMovePlayerPacket(p, packet);
        }
    }

    @Inject(method = "handlePlayerInput", at = @At("HEAD"))
    private void desgraciamon$afkOnPlayerInput(ServerboundPlayerInputPacket packet, CallbackInfo ci) {
        ServerPlayer p = this.player;
        if (p != null && p.server != null && p.server.isSameThread()) {
            if (packet.getXxa() != 0.0f || packet.getZza() != 0.0f || packet.isJumping() || packet.isShiftKeyDown()) {
                AfkManager.markActive(p.server, p);
            }
        }
    }

    @Inject(method = "handlePaddleBoat", at = @At("HEAD"))
    private void desgraciamon$afkOnPaddleBoat(ServerboundPaddleBoatPacket packet, CallbackInfo ci) {
        ServerPlayer p = this.player;
        if (p != null && p.server != null && p.server.isSameThread()) {
            if (packet.getLeft() || packet.getRight()) {
                AfkManager.markActive(p.server, p);
            }
        }
    }

    @Inject(method = "handleAnimate", at = @At("HEAD"))
    private void desgraciamon$afkOnAnimate(ServerboundSwingPacket packet, CallbackInfo ci) {
        ServerPlayer p = this.player;
        if (p != null && p.server != null && p.server.isSameThread()) {
            AfkManager.markActive(p.server, p);
        }
    }

    @Inject(method = "handleUseItem", at = @At("HEAD"))
    private void desgraciamon$afkOnUseItem(ServerboundUseItemPacket packet, CallbackInfo ci) {
        ServerPlayer p = this.player;
        if (p != null && p.server != null && p.server.isSameThread()) {
            AfkManager.markActive(p.server, p);
        }
    }

    @Inject(method = "handleUseItemOn", at = @At("HEAD"))
    private void desgraciamon$afkOnUseItemOn(ServerboundUseItemOnPacket packet, CallbackInfo ci) {
        ServerPlayer p = this.player;
        if (p != null && p.server != null && p.server.isSameThread()) {
            AfkManager.markActive(p.server, p);
        }
    }

    @Inject(method = "handleInteract", at = @At("HEAD"))
    private void desgraciamon$afkOnInteract(ServerboundInteractPacket packet, CallbackInfo ci) {
        ServerPlayer p = this.player;
        if (p != null && p.server != null && p.server.isSameThread()) {
            AfkManager.markActive(p.server, p);
        }
    }

    @Inject(method = "handlePlayerAction", at = @At("HEAD"))
    private void desgraciamon$afkOnPlayerAction(ServerboundPlayerActionPacket packet, CallbackInfo ci) {
        ServerPlayer p = this.player;
        if (p != null && p.server != null && p.server.isSameThread()) {
            AfkManager.markActive(p.server, p);
        }
    }

    @Inject(method = "handleSetCarriedItem", at = @At("HEAD"))
    private void desgraciamon$afkOnSetCarriedItem(ServerboundSetCarriedItemPacket packet, CallbackInfo ci) {
        ServerPlayer p = this.player;
        if (p != null && p.server != null && p.server.isSameThread()) {
            AfkManager.markActive(p.server, p);
        }
    }

    @Inject(method = "handlePlayerCommand", at = @At("HEAD"))
    private void desgraciamon$afkOnPlayerCommand(ServerboundPlayerCommandPacket packet, CallbackInfo ci) {
        ServerPlayer p = this.player;
        if (p != null && p.server != null && p.server.isSameThread()) {
            AfkManager.markActive(p.server, p);
        }
    }

    @Inject(method = "handleContainerClick", at = @At("HEAD"))
    private void desgraciamon$afkOnContainerClick(ServerboundContainerClickPacket packet, CallbackInfo ci) {
        ServerPlayer p = this.player;
        if (p != null && p.server != null && p.server.isSameThread()) {
            AfkManager.markActive(p.server, p);
        }
    }

    @Inject(method = "handleChat", at = @At("HEAD"))
    private void desgraciamon$afkOnChat(ServerboundChatPacket packet, CallbackInfo ci) {
        ServerPlayer p = this.player;
        if (p != null && p.server != null && p.server.isSameThread()) {
            AfkManager.markActive(p.server, p);
        }
    }

    @Inject(method = "handleChatCommand", at = @At("HEAD"))
    private void desgraciamon$afkOnChatCommand(ServerboundChatCommandPacket packet, CallbackInfo ci) {
        ServerPlayer p = this.player;
        if (p == null || p.server == null || !p.server.isSameThread()) return;
        String cmd = packet.command();
        if (cmd != null) {
            String trimmed = cmd.trim().toLowerCase(Locale.ROOT);
            // Ignore /afk toggle itself so toggling AFK manually does not immediately cancel itself
            if (trimmed.equals("afk") || trimmed.startsWith("afk ")) {
                return;
            }
        }
        AfkManager.markActive(p.server, p);
    }
}
