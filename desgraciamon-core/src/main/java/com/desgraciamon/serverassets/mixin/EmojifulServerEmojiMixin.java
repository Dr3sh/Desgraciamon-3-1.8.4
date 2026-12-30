package com.desgraciamon.serverassets.mixin;

import com.desgraciamon.prismtext.PrismTextClient;
import com.desgraciamon.serverassets.ServerAssetsClientState;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.Field;

@Pseudo
@Mixin(targets = "com.hrznstudio.emojiful.render.EmojiFontHelper$EmojiCharacterRenderer", remap = false)
public class EmojifulServerEmojiMixin {

    @Shadow(remap = false) private boolean dropShadow;
    @Shadow(remap = false) private float a;
    @Shadow(remap = false) private Matrix4f matrix;
    @Shadow(remap = false) private boolean seeThrough;
    @Shadow(remap = false) private int packedLight;
    @Shadow(remap = false) private float x;
    @Shadow(remap = false) private float y;

    @Unique
    private static volatile Field desgraciamon$bufferField;
    @Unique
    private static volatile boolean desgraciamon$bufferLookupDone;

    @Unique
    private MultiBufferSource desgraciamon$getBufferSource() {
        if (!desgraciamon$bufferLookupDone) {
            try {
                Field f = this.getClass().getDeclaredField("buffer");
                f.setAccessible(true);
                desgraciamon$bufferField = f;
            } catch (Throwable ignored) {
                desgraciamon$bufferField = null;
            }
            desgraciamon$bufferLookupDone = true;
        }
        Field f = desgraciamon$bufferField;
        if (f == null) return null;
        try {
            return (MultiBufferSource) f.get(this);
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Inject(method = "accept", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void desgraciamon$renderServerEmojiInEmojiful(int positionInCurrentSequence, Style style, int codePoint, CallbackInfoReturnable<Boolean> cir) {
        ResourceLocation tex = ServerAssetsClientState.getEmojiTextureForCodepoint(codePoint);
        if (tex == null) return;

        MultiBufferSource bufferSource = desgraciamon$getBufferSource();
        if (!this.dropShadow && bufferSource != null) {
            RenderType renderType = this.seeThrough ? RenderType.textSeeThrough(tex) : RenderType.text(tex);
            VertexConsumer vc = bufferSource.getBuffer(renderType);
            int alpha = Math.max(0, Math.min(255, (int) (this.a * 255.0F)));
            Style animatedStyle = PrismTextClient.animateStyle(style);
            TextColor textColor = animatedStyle.getColor();
            int r = 255;
            int g = 255;
            int b = 255;
            if (textColor != null) {
                int rgb = textColor.getValue();
                r = (rgb >> 16) & 0xFF;
                g = (rgb >> 8) & 0xFF;
                b = rgb & 0xFF;
            }
            float x0 = this.x;
            float y0 = this.y - 0.5F;
            float size = 8.5F;
            vc.addVertex(this.matrix, x0, y0, 0.0F).setColor(r, g, b, alpha).setUv(0.0F, 0.0F).setLight(this.packedLight);
            vc.addVertex(this.matrix, x0, y0 + size, 0.0F).setColor(r, g, b, alpha).setUv(0.0F, 1.0F).setLight(this.packedLight);
            vc.addVertex(this.matrix, x0 + size, y0 + size, 0.0F).setColor(r, g, b, alpha).setUv(1.0F, 1.0F).setLight(this.packedLight);
            vc.addVertex(this.matrix, x0 + size, y0, 0.0F).setColor(r, g, b, alpha).setUv(1.0F, 0.0F).setLight(this.packedLight);
        }

        this.x += 9.0F;
        cir.setReturnValue(true);
    }
}
