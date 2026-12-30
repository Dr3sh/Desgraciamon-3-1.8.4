package com.desgraciamon.afk

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking

/** Client-side bridge that notifies the server of battle UI interactions with a 2s throttle. */
object AfkBattleClientBridge {
    private const val THROTTLE_MS = 2_000L
    private var lastSentMs: Long = 0L

    @JvmStatic
    fun notifyBattleInteraction() {
        val now = System.currentTimeMillis()
        if (now - lastSentMs < THROTTLE_MS) return
        if (ClientPlayNetworking.canSend(AfkBattleActivityPayload.TYPE)) {
            lastSentMs = now
            ClientPlayNetworking.send(AfkBattleActivityPayload)
        }
    }
}
