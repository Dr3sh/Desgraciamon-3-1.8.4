package com.desgraciamon.serverassets.mixin;

import com.desgraciamon.serverassets.ServerAssetsClientState;
import net.minecraft.client.gui.Gui;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(Gui.class)
public class GuiBadgeTextMixin {

    @ModifyVariable(method = "setTitle(Lnet/minecraft/network/chat/Component;)V", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private Component desgraciamon$processTitleEmojis(Component title) {
        if (title == null || !ServerAssetsClientState.hasAnyEmojis()) return title;
        return ServerAssetsClientState.processEmojis(title);
    }

    @ModifyVariable(method = "setSubtitle(Lnet/minecraft/network/chat/Component;)V", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private Component desgraciamon$processSubtitleEmojis(Component subtitle) {
        if (subtitle == null || !ServerAssetsClientState.hasAnyEmojis()) return subtitle;
        return ServerAssetsClientState.processEmojis(subtitle);
    }

    @ModifyVariable(method = "setOverlayMessage(Lnet/minecraft/network/chat/Component;Z)V", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private Component desgraciamon$processOverlayEmojis(Component message) {
        if (message == null || !ServerAssetsClientState.hasAnyEmojis()) return message;
        return ServerAssetsClientState.processEmojis(message);
    }
}
