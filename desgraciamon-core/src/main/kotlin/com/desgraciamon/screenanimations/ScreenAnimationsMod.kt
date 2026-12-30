package com.desgraciamon.screenanimations

import net.fabricmc.api.ModInitializer
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking
import net.minecraft.commands.Commands
import net.minecraft.commands.arguments.EntityArgument
import net.minecraft.network.chat.Component
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import org.slf4j.LoggerFactory
import java.nio.file.Path
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class ScreenAnimationsMod : ModInitializer {
    override fun onInitialize() {
        PayloadTypeRegistry.playS2C().register(AnimationTransferStartPayload.TYPE, AnimationTransferStartPayload.CODEC)
        PayloadTypeRegistry.playS2C().register(AnimationTransferChunkPayload.TYPE, AnimationTransferChunkPayload.CODEC)
        PayloadTypeRegistry.playS2C().register(AnimationStopPayload.TYPE, AnimationStopPayload.CODEC)
        PayloadTypeRegistry.playS2C().register(AnimationPlayTriggerPayload.TYPE, AnimationPlayTriggerPayload.CODEC)
        PayloadTypeRegistry.playS2C().register(AnimationPlayInstantPayload.TYPE, AnimationPlayInstantPayload.CODEC)
        PayloadTypeRegistry.playS2C().register(AnimationPreparePayload.TYPE, AnimationPreparePayload.CODEC)
        PayloadTypeRegistry.playS2C().register(AnimationClearCachePayload.TYPE, AnimationClearCachePayload.CODEC)
        PayloadTypeRegistry.playS2C().register(AnimationReloadConfigPayload.TYPE, AnimationReloadConfigPayload.CODEC)

        PayloadTypeRegistry.playC2S().register(AnimationReadyPayload.TYPE, AnimationReadyPayload.CODEC)

        val share = net.fabricmc.loader.api.FabricLoader.getInstance().objectShare
        share.put(
            "desgraciamon:play_animation_sync",
            java.util.function.Consumer<Array<Any>> { args ->
                if (args.size < 7) return@Consumer
                val server = args[0] as? MinecraftServer ?: return@Consumer
                @Suppress("UNCHECKED_CAST")
                val targets = (args[1] as? Collection<ServerPlayer>)?.toList() ?: return@Consumer
                val animName = args[2] as? String ?: return@Consumer
                val fitMode = (args[3] as? String)?.trim().orEmpty()
                val startServerMs = (args[4] as? Number)?.toLong() ?: 0L
                val serverNowMs = (args[5] as? Number)?.toLong() ?: System.currentTimeMillis()
                val syncKey = args[6] as? String ?: ""
                playSynchronized(server, targets, animName, fitMode, startServerMs, serverNowMs, syncKey)
            }
        )
        share.put(
            "desgraciamon:cancel_animations_for_players",
            java.util.function.Consumer<List<ServerPlayer>> { targets ->
                ScreenAnimationStorage.cancelFor(targets)
                targets.forEach { player ->
                    if (ServerPlayNetworking.canSend(player, AnimationStopPayload.TYPE)) {
                        ServerPlayNetworking.send(player, AnimationStopPayload)
                    }
                }
            }
        )
        share.put(
            "desgraciamon:prewarm_animations_for_players",
            java.util.function.Consumer<Array<Any>> { args ->
                if (args.size < 3) return@Consumer
                val server = args[0] as? MinecraftServer ?: return@Consumer
                @Suppress("UNCHECKED_CAST")
                val targets = (args[1] as? Collection<ServerPlayer>)?.toList() ?: return@Consumer
                @Suppress("UNCHECKED_CAST")
                val names = (args[2] as? Collection<*>)?.mapNotNull { it as? String }?.distinct() ?: return@Consumer
                for (animName in names) {
                    val uncached = targets.filter { !ScreenAnimationStorage.isPlayerPrewarmed(it.uuid, animName) }
                    if (uncached.isEmpty()) continue
                    val anim = runCatching { ScreenAnimationStorage.load(animName) }.getOrNull() ?: continue
                    if (anim.isVideo) {
                        uncached.forEach { ScreenAnimationStorage.markPrewarmed(it.uuid, anim.name) }
                    } else {
                        ScreenAnimationStorage.send(server, uncached, anim, prewarmOnly = true)
                    }
                }
            }
        )

        ServerLifecycleEvents.SERVER_STARTED.register { server ->
            ScreenAnimationStorage.ensureCreated()
            ScreenAnimationStorage.syncRemoteOnServer(server)
        }

        ServerPlayConnectionEvents.JOIN.register { handler, _, server ->
            ScreenAnimationStorage.onPlayerJoin(server, handler.player)
        }
        net.fabricmc.fabric.api.networking.v1.S2CPlayChannelEvents.REGISTER.register { handler, _, _, types ->
            if (types.contains(AnimationReloadConfigPayload.TYPE.id)) {
                ScreenAnimationStorage.syncConfigsToPlayer(handler.player)
            }
        }
        ServerPlayConnectionEvents.DISCONNECT.register { handler, server ->
            ScreenAnimationStorage.clearPrewarmedFor(handler.player.uuid)
            ScreenAnimationStorage.onPlayerDisconnect(server, handler.player.uuid)
        }

        ServerPlayNetworking.registerGlobalReceiver(AnimationReadyPayload.TYPE) { payload, context ->
            context.server().execute {
                ScreenAnimationStorage.onPlayerReady(context.server(), context.player().uuid, payload)
            }
        }

        ServerTickEvents.END_SERVER_TICK.register { server ->
            ScreenAnimationStorage.tick(server)
        }

        fun buildPlayBranch(literal: String) =
            Commands.literal(literal)
                .then(Commands.argument("nombre", com.mojang.brigadier.arguments.StringArgumentType.word())
                    .suggests { _, builder ->
                        net.minecraft.commands.SharedSuggestionProvider.suggest(ScreenAnimationStorage.listAnimations(), builder)
                    }
                    .executes { context ->
                        play(
                            context.source,
                            context.source.server.playerList.players,
                            com.mojang.brigadier.arguments.StringArgumentType.getString(context, "nombre")
                        )
                    }
                    .then(Commands.argument("jugadores", EntityArgument.players())
                        .executes { context ->
                            play(
                                context.source,
                                EntityArgument.getPlayers(context, "jugadores").toList(),
                                com.mojang.brigadier.arguments.StringArgumentType.getString(context, "nombre")
                            )
                        }
                        .then(Commands.argument("modo", com.mojang.brigadier.arguments.StringArgumentType.word())
                            .suggests { _, builder ->
                                net.minecraft.commands.SharedSuggestionProvider.suggest(listOf("rellenar", "ajustar"), builder)
                            }
                            .executes { context ->
                                play(
                                    context.source,
                                    EntityArgument.getPlayers(context, "jugadores").toList(),
                                    com.mojang.brigadier.arguments.StringArgumentType.getString(context, "nombre"),
                                    com.mojang.brigadier.arguments.StringArgumentType.getString(context, "modo")
                                )
                            }
                        )
                    )
                )

        CommandRegistrationCallback.EVENT.register { dispatcher, _, _ ->
            dispatcher.register(
                Commands.literal("animacion")
                    .requires { com.desgraciamon.badges.AdminAuth.isAdminSource(it) }
                    .then(buildPlayBranch("reproducir"))
                    .then(Commands.literal("precargar")
                        .then(Commands.argument("nombre", com.mojang.brigadier.arguments.StringArgumentType.word())
                            .suggests { _, builder ->
                                net.minecraft.commands.SharedSuggestionProvider.suggest(ScreenAnimationStorage.listAnimations(), builder)
                            }
                            .executes { context ->
                                prewarm(
                                    context.source,
                                    context.source.server.playerList.players,
                                    com.mojang.brigadier.arguments.StringArgumentType.getString(context, "nombre")
                                )
                            }
                            .then(Commands.argument("jugadores", EntityArgument.players())
                                .executes { context ->
                                    prewarm(
                                        context.source,
                                        EntityArgument.getPlayers(context, "jugadores").toList(),
                                        com.mojang.brigadier.arguments.StringArgumentType.getString(context, "nombre")
                                    )
                                }
                            )
                        )
                    )
                    .then(Commands.literal("limpiar_cache")
                        .executes { context ->
                            clearCache(context.source, context.source.server.playerList.players)
                        }
                        .then(Commands.argument("jugadores", EntityArgument.players())
                            .executes { context ->
                                clearCache(context.source, EntityArgument.getPlayers(context, "jugadores").toList())
                            }
                        )
                    )
                    .then(Commands.literal("detener")
                        .executes { context ->
                            stop(context.source, context.source.server.playerList.players)
                        }
                        .then(Commands.argument("jugadores", EntityArgument.players())
                            .executes { context ->
                                stop(context.source, EntityArgument.getPlayers(context, "jugadores").toList())
                            }
                        )
                    )
                    .then(Commands.literal("lista").executes { context ->
                        val names = ScreenAnimationStorage.listAnimations()
                        context.source.sendSuccess({
                            Component.literal(if (names.isEmpty()) "No hay animaciones disponibles." else "Animaciones: ${names.joinToString(", ")}")
                        }, false)
                        1
                    })
                    .then(Commands.literal("sincronizar")
                        .executes { context ->
                            syncAndReloadForPlayers(context.source, context.source.server.playerList.players, "__sync_github__")
                        }
                        .then(Commands.argument("jugadores", EntityArgument.players())
                            .executes { context ->
                                syncAndReloadForPlayers(context.source, EntityArgument.getPlayers(context, "jugadores").toList(), "__sync_github__")
                            }
                        )
                    )
                    .then(Commands.literal("recargar")
                        .executes { context ->
                            reloadAnimationConfigs(context.source, null)
                        }
                        .then(Commands.argument("nombre", com.mojang.brigadier.arguments.StringArgumentType.word())
                            .suggests { _, builder ->
                                net.minecraft.commands.SharedSuggestionProvider.suggest(ScreenAnimationStorage.listAnimations(), builder)
                            }
                            .executes { context ->
                                reloadAnimationConfigs(
                                    context.source,
                                    com.mojang.brigadier.arguments.StringArgumentType.getString(context, "nombre")
                                )
                            }
                        )
                    )
            )
        }
    }

    private fun syncAndReloadForPlayers(
        source: net.minecraft.commands.CommandSourceStack,
        targets: List<ServerPlayer>,
        mode: String
    ): Int {
        ScreenAnimationStorage.ensureCreated()
        ScreenAnimationStorage.syncRemoteOnServer(source.server)
        val payload = AnimationClearCachePayload(mode)
        var notified = 0
        targets.distinctBy { it.uuid }.forEach { player ->
            ScreenAnimationStorage.clearPrewarmedFor(player.uuid)
            if (ServerPlayNetworking.canSend(player, AnimationClearCachePayload.TYPE)) {
                ServerPlayNetworking.send(player, payload)
                notified++
            }
        }
        val actionLabel = if (mode == "__sync_github__") {
            "Sincronizacion desde GitHub y recarga de animaciones enviada"
        } else {
            "Recarga de animaciones locales y remotas enviada"
        }
        source.sendSuccess({
            Component.literal("[Animaciones] $actionLabel en el servidor y para $notified jugador(es) conectados.")
        }, true)
        return 1
    }

    private fun reloadAnimationConfigs(
        source: net.minecraft.commands.CommandSourceStack,
        targetName: String?
    ): Int {
        val players = source.server.playerList.players.toList()
        if (targetName != null) {
            val cfg = runCatching { ScreenAnimationStorage.loadConfigMetadata(targetName) }
                .onFailure {
                    source.sendFailure(Component.literal(it.message ?: "No se pudo recargar la configuracion de '$targetName'."))
                }
                .getOrNull() ?: return 0

            val payload = AnimationReloadConfigPayload(
                animationName = targetName,
                fps = cfg.fps,
                scale = cfg.scale,
                fitMode = cfg.fit,
                soundsJson = cfg.soundsJson
            )
            var sent = 0
            for (player in players) {
                if (ServerPlayNetworking.canSend(player, AnimationReloadConfigPayload.TYPE)) {
                    ServerPlayNetworking.send(player, payload)
                    sent++
                }
            }
            source.sendSuccess({
                Component.literal("[Animaciones] Configuracion de '$targetName' recargada (fps=${cfg.fps}, scale=${cfg.scale}, fit=${cfg.fit}) para $sent jugador(es).")
            }, true)
            return 1
        }

        val names = ScreenAnimationStorage.listAnimations()
        var reloaded = 0
        for (name in names) {
            val cfg = runCatching { ScreenAnimationStorage.loadConfigMetadata(name) }.getOrNull() ?: continue
            val payload = AnimationReloadConfigPayload(
                animationName = name,
                fps = cfg.fps,
                scale = cfg.scale,
                fitMode = cfg.fit,
                soundsJson = cfg.soundsJson
            )
            for (player in players) {
                if (ServerPlayNetworking.canSend(player, AnimationReloadConfigPayload.TYPE)) {
                    ServerPlayNetworking.send(player, payload)
                }
            }
            reloaded++
        }
        if (reloaded == 0) {
            for (player in players) {
                if (ServerPlayNetworking.canSend(player, AnimationReloadConfigPayload.TYPE)) {
                    ServerPlayNetworking.send(player, AnimationReloadConfigPayload())
                }
            }
        }
        source.sendSuccess({
            Component.literal("[Animaciones] Recargada la configuracion .json de $reloaded animacion(es) para ${players.size} jugador(es) conectado(s).")
        }, true)
        return 1
    }

    private fun play(
        source: net.minecraft.commands.CommandSourceStack,
        targets: List<ServerPlayer>,
        name: String,
        overrideFit: String? = null
    ): Int {
        val eligibleTargets = targets.distinctBy { it.uuid }
        val effectiveFit = ScreenAnimationStorage.normalizeFitMode(overrideFit ?: "rellenar")
        if (name.startsWith("http://", ignoreCase = true) || name.startsWith("https://", ignoreCase = true)) {
            val count = ScreenAnimationStorage.beginPrepareBarrier(
                source.server, eligibleTargets, "stream", effectiveFit, 1.0f, name.trim()
            )
            source.sendSuccess({ Component.literal("Stream directo sincronizado (esperando confirmación de $count jugador(es)). (modo: $effectiveFit)") }, false)
            return count
        }

        val remoteUrl = ScreenAnimationStorage.remoteStreamUrl(name)
        if (remoteUrl != null && ScreenAnimationStorage.isVideoUrl(remoteUrl)) {
            val cfg = runCatching { ScreenAnimationStorage.loadConfigMetadata(name, overrideFit) }.getOrNull()
            val cfgFit = cfg?.fit ?: effectiveFit
            val cfgScale = cfg?.scale ?: 1.0f
            val count = ScreenAnimationStorage.beginPrepareBarrier(
                source.server, eligibleTargets, name, cfgFit, cfgScale, remoteUrl
            )
            source.sendSuccess({
                Component.literal("Animacion '$name' (streaming sincronizado GitHub) preparando para $count jugador(es). (modo: $cfgFit)")
            }, false)
            return count
        }

        val loadedResult = runCatching { ScreenAnimationStorage.load(name, overrideFit) }
        val animation = loadedResult.getOrNull()
        if (animation == null) {
            if (eligibleTargets.isNotEmpty() && ScreenAnimationStorage.isRemoteOrPrewarmed(name, eligibleTargets)) {
                val cfg = runCatching { ScreenAnimationStorage.loadConfigMetadata(name, overrideFit) }.getOrNull()
                val resolvedFit = cfg?.fit ?: effectiveFit
                val resolvedScale = cfg?.scale ?: 1.0f
                val count = ScreenAnimationStorage.beginPrepareBarrier(
                    source.server, eligibleTargets, name, resolvedFit, resolvedScale, remoteUrl.orEmpty()
                )
                source.sendSuccess({
                    Component.literal("Animacion '$name' sincronizada para $count jugador(es). (modo: $resolvedFit, escala: $resolvedScale)")
                }, false)
                return count
            }
            source.sendFailure(Component.literal(loadedResult.exceptionOrNull()?.message ?: "No se pudo cargar la animacion."))
            return 0
        }

        if (animation.isVideo) {
            val count = ScreenAnimationStorage.beginPrepareBarrier(
                source.server, eligibleTargets, animation.name, animation.fit, animation.scale, remoteUrl.orEmpty()
            )
            source.sendSuccess({
                Component.literal("Animacion MP4 '${animation.name}' preparando sincronización para $count jugador(es). (modo: ${animation.fit})")
            }, false)
            return count
        }

        val (instantTargets, streamTargets) = eligibleTargets.partition {
            ScreenAnimationStorage.isPlayerPrewarmed(it.uuid, animation.name)
        }

        var count = 0
        if (streamTargets.isEmpty()) {
            count = ScreenAnimationStorage.beginPrepareBarrier(
                source.server, instantTargets, animation.name, animation.fit, animation.scale, ""
            )
        } else {
            val instantPayload = if (instantTargets.isNotEmpty()) {
                AnimationPlayInstantPayload(animation.name, animation.fit, animation.scale)
            } else null
            count += ScreenAnimationStorage.send(
                source.server,
                streamTargets,
                animation,
                prewarmOnly = false,
                instantSyncTargets = instantTargets.map { it.uuid }.toSet(),
                instantSyncPayload = instantPayload
            )
            count += instantTargets.size
        }

        val instantMsg = if (instantTargets.isNotEmpty()) " (${instantTargets.size} en caché lista)" else ""
        val summary = "Animacion '${animation.name}' sincronizada para $count jugador(es)$instantMsg. (${animation.frameCount} frames a ${animation.fps} FPS, modo: ${animation.fit})"
        source.sendSuccess({ Component.literal(summary) }, false)
        return count
    }

    private fun playSynchronized(
        server: MinecraftServer,
        targets: List<ServerPlayer>,
        name: String,
        overrideFit: String,
        startServerMs: Long,
        serverNowMs: Long,
        syncKey: String
    ): Int {
        val eligibleTargets = targets.distinctBy { it.uuid }
        if (eligibleTargets.isEmpty()) return 0
        val normalizedOverrideFit = overrideFit.trim().ifBlank { null }
        val effectiveFit = ScreenAnimationStorage.normalizeFitMode(normalizedOverrideFit ?: "rellenar")

        if (name.startsWith("http://", ignoreCase = true) || name.startsWith("https://", ignoreCase = true)) {
            val payload = AnimationPlayInstantPayload("stream", effectiveFit, 1.0f, name.trim(), startServerMs, serverNowMs, syncKey)
            var count = 0
            for (p in eligibleTargets) {
                if (ServerPlayNetworking.canSend(p, AnimationPlayInstantPayload.TYPE)) {
                    ServerPlayNetworking.send(p, payload)
                    count++
                }
            }
            return count
        }

        val remoteUrl = ScreenAnimationStorage.remoteStreamUrl(name)
        if (remoteUrl != null && ScreenAnimationStorage.isVideoUrl(remoteUrl)) {
            val cfg = runCatching { ScreenAnimationStorage.loadConfigMetadata(name, normalizedOverrideFit) }.getOrNull()
            val payload = AnimationPlayInstantPayload(
                name,
                cfg?.fit ?: effectiveFit,
                cfg?.scale ?: 1.0f,
                remoteUrl,
                startServerMs,
                serverNowMs,
                syncKey
            )
            var count = 0
            for (p in eligibleTargets) {
                if (ServerPlayNetworking.canSend(p, AnimationPlayInstantPayload.TYPE)) {
                    ServerPlayNetworking.send(p, payload)
                    count++
                }
            }
            return count
        }

        val animation = runCatching { ScreenAnimationStorage.load(name, normalizedOverrideFit) }.getOrNull()
        if (animation == null) {
            if (ScreenAnimationStorage.isRemoteOrPrewarmed(name, eligibleTargets)) {
                val cfg = runCatching { ScreenAnimationStorage.loadConfigMetadata(name, normalizedOverrideFit) }.getOrNull()
                val payload = AnimationPlayInstantPayload(
                    name,
                    cfg?.fit ?: effectiveFit,
                    cfg?.scale ?: 1.0f,
                    remoteUrl.orEmpty(),
                    startServerMs,
                    serverNowMs,
                    syncKey
                )
                var count = 0
                for (p in eligibleTargets) {
                    if (ServerPlayNetworking.canSend(p, AnimationPlayInstantPayload.TYPE)) {
                        ServerPlayNetworking.send(p, payload)
                        count++
                    }
                }
                return count
            }
            return 0
        }

        val (instantTargets, streamTargets) = eligibleTargets.partition {
            ScreenAnimationStorage.isPlayerPrewarmed(it.uuid, animation.name)
        }
        var count = 0
        val instantPayload = AnimationPlayInstantPayload(
            animation.name, animation.fit, animation.scale, remoteUrl.orEmpty(), startServerMs, serverNowMs, syncKey
        )
        if (streamTargets.isEmpty() || animation.isVideo) {
            for (p in eligibleTargets) {
                if (ServerPlayNetworking.canSend(p, AnimationPlayInstantPayload.TYPE)) {
                    ServerPlayNetworking.send(p, instantPayload)
                    count++
                }
            }
        } else {
            count += ScreenAnimationStorage.send(
                server,
                streamTargets,
                animation,
                prewarmOnly = false,
                instantSyncTargets = instantTargets.map { it.uuid }.toSet(),
                instantSyncPayload = instantPayload,
                syncKey = syncKey,
                scheduledStartServerMs = startServerMs
            )
            count += instantTargets.size
        }
        return count
    }

    private fun prewarm(
        source: net.minecraft.commands.CommandSourceStack,
        targets: List<ServerPlayer>,
        name: String,
        overrideFit: String? = null
    ): Int = runCatching { ScreenAnimationStorage.load(name, overrideFit) }
        .onFailure { source.sendFailure(Component.literal(it.message ?: "No se pudo cargar la animación.")) }
        .getOrNull()?.let { animation ->
            val sent = ScreenAnimationStorage.send(source.server, targets, animation, prewarmOnly = true)
            source.sendSuccess({ Component.literal("§a[Animaciones] Precalentando '${animation.name}' en memoria para $sent jugador(es)... Al reproducirse aparecerá al instante.") }, false)
            if (sent == 0) 0 else sent
        } ?: 0

    private fun clearCache(source: net.minecraft.commands.CommandSourceStack, targets: List<ServerPlayer>): Int {
        val payload = AnimationClearCachePayload("")
        targets.forEach { player ->
            ScreenAnimationStorage.clearPrewarmedFor(player.uuid)
            if (ServerPlayNetworking.canSend(player, AnimationClearCachePayload.TYPE)) {
                ServerPlayNetworking.send(player, payload)
            }
        }
        source.sendSuccess({ Component.literal("§a[Animaciones] Memoria y caché de texturas liberadas para ${targets.size} jugador(es).") }, false)
        return targets.size
    }

    private fun stop(source: net.minecraft.commands.CommandSourceStack, targets: List<ServerPlayer>): Int {
        ScreenAnimationStorage.cancelFor(targets)
        targets.forEach { player ->
            if (ServerPlayNetworking.canSend(player, AnimationStopPayload.TYPE)) {
                ServerPlayNetworking.send(player, AnimationStopPayload)
            }
        }
        source.sendSuccess({ Component.literal("Animación detenida para ${targets.size} jugador(es).") }, false)
        return targets.size
    }

    companion object {
        const val MOD_ID = "desgraciamon4_screen_animations"
        internal val logger = LoggerFactory.getLogger(MOD_ID)
    }
}

