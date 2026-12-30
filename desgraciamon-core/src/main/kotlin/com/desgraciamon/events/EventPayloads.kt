package com.desgraciamon.events

import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.ResourceLocation

data class EventSyncPayload(
    val active: Boolean,
    val hudLabel: String,
    val progress: Int,
    val targetAmount: Int,
    val remainingMs: Long,
    val totalDurationMs: Long,
    val colorHex: String,
    val completedByPlayer: Boolean
) : CustomPacketPayload {

    override fun type(): CustomPacketPayload.Type<EventSyncPayload> = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<EventSyncPayload>(
            ResourceLocation.fromNamespaceAndPath("desgraciamon_core", "timed_event_sync")
        )

        val CODEC: StreamCodec<FriendlyByteBuf, EventSyncPayload> = StreamCodec.of(
            { buf, payload ->
                buf.writeBoolean(payload.active)
                buf.writeUtf(payload.hudLabel)
                buf.writeVarInt(payload.progress)
                buf.writeVarInt(payload.targetAmount)
                buf.writeLong(payload.remainingMs)
                buf.writeLong(payload.totalDurationMs)
                buf.writeUtf(payload.colorHex)
                buf.writeBoolean(payload.completedByPlayer)
            },
            { buf ->
                EventSyncPayload(
                    active = buf.readBoolean(),
                    hudLabel = buf.readUtf(),
                    progress = buf.readVarInt(),
                    targetAmount = buf.readVarInt(),
                    remainingMs = buf.readLong(),
                    totalDurationMs = buf.readLong(),
                    colorHex = buf.readUtf(),
                    completedByPlayer = buf.readBoolean()
                )
            }
        )

        fun inactive(colorHex: String = "#FF9900"): EventSyncPayload = EventSyncPayload(
            active = false,
            hudLabel = "",
            progress = 0,
            targetAmount = 0,
            remainingMs = 0L,
            totalDurationMs = 0L,
            colorHex = colorHex,
            completedByPlayer = false
        )
    }
}

data class EventNoticePayload(
    val noticeId: String,
    val title: String,
    val body: String,
    val colorHex: String,
    val durationSeconds: Int
) : CustomPacketPayload {

    override fun type(): CustomPacketPayload.Type<EventNoticePayload> = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<EventNoticePayload>(
            ResourceLocation.fromNamespaceAndPath("desgraciamon_core", "timed_event_notice")
        )

        val CODEC: StreamCodec<FriendlyByteBuf, EventNoticePayload> = StreamCodec.of(
            { buf, payload ->
                buf.writeUtf(payload.noticeId, 128)
                buf.writeUtf(payload.title, 256)
                buf.writeUtf(payload.body, 4096)
                buf.writeUtf(payload.colorHex, 16)
                buf.writeVarInt(payload.durationSeconds)
            },
            { buf ->
                EventNoticePayload(
                    noticeId = buf.readUtf(128),
                    title = buf.readUtf(256),
                    body = buf.readUtf(4096),
                    colorHex = buf.readUtf(16),
                    durationSeconds = buf.readVarInt()
                )
            }
        )
    }
}
