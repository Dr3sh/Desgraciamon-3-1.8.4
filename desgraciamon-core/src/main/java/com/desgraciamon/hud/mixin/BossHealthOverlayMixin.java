package com.desgraciamon.hud.mixin;

import com.desgraciamon.events.TimedEventsClient;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.client.gui.components.LerpingBossEvent;
import net.minecraft.world.BossEvent;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

@Mixin(BossHealthOverlay.class)
public abstract class BossHealthOverlayMixin {
    @Unique
    private static final Pattern DESGRACIAMON$TIME_PATTERN = Pattern.compile(".*\\d{2}:\\d{2}:\\d{2}.*");

    @Shadow
    @Final
    Map<UUID, LerpingBossEvent> events;

    @Unique
    private final Map<UUID, LerpingBossEvent> desgraciamon$hiddenEvents = new LinkedHashMap<>();

    @Inject(method = "render", at = @At("HEAD"))
    private void desgraciamon$hideLegendaryBossBarDuringEvent(GuiGraphics guiGraphics, CallbackInfo ci) {
        desgraciamon$hiddenEvents.clear();
        if (!TimedEventsClient.isEventActive() || this.events.isEmpty()) {
            return;
        }
        var iter = this.events.entrySet().iterator();
        while (iter.hasNext()) {
            Map.Entry<UUID, LerpingBossEvent> entry = iter.next();
            LerpingBossEvent bossEvent = entry.getValue();
            if (desgraciamon$isLegendaryCooldownBar(bossEvent)) {
                desgraciamon$hiddenEvents.put(entry.getKey(), bossEvent);
                iter.remove();
            }
        }
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void desgraciamon$restoreLegendaryBossBar(GuiGraphics guiGraphics, CallbackInfo ci) {
        if (!desgraciamon$hiddenEvents.isEmpty()) {
            this.events.putAll(desgraciamon$hiddenEvents);
            desgraciamon$hiddenEvents.clear();
        }
    }

    @Unique
    private static boolean desgraciamon$isLegendaryCooldownBar(LerpingBossEvent event) {
        if (event == null) return false;
        if (event.getColor() != BossEvent.BossBarColor.BLUE || event.getOverlay() != BossEvent.BossBarOverlay.PROGRESS) {
            return false;
        }
        String text = event.getName() != null ? event.getName().getString().toLowerCase() : "";
        return text.contains("cooldown")
            || text.contains("legend")
            || DESGRACIAMON$TIME_PATTERN.matcher(text).matches();
    }
}