internal data class PreparedAnimation(
    val name: String,
    val fps: Int,
    val scale: Float,
    val fit: String,
    val soundsJson: String,
    val frameCount: Int,
    val archive: ByteArray,
    val isVideo: Boolean = false
)

data class SoundCue(
    var sound: String = "",
    var frame: Int = 0,
    var volume: Float = 1.0f,
    var pitch: Float = 1.0f
)

internal data class ServerAnimationSession(
    val transferId: UUID,
    val animationName: String,
    val targetUuids: Set<UUID>,
    val archive: ByteArray,
    val chunkSize: Int,
    val chunkCount: Int,
    val prewarmOnly: Boolean = false,
    var nextChunkIndex: Int = 0,
    val readyUuids: MutableSet<UUID> = mutableSetOf(),
    val expiresAt: Long = System.currentTimeMillis() + 60_000L,
    val instantSyncTargets: Set<UUID> = emptySet(),
    val instantSyncPayload: AnimationPlayInstantPayload? = null,
    val syncKey: String = "",
    val scheduledStartServerMs: Long = 0L
)

internal data class SyncPrepareSession(
    val syncId: UUID,
    val animationName: String,
    val fitMode: String,
    val scale: Float,
    val streamUrl: String,
    val targetUuids: MutableSet<UUID>,
    val readyUuids: MutableSet<UUID> = ConcurrentHashMap.newKeySet(),
    val expiresAt: Long = System.currentTimeMillis() + 6_000L,
    val syncKey: String = ""
)

