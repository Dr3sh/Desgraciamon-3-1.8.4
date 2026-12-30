package com.desgraciamon.events

import com.desgraciamon.announcements.Announcement
import com.desgraciamon.announcements.HudNoticeQueue
import net.fabricmc.api.ClientModInitializer
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.sounds.SoundEvents
import kotlin.math.sin

class TimedEventsClient : ClientModInitializer {

    override fun onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(EventSyncPayload.TYPE) { payload, context ->
            context.client().execute {
                val prev = currentState
                val now = System.nanoTime()

                val isSameActiveEvent = prev.active && payload.active && prev.hudLabel == payload.hudLabel
                val progressed = isSameActiveEvent && payload.progress > prev.progress

                currentState = payload
                localDeadlineNanos = if (payload.active && payload.remainingMs > 0L) {
                    now + (payload.remainingMs * 1_000_000L)
                } else {
                    0L
                }

                if (progressed) {
                    progressBounceStartNanos = now
                    if (now - lastGreenFlashNanos >= FLASH_COOLDOWN_NANOS) {
                        greenFlashStartNanos = now
                        lastGreenFlashNanos = now
                        runCatching {
                            context.client().soundManager.play(
                                SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.15f, 0.75f)
                            )
                        }
                    }
                } else if (!payload.active) {
                    progressBounceStartNanos = 0L
                }
            }
        }

        ClientPlayNetworking.registerGlobalReceiver(EventNoticePayload.TYPE) { payload, context ->
            context.client().execute {
                HudNoticeQueue.enqueueOrReplace(
                    Announcement(
                        id = payload.noticeId,
                        title = payload.title,
                        body = payload.body,
                        color = payload.colorHex,
                        bodyColor = payload.colorHex,
                        showInChat = false,
                        showInHud = true,
                        hudDurationSeconds = payload.durationSeconds
                    ),
                    replacePrefix = "timed_event_"
                )
            }
        }

        ClientPlayConnectionEvents.DISCONNECT.register { _, _ ->
            currentState = EventSyncPayload.inactive()
            localDeadlineNanos = 0L
            greenFlashStartNanos = 0L
            lastGreenFlashNanos = 0L
            progressBounceStartNanos = 0L
        }

        HudRenderCallback.EVENT.register { guiGraphics, _ ->
            renderGreenFlashOverlay(guiGraphics)
            renderTimerHud(guiGraphics)
        }
    }

    private fun renderGreenFlashOverlay(guiGraphics: GuiGraphics) {
        val startNanos = greenFlashStartNanos
        if (startNanos <= 0L) return

        val elapsedSec = (System.nanoTime() - startNanos) / 1_000_000_000.0f
        if (elapsedSec < 0f || elapsedSec >= FLASH_TOTAL_SEC) {
            greenFlashStartNanos = 0L
            return
        }

        val mc = Minecraft.getInstance()
        if (mc.options.hideGui) return

        // Fade-in 0.1s (0 -> 0.60), Hold 0.1s (0.60), Fade-out 0.2s (0.60 -> 0)
        val alpha = when {
            elapsedSec < FLASH_FADE_IN_SEC -> FLASH_MAX_ALPHA * (elapsedSec / FLASH_FADE_IN_SEC)
            elapsedSec < FLASH_FADE_IN_SEC + FLASH_HOLD_SEC -> FLASH_MAX_ALPHA
            else -> {
                val outT = (elapsedSec - FLASH_FADE_IN_SEC - FLASH_HOLD_SEC) / FLASH_FADE_OUT_SEC
                FLASH_MAX_ALPHA * (1.0f - outT).coerceIn(0f, 1f)
            }
        }
        val alphaByte = (alpha * 255f).toInt().coerceIn(0, 255)
        if (alphaByte <= 0) return

        val color = (alphaByte shl 24) or 0x22C55E
        guiGraphics.fill(0, 0, guiGraphics.guiWidth(), guiGraphics.guiHeight(), color)
    }

    private fun renderTimerHud(guiGraphics: GuiGraphics) {
        val state = currentState
        if (!state.active) return

        val remainingNanos = localDeadlineNanos - System.nanoTime()
        if (remainingNanos <= 0L) return

        val mc = Minecraft.getInstance()
        if (mc.options.hideGui) return

        val remainingMs = remainingNanos / 1_000_000L
        val totalSeconds = (remainingMs + 999L) / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        val timerText = "%02d:%02d:%02d".format(hours, minutes, seconds)

        val screenW = guiGraphics.guiWidth().coerceAtLeast(160)
        val screenH = guiGraphics.guiHeight().coerceAtLeast(120)
        val centerX = screenW / 2
        val topY = (screenH * 0.02f).toInt().coerceIn(5, 12)

        val baseTimerScale = when {
            screenW < 360 || screenH < 210 -> 0.90f
            screenW >= 640 -> 1.15f
            else -> 1.0f
        }
        val baseSubScale = (baseTimerScale * 0.85f).coerceAtLeast(0.75f)

        val timeRatio = if (state.totalDurationMs > 0L) {
            (remainingMs.toFloat() / state.totalDurationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            1f
        }

        val nowSec = System.nanoTime() / 1_000_000_000.0
        val baseRgb = parseHexRgb(state.colorHex, 0xFF9900)
        val (timerColor, pulseScale) = when {
            timeRatio <= 0.20f -> {
                val pulse = 1.0f + 0.13f * ((sin(nowSec * 8.0) + 1.0) * 0.5).toFloat()
                0xFFFF3B30.toInt() to pulse
            }
            timeRatio <= 0.50f -> 0xFFFACC15.toInt() to 1.0f
            else -> (0xFF000000.toInt() or baseRgb) to 1.0f
        }
        val effectiveTimerScale = baseTimerScale * pulseScale

        val font = mc.font
        val timerWidth = font.width(timerText)
        guiGraphics.pose().pushPose()
        guiGraphics.pose().translate(centerX.toFloat(), topY.toFloat(), 0f)
        guiGraphics.pose().scale(effectiveTimerScale, effectiveTimerScale, 1f)
        guiGraphics.drawString(font, timerText, -timerWidth / 2, 0, timerColor, true)
        guiGraphics.pose().popPose()

        val progressText = if (state.completedByPlayer) {
            "${state.hudLabel} (Completado)"
        } else {
            "${state.hudLabel}: ${state.progress}/${state.targetAmount}"
        }
        val maxTextWidth = (screenW * 0.45f).toInt().coerceAtLeast(120)
        val clippedProgress = if (kotlin.math.ceil(font.width(progressText) * baseSubScale) > maxTextWidth) {
            font.plainSubstrByWidth(progressText, (maxTextWidth / baseSubScale).toInt().coerceAtLeast(40))
        } else {
            progressText
        }

        // Animación de rebote y color verde en el texto del objetivo al progresar
        var bounceFactor = 1.0f
        var subColor = if (state.completedByPlayer) 0xFF4ADE80.toInt() else 0xFFE5ECE8.toInt()
        val bounceStart = progressBounceStartNanos
        if (bounceStart > 0L) {
            val bounceElapsed = (System.nanoTime() - bounceStart) / 1_000_000_000.0f
            if (bounceElapsed in 0f..BOUNCE_DURATION_SEC) {
                val t = bounceElapsed / BOUNCE_DURATION_SEC
                val wave = sin(t * Math.PI).toFloat().coerceAtLeast(0f)
                bounceFactor = 1.0f + 0.28f * wave
                if (!state.completedByPlayer) {
                    subColor = lerpColor(0xFFE5ECE8.toInt(), 0xFF4ADE80.toInt(), wave)
                }
            } else {
                progressBounceStartNanos = 0L
            }
        }

        val effectiveSubScale = baseSubScale * bounceFactor
        val subY = topY + kotlin.math.ceil(font.lineHeight * baseTimerScale * 1.13f).toInt() + 2
        val subWidth = font.width(clippedProgress)

        guiGraphics.pose().pushPose()
        guiGraphics.pose().translate(centerX.toFloat(), subY.toFloat(), 0f)
        guiGraphics.pose().scale(effectiveSubScale, effectiveSubScale, 1f)
        guiGraphics.drawString(font, clippedProgress, -subWidth / 2, 0, subColor, true)
        guiGraphics.pose().popPose()
    }

    companion object {
        private const val FLASH_FADE_IN_SEC = 0.1f
        private const val FLASH_HOLD_SEC = 0.1f
        private const val FLASH_FADE_OUT_SEC = 0.2f
        private const val FLASH_TOTAL_SEC = FLASH_FADE_IN_SEC + FLASH_HOLD_SEC + FLASH_FADE_OUT_SEC
        private const val FLASH_MAX_ALPHA = 0.60f
        private const val FLASH_COOLDOWN_NANOS = 600_000_000L
        private const val BOUNCE_DURATION_SEC = 0.55f

        @Volatile
        private var currentState: EventSyncPayload = EventSyncPayload.inactive()

        @Volatile
        private var localDeadlineNanos: Long = 0L

        @Volatile
        private var greenFlashStartNanos: Long = 0L

        @Volatile
        private var lastGreenFlashNanos: Long = 0L

        @Volatile
        private var progressBounceStartNanos: Long = 0L

        @JvmStatic
        fun isEventActive(): Boolean {
            val state = currentState
            return state.active && System.nanoTime() < localDeadlineNanos
        }

        private fun parseHexRgb(rawHex: String?, fallback: Int): Int {
            val clean = rawHex?.trim()?.removePrefix("#") ?: return fallback
            return runCatching { clean.toInt(16) and 0xFFFFFF }.getOrDefault(fallback)
        }

        private fun lerpColor(fromArgb: Int, toArgb: Int, t: Float): Int {
            val clamped = t.coerceIn(0f, 1f)
            val r1 = (fromArgb shr 16) and 0xFF
            val g1 = (fromArgb shr 8) and 0xFF
            val b1 = fromArgb and 0xFF
            val r2 = (toArgb shr 16) and 0xFF
            val g2 = (toArgb shr 8) and 0xFF
            val b2 = toArgb and 0xFF
            val r = (r1 + (r2 - r1) * clamped).toInt().coerceIn(0, 255)
            val g = (g1 + (g2 - g1) * clamped).toInt().coerceIn(0, 255)
            val b = (b1 + (b2 - b1) * clamped).toInt().coerceIn(0, 255)
            return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
    }
}