data class AnimationDefinition(
    var fps: Int = 30,
    var scale: Float? = null,
    var fit: String? = null,
    var modo: String? = null,
    var sound: String? = null,
    var soundVolume: Float = 1.0f,
    var soundPitch: Float = 1.0f,
    var soundFrame: Int = 0,
    var sounds: List<SoundCue>? = null,
    var precalentar: Boolean = false,
    var preload: Boolean = false,
    var precargar: Boolean = false
)

internal object ScreenAnimationStorage {
    private val gson = com.google.gson.GsonBuilder().setPrettyPrinting().create()
    private const val MAX_FRAMES = 1000
    private const val MAX_FRAME_BYTES = 8 * 1024 * 1024
    private const val MAX_ARCHIVE_BYTES = 128 * 1024 * 1024
    private const val MAX_DIMENSION = 4096
    private const val MAX_TOTAL_PIXELS = 600_000_000L
    private val namePattern = Regex("[a-z0-9_-]{1,32}")

    private val activeSessions = ConcurrentHashMap<UUID, ServerAnimationSession>()
    private val syncPrepareSessions = ConcurrentHashMap<UUID, SyncPrepareSession>()
    private val prewarmedPlayers = ConcurrentHashMap<String, MutableSet<UUID>>()
    private val remoteAnimationNames = ConcurrentHashMap.newKeySet<String>()
    private val remoteAnimationUrls = ConcurrentHashMap<String, String>()
    internal val remoteIoLock = Any()
    private val remoteSyncExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "ScreenAnimations-ServerSync").apply { isDaemon = true }
    }
    private val httpClient = java.net.http.HttpClient.newBuilder()
        .connectTimeout(java.time.Duration.ofSeconds(10))
        .followRedirects(java.net.http.HttpClient.Redirect.NORMAL)
        .build()

    private const val DEFAULT_REMOTE_MANIFEST_URL =
        "https://raw.githubusercontent.com/Dr3sh/desgraciamon-assets/main/animations/manifest.json"

    private data class ServerRemoteConfig(
        var enabled: Boolean = true,
        var manifestUrl: String = DEFAULT_REMOTE_MANIFEST_URL,
        var autoSyncOnJoin: Boolean = true
    )

    private data class ServerManifestEntry(
        var name: String = "",
        var url: String = "",
        var hash: String = "",
        var sizeBytes: Long = 0L
    )

    private data class ServerRemoteManifest(
        var version: Int = 1,
        var animations: List<ServerManifestEntry> = emptyList()
    )

    private data class ServerCacheState(
        var downloadedAnimations: MutableMap<String, String> = mutableMapOf()
    )

    fun isPlayerPrewarmed(playerUuid: UUID, animName: String): Boolean {
        return prewarmedPlayers[animName]?.contains(playerUuid) == true
    }

    fun isRemoteOrPrewarmed(name: String, targets: List<ServerPlayer>): Boolean {
        return remoteAnimationNames.contains(name) || targets.any { isPlayerPrewarmed(it.uuid, name) }
    }

    fun remoteStreamUrl(name: String): String? = remoteAnimationUrls[name]

    fun markPrewarmed(playerUuid: UUID, animName: String) {
        prewarmedPlayers.computeIfAbsent(animName) { ConcurrentHashMap.newKeySet() }.add(playerUuid)
    }

    fun clearPrewarmedFor(playerUuid: UUID) {
        prewarmedPlayers.values.forEach { it.remove(playerUuid) }
    }

    fun clearAllPrewarmed() {
        prewarmedPlayers.clear()
    }

    private fun withCacheBuster(url: String): String {
        val sep = if (url.contains("?")) "&" else "?"
        return "${url}${sep}cb=${System.currentTimeMillis()}"
    }

    fun syncRemoteOnServer(server: MinecraftServer? = null) {
        remoteSyncExecutor.execute {
            runCatching {
                synchronized(remoteIoLock) {
                    val baseDir = net.fabricmc.loader.api.FabricLoader.getInstance().configDir
                        .resolve(ScreenAnimationsMod.MOD_ID)
                    java.nio.file.Files.createDirectories(baseDir)
                    val remoteFile = baseDir.resolve("remote.json")
                    val cfg = if (java.nio.file.Files.isRegularFile(remoteFile)) {
                        java.nio.file.Files.newBufferedReader(remoteFile).use {
                            gson.fromJson(it, ServerRemoteConfig::class.java)
                        } ?: ServerRemoteConfig()
                    } else {
                        ServerRemoteConfig().also { java.nio.file.Files.writeString(remoteFile, gson.toJson(it)) }
                    }
                    if (cfg.manifestUrl.isBlank() || cfg.manifestUrl.contains("usuario/repo")) {
                        cfg.manifestUrl = DEFAULT_REMOTE_MANIFEST_URL
                        java.nio.file.Files.writeString(remoteFile, gson.toJson(cfg))
                    }
                    val manifestUrl = cfg.manifestUrl.trim()
                    if (!cfg.enabled || manifestUrl.isBlank()) return@synchronized

                    val request = java.net.http.HttpRequest.newBuilder()
                        .uri(java.net.URI.create(withCacheBuster(manifestUrl)))
                        .timeout(java.time.Duration.ofSeconds(15))
                        .header("User-Agent", "DesgraciaMon4-ScreenAnimations/1.0")
                        .header("Cache-Control", "no-cache, no-store")
                        .header("Pragma", "no-cache")
                        .GET()
                        .build()
                    val response = httpClient.send(request, java.net.http.HttpResponse.BodyHandlers.ofString())
                    if (response.statusCode() !in 200..299) {
                        ScreenAnimationsMod.logger.warn("[ServerRemoteSync] HTTP ${response.statusCode()} al consultar manifest")
                        return@synchronized
                    }

                    val manifest = gson.fromJson(response.body(), ServerRemoteManifest::class.java) ?: ServerRemoteManifest()
                    val remoteEntries = manifest.animations.filter { it.name.isNotBlank() && it.url.isNotBlank() && namePattern.matches(it.name) }
                    remoteAnimationNames.clear()
                    remoteAnimationUrls.clear()
                    remoteEntries.forEach {
                        remoteAnimationNames.add(it.name)
                        remoteAnimationUrls[it.name] = it.url.trim()
                    }

                    val cacheFile = baseDir.resolve("remote_cache.json")
                    val cacheState = if (java.nio.file.Files.isRegularFile(cacheFile)) {
                        runCatching {
                            java.nio.file.Files.newBufferedReader(cacheFile).use { gson.fromJson(it, ServerCacheState::class.java) }
                        }.getOrNull() ?: ServerCacheState()
                    } else ServerCacheState()

                    val animDir = animationPath()
                    java.nio.file.Files.createDirectories(animDir)
                    val remoteNamesSet = remoteEntries.map { it.name }.toSet()

                    for (oldName in cacheState.downloadedAnimations.keys.toList()) {
                        if (!remoteNamesSet.contains(oldName)) {
                            val oldFolder = animDir.resolve(oldName)
                            if (java.nio.file.Files.exists(oldFolder)) {
                                java.nio.file.Files.walk(oldFolder)
                                    .sorted(Comparator.reverseOrder())
                                    .forEach { java.nio.file.Files.deleteIfExists(it) }
                            }
                            cacheState.downloadedAnimations.remove(oldName)
                        }
                    }

                    for (entry in remoteEntries) {
                        if (isVideoUrl(entry.url)) {
                            // MP4/WebM from GitHub use direct WaterMedia HTTP streaming as primary method
                            continue
                        }
                        val targetFolder = animDir.resolve(entry.name)
                        val hasConfig = java.nio.file.Files.isRegularFile(targetFolder.resolve("animation.json"))
                        val hasMp4 = findVideoFile(entry.name) != null
                        val hasAnimImg = findAnimatedImageFile(entry.name) != null
                        val cachedHash = cacheState.downloadedAnimations[entry.name]
                        if ((hasConfig || hasMp4 || hasAnimImg) && cachedHash == entry.hash) {
                            continue
                        }
                        runCatching {
                            val assetReq = java.net.http.HttpRequest.newBuilder()
                                .uri(java.net.URI.create(withCacheBuster(entry.url)))
                                .timeout(java.time.Duration.ofSeconds(60))
                                .header("User-Agent", "DesgraciaMon4-ScreenAnimations/1.0")
                                .header("Cache-Control", "no-cache, no-store")
                                .header("Pragma", "no-cache")
                                .GET()
                                .build()
                            val assetResp = httpClient.send(assetReq, java.net.http.HttpResponse.BodyHandlers.ofInputStream())
                            if (assetResp.statusCode() !in 200..299) {
                                ScreenAnimationsMod.logger.warn("[ServerRemoteSync] HTTP ${assetResp.statusCode()} al descargar '${entry.name}'")
                                return@runCatching
                            }
                            val bytes = java.io.BufferedInputStream(assetResp.body()).use { it.readAllBytes() }
                            if (java.nio.file.Files.exists(targetFolder)) {
                                java.nio.file.Files.walk(targetFolder)
                                    .sorted(Comparator.reverseOrder())
                                    .forEach { java.nio.file.Files.deleteIfExists(it) }
                            }
                            java.nio.file.Files.createDirectories(targetFolder)

                            val ext = cleanUrlExt(entry.url)
                            val isZipHeader = bytes.size >= 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()
                            val detectedVideoExt = when {
                                ext in VIDEO_EXTENSIONS -> ext
                                !isZipHeader && isMp4Bytes(bytes, bytes.size) -> "mp4"
                                !isZipHeader && isWebmBytes(bytes, bytes.size) -> "webm"
                                else -> null
                            }
                            val detectedAnimExt = when {
                                ext in ANIM_IMAGE_EXTENSIONS -> ext
                                !isZipHeader && isWebpBytes(bytes, bytes.size) -> "webp"
                                !isZipHeader && isGifBytes(bytes, bytes.size) -> "gif"
                                !isZipHeader && isPngBytes(bytes, bytes.size) -> "apng"
                                else -> null
                            }
                            if (detectedVideoExt != null) {
                                java.nio.file.Files.write(targetFolder.resolve("video.$detectedVideoExt"), bytes)
                                writeDefaultSettingsIfMissing(targetFolder)
                            } else if (detectedAnimExt != null) {
                                java.nio.file.Files.write(targetFolder.resolve("animation.$detectedAnimExt"), bytes)
                                writeDefaultSettingsIfMissing(targetFolder)
                            } else {
                                java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(bytes)).use { zis ->
                                    while (true) {
                                        val zipEntry = zis.nextEntry ?: break
                                        if (!zipEntry.isDirectory) {
                                            val outFile = targetFolder.resolve(zipEntry.name).normalize()
                                            if (outFile.startsWith(targetFolder)) {
                                                java.nio.file.Files.createDirectories(outFile.parent)
                                                java.nio.file.Files.write(outFile, zis.readBytes())
                                            }
                                        }
                                        zis.closeEntry()
                                    }
                                }
                                if (findVideoFile(entry.name) != null || findAnimatedImageFile(entry.name) != null) {
                                    writeDefaultSettingsIfMissing(targetFolder)
                                }
                            }
                            cacheState.downloadedAnimations[entry.name] = entry.hash
                            java.nio.file.Files.writeString(cacheFile, gson.toJson(cacheState))
                            ScreenAnimationsMod.logger.info("[ServerRemoteSync] Sincronizada animacion '${entry.name}' en servidor.")
                        }.onFailure { err ->
                            ScreenAnimationsMod.logger.warn("[ServerRemoteSync] Error descargando '${entry.name}': ${err.message}")
                        }
                    }
                    java.nio.file.Files.writeString(cacheFile, gson.toJson(cacheState))
                }
            }.onFailure { err ->
                ScreenAnimationsMod.logger.warn("[ServerRemoteSync] Error en sincronizacion remota: ${err.message}")
            }
        }
    }

    private val VIDEO_EXTENSIONS = setOf("mp4", "webm", "mov")
    private val ANIM_IMAGE_EXTENSIONS = setOf("webp", "apng", "gif")

    private fun cleanUrlExt(url: String): String =
        url.substringBefore('?').substringBefore('#').substringAfterLast('.', "").lowercase()

    fun isVideoUrl(url: String): Boolean = cleanUrlExt(url) in VIDEO_EXTENSIONS

    private fun isMp4Bytes(bytes: ByteArray, len: Int): Boolean =
        len >= 8 && bytes[4] == 'f'.code.toByte() && bytes[5] == 't'.code.toByte() && bytes[6] == 'y'.code.toByte() && bytes[7] == 'p'.code.toByte()

    private fun isWebmBytes(bytes: ByteArray, len: Int): Boolean =
        len >= 4 && bytes[0] == 0x1A.toByte() && bytes[1] == 0x45.toByte() && bytes[2] == 0xDF.toByte() && bytes[3] == 0xA3.toByte()

    private fun isWebpBytes(bytes: ByteArray, len: Int): Boolean =
        len >= 12 && bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() && bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() && bytes[10] == 'B'.code.toByte() && bytes[11] == 'P'.code.toByte()

    private fun isGifBytes(bytes: ByteArray, len: Int): Boolean =
        len >= 6 && bytes[0] == 'G'.code.toByte() && bytes[1] == 'I'.code.toByte() && bytes[2] == 'F'.code.toByte() && bytes[3] == '8'.code.toByte() &&
            (bytes[4] == '7'.code.toByte() || bytes[4] == '9'.code.toByte()) && bytes[5] == 'a'.code.toByte()

    private fun isPngBytes(bytes: ByteArray, len: Int): Boolean =
        len >= 8 && bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() && bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()

    private fun writeDefaultSettingsIfMissing(folder: Path) {
        val settingsFile = folder.resolve("animation.json")
        if (!java.nio.file.Files.exists(settingsFile)) {
            java.nio.file.Files.writeString(
                settingsFile,
                "{\n  \"fps\": 30,\n  \"scale\": 1.0,\n  \"fit\": \"rellenar\",\n  \"preload\": true\n}\n"
            )
        }
    }

    fun syncConfigsToPlayer(player: ServerPlayer) {
        if (!ServerPlayNetworking.canSend(player, AnimationReloadConfigPayload.TYPE)) return
        for (name in listAnimations()) {
            val cfg = runCatching { loadConfigMetadata(name) }.getOrNull() ?: continue
            ServerPlayNetworking.send(
                player,
                AnimationReloadConfigPayload(name, cfg.fps, cfg.scale, cfg.fit, cfg.soundsJson)
            )
        }
    }

    fun onPlayerJoin(server: MinecraftServer, player: ServerPlayer) {
        val names = listAnimations()
        for (name in names) {
            runCatching {
                val folder = animationPath().resolve(name)
                val settingsFile = folder.resolve("animation.json")
                val hasMp4 = findVideoFile(name) != null
                val hasAnimImg = findAnimatedImageFile(name) != null
                if (java.nio.file.Files.isRegularFile(settingsFile)) {
                    val def = java.nio.file.Files.newBufferedReader(settingsFile).use { gson.fromJson(it, AnimationDefinition::class.java) }
                    if (def?.precalentar == true || def?.preload == true || def?.precargar == true || hasMp4 || hasAnimImg) {
                        val anim = load(name)
                        if (anim.isVideo) {
                            // Las animaciones MP4/WebM se sincronizan desde GitHub/caché local sin enviar el video por red al entrar
                            markPrewarmed(player.uuid, anim.name)
                        } else {
                            send(server, listOf(player), anim, prewarmOnly = true)
                        }
                    }
                    // Sincronizar siempre la metadata (fps, scale, fit, sounds) desde el animation.json del servidor
                    val cfg = runCatching { loadConfigMetadata(name) }.getOrNull()
                    if (cfg != null && ServerPlayNetworking.canSend(player, AnimationReloadConfigPayload.TYPE)) {
                        ServerPlayNetworking.send(
                            player,
                            AnimationReloadConfigPayload(name, cfg.fps, cfg.scale, cfg.fit, cfg.soundsJson)
                        )
                    }
                } else if (hasMp4) {
                    markPrewarmed(player.uuid, name)
                } else if (hasAnimImg) {
                    val anim = load(name)
                    send(server, listOf(player), anim, prewarmOnly = true)
                }
            }
        }
    }

    private fun findByExtensions(name: String, preferredStem: String, extensions: Set<String>): Path? {
        val root = animationPath()
        val folder = root.resolve(name).normalize()
        if (folder.startsWith(root) && java.nio.file.Files.isDirectory(folder)) {
            for (ext in extensions) {
                val preferred = folder.resolve("$preferredStem.$ext")
                if (java.nio.file.Files.isRegularFile(preferred)) return preferred
            }
            java.nio.file.Files.list(folder).use { paths ->
                val found = paths.filter {
                    java.nio.file.Files.isRegularFile(it) &&
                        it.fileName.toString().substringAfterLast('.', "").lowercase() in extensions
                }
                    .sorted()
                    .findFirst()
                    .orElse(null)
                if (found != null) return found
            }
        }
        for (ext in extensions) {
            val direct = root.resolve("$name.$ext").normalize()
            if (direct.startsWith(root) && java.nio.file.Files.isRegularFile(direct)) {
                return direct
            }
        }
        return null
    }

    private fun findVideoFile(name: String): Path? = findByExtensions(name, "video", VIDEO_EXTENSIONS)

    private fun findAnimatedImageFile(name: String): Path? = findByExtensions(name, "animation", ANIM_IMAGE_EXTENSIONS)

    fun animationPath(): Path = net.fabricmc.loader.api.FabricLoader.getInstance().configDir
        .resolve(ScreenAnimationsMod.MOD_ID)
        .resolve("animations")

    fun ensureCreated() {
        runCatching {
            val root = animationPath()
            java.nio.file.Files.createDirectories(root)
            val readme = root.resolve("README.txt")
            if (java.nio.file.Files.notExists(readme)) {
                java.nio.file.Files.writeString(
                    readme,
                    "Create one folder per animation, for example animations/welcome/.\n" +
                        "Inside it add animation.json and frame_000.png, frame_001.png, ...\n\n" +
                        "Optional audio:\n" +
                        "- Drop sound.ogg or audio.ogg directly in the folder for custom audio!\n" +
                        "- Or specify Minecraft/mod sound IDs in animation.json.\n\n" +
                        "animation.json example:\n" +
                        "{\n" +
                        "  \"fps\": 30,\n" +
                        "  \"scale\": 1.0,\n" +
                        "  \"fit\": \"rellenar\",\n" +
                        "  \"sound\": \"minecraft:entity.ender_dragon.growl\",\n" +
                        "  \"soundVolume\": 1.0,\n" +
                        "  \"soundPitch\": 1.0\n" +
                        "}\n\n" +
                        "Modos de ajuste ('fit' o 'modo'):\n" +
                        "- 'rellenar' o 'cover': Cubre el 100% de la pantalla adaptándose a cualquier resolución sin bordes negros.\n" +
                        "- 'ajustar' o 'contain': Ajusta la imagen dentro de los límites de la pantalla manteniendo proporción.\n" +
                        "- 'fill' o 'estirar': Estira la imagen para cubrir la pantalla exactamente.\n\n" +
                        "Supports frames 800x800 and higher (up to 4096x4096). All frames must have equal dimensions.\n" +
                        "Animations automatically scale and center to the player's screen without repeating or tiling.\n" +
                        "Use /animacion reproducir <nombre> [jugadores] [modo], or /animacion detener [@a].\n"
                )
            }
        }.onFailure { ScreenAnimationsMod.logger.error("Could not create screen animation directory", it) }
    }

    fun listAnimations(): List<String> {
        ensureCreated()
        return runCatching {
            val found = sortedSetOf<String>()
            found.addAll(remoteAnimationNames)
            java.nio.file.Files.list(animationPath()).use { paths ->
                paths.forEach { entry ->
                    val fileName = entry.fileName.toString()
                    if (java.nio.file.Files.isDirectory(entry) && namePattern.matches(fileName)) {
                        found.add(fileName)
                    } else if (java.nio.file.Files.isRegularFile(entry)) {
                        val ext = fileName.substringAfterLast('.', "").lowercase()
                        if (ext in VIDEO_EXTENSIONS || ext in ANIM_IMAGE_EXTENSIONS) {
                            val base = fileName.substringBeforeLast('.')
                            if (namePattern.matches(base)) found.add(base)
                        }
                    }
                }
            }
            found.toList()
        }.getOrDefault(remoteAnimationNames.sorted())
    }

    fun normalizeFitMode(rawFit: String): String {
        return when (rawFit.lowercase().trim()) {
            "rellenar", "cover", "fill_screen", "pantalla_completa", "fullscreen" -> "rellenar"
            "fill", "stretch", "estirar" -> "fill"
            "ajustar", "contain", "fit" -> "contain"
            else -> "contain"
        }
    }

    internal data class AnimationConfigMetadata(
        val fps: Int,
        val scale: Float,
        val fit: String,
        val soundsJson: String
    )

    fun loadConfigMetadata(name: String, overrideFit: String? = null): AnimationConfigMetadata {
        require(namePattern.matches(name)) { "Nombre invalido. Usa letras minusculas, numeros, guion o guion bajo." }
        ensureCreated()
        val folder = animationPath().resolve(name).normalize()
        val videoFile = findVideoFile(name)
        val animImageFile = if (videoFile == null) findAnimatedImageFile(name) else null
        val isRemote = remoteAnimationNames.contains(name)
        val hasFolder = folder.startsWith(animationPath()) && java.nio.file.Files.isDirectory(folder)
        require(hasFolder || videoFile != null || animImageFile != null || isRemote) { "No existe la animacion '$name'." }
        val settingsFile = if (hasFolder) folder.resolve("animation.json") else animationPath().resolve("$name.json")
        if (videoFile == null && animImageFile == null && !isRemote) {
            require(java.nio.file.Files.isRegularFile(settingsFile)) { "Falta animation.json en la carpeta '$name'." }
        }
        val settings = if (java.nio.file.Files.isRegularFile(settingsFile)) {
            java.nio.file.Files.newBufferedReader(settingsFile).use { gson.fromJson(it, AnimationDefinition::class.java) ?: AnimationDefinition() }
        } else {
            AnimationDefinition(fps = 30, fit = "rellenar", preload = true)
        }
        require(settings.fps in 1..120) { "El FPS debe estar entre 1 y 120." }
        val rawFit = (overrideFit ?: settings.fit ?: settings.modo ?: if (videoFile != null || animImageFile != null || isRemote) "rellenar" else "contain").lowercase().trim()
        val fit = normalizeFitMode(rawFit)
        val defaultScale = if (fit == "rellenar") 1.0f else (settings.scale ?: 1.0f)
        val scale = (settings.scale ?: defaultScale).coerceIn(0.05f, 2.0f)

        val soundCues = mutableListOf<SoundCue>()
        if (!settings.sound.isNullOrBlank()) {
            soundCues += SoundCue(
                sound = settings.sound!!.trim(),
                frame = settings.soundFrame.coerceAtLeast(0),
                volume = settings.soundVolume.coerceIn(0.0f, 2.0f),
                pitch = settings.soundPitch.coerceIn(0.1f, 2.0f)
            )
        }
        settings.sounds?.forEach { cue ->
            if (cue.sound.isNotBlank()) {
                soundCues += SoundCue(
                    sound = cue.sound.trim(),
                    frame = cue.frame.coerceAtLeast(0),
                    volume = cue.volume.coerceIn(0.0f, 2.0f),
                    pitch = cue.pitch.coerceIn(0.1f, 2.0f)
                )
            }
        }
        val soundsJson = if (soundCues.isNotEmpty()) gson.toJson(soundCues) else ""
        return AnimationConfigMetadata(settings.fps, scale, fit, soundsJson)
    }

    fun load(name: String, overrideFit: String? = null): PreparedAnimation {
        require(namePattern.matches(name)) { "Nombre invalido. Usa letras minusculas, numeros, guion o guion bajo." }
        ensureCreated()
        val folder = animationPath().resolve(name).normalize()
        val videoFile = findVideoFile(name)
        val animImageFile = if (videoFile == null) findAnimatedImageFile(name) else null
        val hasFolder = folder.startsWith(animationPath()) && java.nio.file.Files.isDirectory(folder)
        require(hasFolder || videoFile != null || animImageFile != null) { "No existe la animacion '$name'." }
        val settingsFile = if (hasFolder) folder.resolve("animation.json") else animationPath().resolve("$name.json")
        if (videoFile == null && animImageFile == null) {
            require(java.nio.file.Files.isRegularFile(settingsFile)) { "Falta animation.json en la carpeta '$name'." }
        }
        val settings = if (java.nio.file.Files.isRegularFile(settingsFile)) {
            java.nio.file.Files.newBufferedReader(settingsFile).use { gson.fromJson(it, AnimationDefinition::class.java) ?: AnimationDefinition() }
        } else {
            AnimationDefinition(fps = 30, fit = "rellenar", preload = true)
        }
        require(settings.fps in 1..120) { "El FPS debe estar entre 1 y 120." }
        val rawFit = (overrideFit ?: settings.fit ?: settings.modo ?: if (videoFile != null || animImageFile != null) "rellenar" else "contain").lowercase().trim()
        val fit = normalizeFitMode(rawFit)
        val defaultScale = if (fit == "rellenar") 1.0f else (settings.scale ?: 1.0f)
        val scale = (settings.scale ?: defaultScale).coerceIn(0.05f, 2.0f)

        val soundCues = mutableListOf<SoundCue>()
        if (!settings.sound.isNullOrBlank()) {
            soundCues += SoundCue(
                sound = settings.sound!!.trim(),
                frame = settings.soundFrame.coerceAtLeast(0),
                volume = settings.soundVolume.coerceIn(0.0f, 2.0f),
                pitch = settings.soundPitch.coerceIn(0.1f, 2.0f)
            )
        }
        settings.sounds?.forEach { cue ->
            if (cue.sound.isNotBlank()) {
                soundCues += SoundCue(
                    sound = cue.sound.trim(),
                    frame = cue.frame.coerceAtLeast(0),
                    volume = cue.volume.coerceIn(0.0f, 2.0f),
                    pitch = cue.pitch.coerceIn(0.1f, 2.0f)
                )
            }
        }
        val soundsJson = if (soundCues.isNotEmpty()) gson.toJson(soundCues) else ""

        val audioFile = if (hasFolder) {
            listOf("sound.ogg", "audio.ogg").map { folder.resolve(it) }.firstOrNull { java.nio.file.Files.isRegularFile(it) }
        } else null

        if (videoFile != null) {
            val archiveBytes = java.io.ByteArrayOutputStream()
            val videoBytes = java.nio.file.Files.readAllBytes(videoFile)
            require(videoBytes.size <= MAX_ARCHIVE_BYTES) { "El archivo de video supera el límite de 128 MB." }
            val ext = videoFile.fileName.toString().substringAfterLast('.', "mp4").lowercase()
            java.util.zip.ZipOutputStream(archiveBytes).use { zip ->
                if (audioFile != null) {
                    val audioBytes = java.nio.file.Files.readAllBytes(audioFile)
                    require(audioBytes.size <= 16 * 1024 * 1024) { "El archivo de audio supera los 16 MB." }
                    zip.putNextEntry(java.util.zip.ZipEntry("audio.ogg"))
                    zip.write(audioBytes)
                    zip.closeEntry()
                }
                zip.putNextEntry(java.util.zip.ZipEntry("video.$ext"))
                zip.write(videoBytes)
                zip.closeEntry()
            }
            val archive = archiveBytes.toByteArray()
            return PreparedAnimation(name, settings.fps, scale, fit, soundsJson, 0, archive, isVideo = true)
        }

        if (animImageFile != null) {
            val archiveBytes = java.io.ByteArrayOutputStream()
            val imgBytes = java.nio.file.Files.readAllBytes(animImageFile)
            require(imgBytes.size <= MAX_ARCHIVE_BYTES) { "El archivo animado supera el límite de 128 MB." }
            val ext = animImageFile.fileName.toString().substringAfterLast('.', "webp").lowercase()
            java.util.zip.ZipOutputStream(archiveBytes).use { zip ->
                if (audioFile != null) {
                    val audioBytes = java.nio.file.Files.readAllBytes(audioFile)
                    require(audioBytes.size <= 16 * 1024 * 1024) { "El archivo de audio supera los 16 MB." }
                    zip.putNextEntry(java.util.zip.ZipEntry("audio.ogg"))
                    zip.write(audioBytes)
                    zip.closeEntry()
                }
                zip.putNextEntry(java.util.zip.ZipEntry("animation.$ext"))
                zip.write(imgBytes)
                zip.closeEntry()
            }
            val archive = archiveBytes.toByteArray()
            return PreparedAnimation(name, settings.fps, scale, fit, soundsJson, 1, archive, isVideo = false)
        }

        val frames = java.nio.file.Files.list(folder).use { paths ->
            paths.filter { java.nio.file.Files.isRegularFile(it) && it.fileName.toString().matches(Regex("frame_\\d{3,6}\\.png")) }
                .sorted()
                .toList()
        }
        require(frames.isNotEmpty()) { "No se encontraron frames frame_000.png ni video.mp4." }
        require(frames.size <= MAX_FRAMES) { "La animación supera el límite de $MAX_FRAMES frames." }

        val archiveBytes = java.io.ByteArrayOutputStream()
        var totalPixels = 0L
        var expectedWidth = -1
        var expectedHeight = -1
        var rawBytes = 0L
        java.util.zip.ZipOutputStream(archiveBytes).use { zip ->
            if (audioFile != null) {
                val audioBytes = java.nio.file.Files.readAllBytes(audioFile)
                require(audioBytes.size <= 16 * 1024 * 1024) { "El archivo de audio supera los 16 MB." }
                rawBytes += audioBytes.size
                zip.putNextEntry(java.util.zip.ZipEntry("audio.ogg"))
                zip.write(audioBytes)
                zip.closeEntry()
            }

            frames.forEach { frame ->
                val bytes = java.nio.file.Files.readAllBytes(frame)
                require(bytes.size <= MAX_FRAME_BYTES) { "${frame.fileName} supera el máximo de 8 MB." }
                rawBytes += bytes.size
                require(rawBytes <= MAX_ARCHIVE_BYTES) { "La secuencia supera el límite total de 64 MB." }
                val image = javax.imageio.ImageIO.read(java.io.ByteArrayInputStream(bytes))
                    ?: throw IllegalArgumentException("${frame.fileName} no es un PNG válido.")
                try {
                    require(image.width in 1..MAX_DIMENSION && image.height in 1..MAX_DIMENSION) { "Cada frame debe medir como máximo ${MAX_DIMENSION}x$MAX_DIMENSION." }
                    if (expectedWidth < 0) {
                        expectedWidth = image.width
                        expectedHeight = image.height
                    }
                    require(image.width == expectedWidth && image.height == expectedHeight) { "Todos los frames deben tener las mismas dimensiones." }
                    totalPixels += image.width.toLong() * image.height
                    require(totalPixels <= MAX_TOTAL_PIXELS) { "La animación excede el límite de píxeles totales." }
                } finally {
                    image.flush()
                }
                zip.putNextEntry(java.util.zip.ZipEntry(frame.fileName.toString()))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        val archive = archiveBytes.toByteArray()
        require(archive.size <= MAX_ARCHIVE_BYTES) { "La secuencia comprimida supera el límite de 64 MB." }
        return PreparedAnimation(name, settings.fps, scale, fit, soundsJson, frames.size, archive)
    }

    fun send(
        server: MinecraftServer,
        targets: List<ServerPlayer>,
        animation: PreparedAnimation,
        prewarmOnly: Boolean = false,
        instantSyncTargets: Set<UUID> = emptySet(),
        instantSyncPayload: AnimationPlayInstantPayload? = null,
        syncKey: String = "",
        scheduledStartServerMs: Long = 0L
    ): Int {
        val eligibleTargets = targets.distinctBy { it.uuid }.filter { player ->
            ServerPlayNetworking.canSend(player, AnimationTransferStartPayload.TYPE) &&
            ServerPlayNetworking.canSend(player, AnimationTransferChunkPayload.TYPE)
        }
        if (eligibleTargets.isEmpty()) return 0

        val chunkSize = AnimationTransferChunkPayload.MAX_CHUNK_BYTES
        val chunkCount = (animation.archive.size + chunkSize - 1) / chunkSize
        val transferId = UUID.randomUUID()

        val session = ServerAnimationSession(
            transferId = transferId,
            animationName = animation.name,
            targetUuids = eligibleTargets.map { it.uuid }.toSet(),
            archive = animation.archive,
            chunkSize = chunkSize,
            chunkCount = chunkCount,
            prewarmOnly = prewarmOnly,
            instantSyncTargets = instantSyncTargets,
            instantSyncPayload = instantSyncPayload,
            syncKey = syncKey,
            scheduledStartServerMs = scheduledStartServerMs
        )
        activeSessions[transferId] = session

        val startPayload = AnimationTransferStartPayload(
            transferId,
            animation.name,
            animation.fps,
            animation.frameCount,
            chunkCount,
            animation.archive.size,
            animation.scale,
            animation.fit,
            animation.soundsJson,
            prewarmOnly
        )

        for (player in eligibleTargets) {
            ServerPlayNetworking.send(player, startPayload)
        }
        return eligibleTargets.size
    }

    fun beginPrepareBarrier(
        server: MinecraftServer,
        targets: List<ServerPlayer>,
        animationName: String,
        fitMode: String,
        scale: Float,
        streamUrl: String,
        syncKey: String = ""
    ): Int {
        val eligible = targets.distinctBy { it.uuid }.filter { player ->
            ServerPlayNetworking.canSend(player, AnimationPreparePayload.TYPE) &&
            ServerPlayNetworking.canSend(player, AnimationPlayInstantPayload.TYPE)
        }
        if (eligible.isEmpty()) return 0

        val syncId = UUID.randomUUID()
        val session = SyncPrepareSession(
            syncId = syncId,
            animationName = animationName,
            fitMode = fitMode,
            scale = scale,
            streamUrl = streamUrl,
            targetUuids = ConcurrentHashMap.newKeySet<UUID>().apply { eligible.forEach { add(it.uuid) } },
            syncKey = syncKey
        )
        syncPrepareSessions[syncId] = session

        val payload = AnimationPreparePayload(syncId, animationName, fitMode, scale, streamUrl)
        for (player in eligible) {
            ServerPlayNetworking.send(player, payload)
        }
        return eligible.size
    }

    private fun fireSyncPrepareSession(server: MinecraftServer, session: SyncPrepareSession) {
        val onlineTargets = session.targetUuids.mapNotNull { server.playerList.getPlayer(it) }
        if (onlineTargets.isEmpty()) return
        val now = System.currentTimeMillis()
        val leadMs = if (onlineTargets.size <= 1) 40L else 180L
        val startAt = now + leadMs
        val payload = AnimationPlayInstantPayload(
            animationName = session.animationName,
            fitMode = session.fitMode,
            scale = session.scale,
            streamUrl = session.streamUrl,
            startServerMs = startAt,
            serverNowMs = now,
            syncKey = session.syncKey
        )
        for (player in onlineTargets) {
            if (ServerPlayNetworking.canSend(player, AnimationPlayInstantPayload.TYPE)) {
                ServerPlayNetworking.send(player, payload)
            }
        }
    }

    fun onPlayerDisconnect(server: MinecraftServer, playerUuid: UUID) {
        for ((syncId, session) in syncPrepareSessions.entries) {
            if (session.targetUuids.remove(playerUuid)) {
                val online = session.targetUuids.filter { server.playerList.getPlayer(it) != null }.toSet()
                if (online.isEmpty()) {
                    syncPrepareSessions.remove(syncId)
                } else if (session.readyUuids.containsAll(online)) {
                    if (syncPrepareSessions.remove(syncId, session)) {
                        fireSyncPrepareSession(server, session)
                    }
                }
            }
        }
    }

    fun onPlayerReady(server: MinecraftServer, playerUuid: UUID, payload: AnimationReadyPayload) {
        val syncSession = syncPrepareSessions[payload.transferId]
        if (syncSession != null && syncSession.targetUuids.contains(playerUuid)) {
            syncSession.readyUuids.add(playerUuid)
            if (payload.prewarmed && payload.animationName.isNotBlank()) {
                markPrewarmed(playerUuid, payload.animationName)
            }
            val online = syncSession.targetUuids.filter { server.playerList.getPlayer(it) != null }.toSet()
            if (online.isNotEmpty() && syncSession.readyUuids.containsAll(online)) {
                if (syncPrepareSessions.remove(payload.transferId, syncSession)) {
                    fireSyncPrepareSession(server, syncSession)
                }
            }
            return
        }

        val session = activeSessions[payload.transferId]
        if (session != null && session.targetUuids.contains(playerUuid)) {
            session.readyUuids.add(playerUuid)
            if (payload.prewarmed) {
                markPrewarmed(playerUuid, session.animationName)
            }
            if (session.prewarmOnly || payload.prewarmed) {
                if (session.readyUuids.containsAll(session.targetUuids)) {
                    activeSessions.remove(session.transferId)
                }
            } else {
                checkAndTrigger(server, session)
            }
        } else if (payload.animationName.isNotBlank() && payload.prewarmed) {
            markPrewarmed(playerUuid, payload.animationName)
        }
    }

    fun tick(server: MinecraftServer) {
        val now = System.currentTimeMillis()
        if (syncPrepareSessions.isNotEmpty()) {
            val prepIter = syncPrepareSessions.entries.iterator()
            while (prepIter.hasNext()) {
                val entry = prepIter.next()
                val session = entry.value
                val online = session.targetUuids.filter { server.playerList.getPlayer(it) != null }.toSet()
                if (online.isEmpty()) {
                    prepIter.remove()
                } else if (session.readyUuids.containsAll(online) || now >= session.expiresAt) {
                    prepIter.remove()
                    fireSyncPrepareSession(server, session)
                }
            }
        }

        if (activeSessions.isEmpty()) return
        val iterator = activeSessions.values.iterator()
        while (iterator.hasNext()) {
            val session = iterator.next()
            val onlineTargets = session.targetUuids.mapNotNull { server.playerList.getPlayer(it) }
            if (onlineTargets.isEmpty()) {
                iterator.remove()
                continue
            }

            // Stream chunks progressively per tick
            if (session.nextChunkIndex < session.chunkCount) {
                // When pre-warming: 1 chunk per tick (256KB/tick = 5MB/s) - ZERO network lag!
                // When playing directly: 3 chunks per tick (768KB/tick = 15MB/s)
                val chunksThisTick = if (session.prewarmOnly) 1 else 3
                var sentThisTick = 0
                while (sentThisTick < chunksThisTick && session.nextChunkIndex < session.chunkCount) {
                    val index = session.nextChunkIndex
                    val start = index * session.chunkSize
                    val end = minOf(start + session.chunkSize, session.archive.size)
                    val chunkPayload = AnimationTransferChunkPayload(
                        session.transferId,
                        index,
                        session.archive.copyOfRange(start, end)
                    )
                    for (player in onlineTargets) {
                        ServerPlayNetworking.send(player, chunkPayload)
                    }
                    session.nextChunkIndex++
                    sentThisTick++
                }
            } else {
                if (session.readyUuids.containsAll(session.targetUuids) || now >= session.expiresAt) {
                    iterator.remove()
                    if (!session.prewarmOnly) {
                        triggerSession(server, session)
                    }
                }
            }
        }
    }

    private fun checkAndTrigger(server: MinecraftServer, session: ServerAnimationSession) {
        val onlineTargets = session.targetUuids.filter { server.playerList.getPlayer(it) != null }.toSet()
        if (onlineTargets.isNotEmpty() && session.readyUuids.containsAll(onlineTargets)) {
            activeSessions.remove(session.transferId)
            triggerSession(server, session)
        }
    }

    private fun triggerSession(server: MinecraftServer, session: ServerAnimationSession) {
        val now = System.currentTimeMillis()
        val startAt = if (session.scheduledStartServerMs > 0L) session.scheduledStartServerMs else (now + 180L)
        val payload = AnimationPlayTriggerPayload(session.transferId, startAt, now, session.syncKey)
        for (uuid in session.targetUuids) {
            val player = server.playerList.getPlayer(uuid) ?: continue
            if (ServerPlayNetworking.canSend(player, AnimationPlayTriggerPayload.TYPE)) {
                ServerPlayNetworking.send(player, payload)
            }
        }
        val instantPayload = session.instantSyncPayload
        if (instantPayload != null) {
            val syncedInstant = instantPayload.copy(
                startServerMs = if (instantPayload.startServerMs > 0L) instantPayload.startServerMs else startAt,
                serverNowMs = if (instantPayload.serverNowMs > 0L) instantPayload.serverNowMs else now,
                syncKey = instantPayload.syncKey.ifBlank { session.syncKey }
            )
            for (uuid in session.instantSyncTargets) {
                val player = server.playerList.getPlayer(uuid) ?: continue
                if (ServerPlayNetworking.canSend(player, AnimationPlayInstantPayload.TYPE)) {
                    ServerPlayNetworking.send(player, syncedInstant)
                }
            }
        }
    }

    fun cancelFor(targets: List<ServerPlayer>) {
        val targetSet = targets.map { it.uuid }.toSet()
        val iterator = activeSessions.values.iterator()
        while (iterator.hasNext()) {
            val session = iterator.next()
            if (session.targetUuids.any { targetSet.contains(it) }) {
                iterator.remove()
            }
        }
        val prepIter = syncPrepareSessions.values.iterator()
        while (prepIter.hasNext()) {
            val session = prepIter.next()
            if (session.targetUuids.any { targetSet.contains(it) }) {
                prepIter.remove()
            }
        }
    }
}
