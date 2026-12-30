package com.desgraciamon.afk

import com.cobblemon.mod.common.api.events.CobblemonEvents
import com.cobblemon.mod.common.battles.BattleRegistry
import com.desgraciamon.badges.RichText
import com.desgraciamon.customnames.CustomNamesMod
import com.desgraciamon.joinmessages.JoinMessagesMod
import com.google.gson.JsonParser
import com.mojang.authlib.GameProfile
import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.arguments.StringArgumentType
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands
import net.minecraft.commands.SharedSuggestionProvider
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.stats.Stats
import net.minecraft.world.level.storage.LevelResource
import org.slf4j.LoggerFactory
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.util.Properties
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.hypot

data object AfkBattleActivityPayload : CustomPacketPayload {
    override fun type() = TYPE

    val TYPE = CustomPacketPayload.Type<AfkBattleActivityPayload>(
        ResourceLocation.fromNamespaceAndPath("desgraciamon_core", "afk_battle_activity")
    )
    val CODEC: StreamCodec<RegistryFriendlyByteBuf, AfkBattleActivityPayload> =
        StreamCodec.unit(AfkBattleActivityPayload)
}

object AfkManager {
    private val LOGGER = LoggerFactory.getLogger("DesgraciamonAFK")
    private val configPath: Path = Path.of("config", "desgraciamon4-afk", "afk.properties")
    private val discordConfigPath: Path = Path.of("config", "discord_chat_mod-common.toml")
    private val httpClient: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(5))
        .build()
    private val discordExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "Desgraciamon-AFK-Discord").apply { isDaemon = true }
    }

    private data class AfkState(
        var x: Double,
        var y: Double,
        var z: Double,
        var yRot: Float,
        var xRot: Float,
        var lastActiveMs: Long,
        var isAfk: Boolean = false,
        var afkSinceMs: Long = 0L,
        var lastDisplayedMinutes: Long = -1L
    )

    private val states = ConcurrentHashMap<UUID, AfkState>()
    private var tickCounter = 0

    @Volatile var timeoutSeconds: Long = 300L
    @Volatile var afkMessageTemplate: String = "<color=#9E9E9E>{player} ahora está AFK.</color>"
    @Volatile var returnMessageTemplate: String = "<color=#68D391>{player} ya no está AFK.</color>"
    @Volatile var tablistFormat: String = "<color=#9E9E9E> AFK{time}</color>"
    @Volatile var discordEnabled: Boolean = true
    @Volatile var discordAfkTemplate: String = "💤 **{player}** ahora está AFK."
    @Volatile var discordReturnTemplate: String = "✅ **{player}** ya no está AFK."
    @Volatile private var cachedDiscordToken: String = ""
    @Volatile private var cachedDiscordChannelId: String = ""

    fun init() {
        loadConfig()

        ServerPlayConnectionEvents.JOIN.register { handler, _, _ ->
            val p = handler.player
            val now = System.currentTimeMillis()
            states[p.uuid] = AfkState(p.x, p.y, p.z, p.yRot, p.xRot, now)
        }

        ServerPlayConnectionEvents.DISCONNECT.register { handler, _ ->
            states.remove(handler.player.uuid)
        }

        ServerLifecycleEvents.SERVER_STOPPING.register {
            states.clear()
        }

        ServerTickEvents.END_SERVER_TICK.register { server ->
            tickCounter++
            if (tickCounter >= 20) {
                tickCounter = 0
                tickPlayers(server)
            }
        }

        CommandRegistrationCallback.EVENT.register { dispatcher, _, _ ->
            registerCommands(dispatcher)
        }

        PayloadTypeRegistry.playC2S().register(AfkBattleActivityPayload.TYPE, AfkBattleActivityPayload.CODEC)
        ServerPlayNetworking.registerGlobalReceiver(AfkBattleActivityPayload.TYPE) { _, ctx ->
            val server = ctx.server()
            val player = ctx.player()
            server.execute {
                if (BattleRegistry.getBattleByParticipatingPlayer(player) != null) {
                    markActive(server, player)
                }
            }
        }

        registerBattleActivityListeners()

        LOGGER.info("Desgraciamon AFK & /played inicializado (timeout=${timeoutSeconds}s).")
    }

    private fun registerBattleActivityListeners() {
        runCatching {
            CobblemonEvents.BATTLE_STARTED_POST.subscribe { event ->
                event.battle.players.forEach { p -> p.server?.let { s -> markActive(s, p) } }
            }
            CobblemonEvents.BATTLE_VICTORY.subscribe { event ->
                event.battle.players.forEach { p -> p.server?.let { s -> markActive(s, p) } }
            }
            CobblemonEvents.BATTLE_FLED.subscribe { event ->
                event.battle.players.forEach { p -> p.server?.let { s -> markActive(s, p) } }
            }
        }.onFailure { e ->
            LOGGER.warn("No se pudieron registrar los listeners de batalla para el sistema AFK", e)
        }
    }

    @JvmStatic
    fun isAfk(uuid: UUID): Boolean = states[uuid]?.isAfk == true

    @JvmStatic
    fun markActive(server: MinecraftServer, player: ServerPlayer) {
        if (!server.isSameThread) {
            server.execute { markActive(server, player) }
            return
        }
        val now = System.currentTimeMillis()
        val st = states.computeIfAbsent(player.uuid) {
            AfkState(player.x, player.y, player.z, player.yRot, player.xRot, now)
        }
        updatePositionAndActivity(server, player, st, now)
    }

    private fun updatePositionAndActivity(
        server: MinecraftServer,
        player: ServerPlayer,
        st: AfkState,
        now: Long
    ) {
        st.x = player.x
        st.y = player.y
        st.z = player.z
        st.yRot = player.yRot
        st.xRot = player.xRot
        st.lastActiveMs = now

        if (st.isAfk) {
            transitionAfk(server, player, st, afk = false, now = now)
        }
    }

    @JvmStatic
    fun onMovePlayerPacket(player: ServerPlayer, packet: ServerboundMovePlayerPacket) {
        val server = player.server ?: return
        if (!server.isSameThread) return
        val now = System.currentTimeMillis()
        val st = states.computeIfAbsent(player.uuid) {
            AfkState(player.x, player.y, player.z, player.yRot, player.xRot, now)
        }

        val hasRot = packet.hasRotation()
        val hasPos = packet.hasPosition()
        val newX = if (hasPos) packet.getX(player.x) else player.x
        val newY = if (hasPos) packet.getY(player.y) else player.y
        val newZ = if (hasPos) packet.getZ(player.z) else player.z
        val newYRot = if (hasRot) packet.getYRot(player.yRot) else player.yRot
        val newXRot = if (hasRot) packet.getXRot(player.xRot) else player.xRot

        // Vehicles (minecarts, boats, ridden entities): never clear AFK from passive movement
        if (player.isPassenger) {
            if (hasRot) {
                val dPitch = abs(newXRot - st.xRot)
                val dYaw = abs(wrapDegrees(newYRot - st.yRot))
                if (dPitch > 1.5f || dYaw > 12.0f) {
                    st.x = newX
                    st.y = newY
                    st.z = newZ
                    st.yRot = newYRot
                    st.xRot = newXRot
                    markActive(server, player)
                    return
                }
            }
            st.x = newX
            st.y = newY
            st.z = newZ
            st.yRot = newYRot
            st.xRot = newXRot
            return
        }

        // Camera rotation from mouse input (collisions/water/knockback never rotate the player's camera)
        if (hasRot) {
            val dYaw = abs(wrapDegrees(newYRot - st.yRot))
            val dPitch = abs(newXRot - st.xRot)
            if (dYaw > 0.8f || dPitch > 0.8f) {
                st.x = newX
                st.y = newY
                st.z = newZ
                st.yRot = newYRot
                st.xRot = newXRot
                markActive(server, player)
                return
            }
        }

        // Position-only packet: reject pushes from Pokemon/players, knockback, or water currents
        if (hasPos) {
            val horizDist = hypot(newX - st.x, newZ - st.z)
            val isExternallyPushed = player.hurtMarked || player.isInWater ||
                player.level().getEntities(player, player.boundingBox.inflate(if (st.isAfk) 0.65 else 0.35)).isNotEmpty()
            val threshold = if (st.isAfk) 1.2 else 0.35

            if (!isExternallyPushed && horizDist > threshold) {
                st.x = newX
                st.y = newY
                st.z = newZ
                st.yRot = newYRot
                st.xRot = newXRot
                markActive(server, player)
                return
            }

            // Silently sync pushed/drifted coordinates without clearing AFK or resetting timeout
            st.x = newX
            st.y = newY
            st.z = newZ
            if (hasRot) {
                st.yRot = newYRot
                st.xRot = newXRot
            }
        }
    }

    private fun wrapDegrees(deg: Float): Float {
        var d = deg % 360.0f
        if (d >= 180.0f) d -= 360.0f
        if (d < -180.0f) d += 360.0f
        return d
    }

    private fun transitionAfk(
        server: MinecraftServer,
        player: ServerPlayer,
        st: AfkState,
        afk: Boolean,
        now: Long
    ) {
        if (afk) {
            st.isAfk = true
            st.afkSinceMs = now
            st.lastDisplayedMinutes = 0L
            broadcastDisplayNameUpdate(server, player)
            if (afkMessageTemplate.isNotBlank()) {
                broadcastMessage(server, afkMessageTemplate, player)
            }
            sendDiscordAfkMessage(player.gameProfile.name, afk = true)
        } else {
            st.isAfk = false
            st.afkSinceMs = 0L
            st.lastDisplayedMinutes = -1L
            st.lastActiveMs = now
            broadcastDisplayNameUpdate(server, player)
            if (returnMessageTemplate.isNotBlank()) {
                broadcastMessage(server, returnMessageTemplate, player)
            }
            sendDiscordAfkMessage(player.gameProfile.name, afk = false)
        }
        player.serverLevel().updateSleepingPlayerList()
    }

    private fun loadDiscordBridgeCredentials() {
        cachedDiscordToken = ""
        cachedDiscordChannelId = ""
        if (!Files.exists(discordConfigPath)) return
        runCatching {
            val content = Files.readString(discordConfigPath, StandardCharsets.UTF_8)
            val tokenMatch = Regex("""(?m)^\s*discordBotToken\s*=\s*"([^"]+)"""").find(content)
            val channelOverrideMatch = Regex("""(?m)^\s*playerChatMessagesChannelId\s*=\s*"(\d+)"""").find(content)
            val defaultChannelMatch = Regex("""(?m)^\s*defaultChannelId\s*=\s*"(\d+)"""").find(content)
            cachedDiscordToken = tokenMatch?.groupValues?.get(1)?.trim().orEmpty()
            cachedDiscordChannelId = channelOverrideMatch?.groupValues?.get(1)?.trim()
                ?.takeIf { it.isNotBlank() && it != "-1" }
                ?: defaultChannelMatch?.groupValues?.get(1)?.trim().orEmpty()
        }.onFailure { e ->
            LOGGER.warn("No se pudo leer discord_chat_mod-common.toml para avisos AFK", e)
        }
    }

    private fun escapeJson(s: String): String = buildString(s.length + 8) {
        for (ch in s) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(ch)
            }
        }
    }

    private fun sendDiscordAfkMessage(playerName: String, afk: Boolean) {
        if (!discordEnabled) return
        val token = cachedDiscordToken
        val channelId = cachedDiscordChannelId
        if (token.isBlank() || channelId.isBlank()) return
        val template = if (afk) discordAfkTemplate else discordReturnTemplate
        if (template.isBlank()) return
        val text = template.replace("{player}", playerName)
        val payload = """{"content":"${escapeJson(text)}"}"""
        val url = "https://discord.com/api/v10/channels/$channelId/messages"

        discordExecutor.submit {
            runCatching {
                val req = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(5))
                    .header("Authorization", "Bot $token")
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8))
                    .build()
                val res = httpClient.send(req, HttpResponse.BodyHandlers.discarding())
                if (res.statusCode() !in 200..299) {
                    LOGGER.warn("Aviso AFK a Discord devolvió HTTP ${res.statusCode()}")
                }
            }.onFailure { e ->
                LOGGER.warn("No se pudo enviar aviso AFK a Discord: ${e.message}")
            }
        }
    }

    fun loadConfig() {
        try {
            Files.createDirectories(configPath.parent)
            val props = Properties()
            if (Files.exists(configPath)) {
                Files.newBufferedReader(configPath, StandardCharsets.UTF_8).use(props::load)
            }

            timeoutSeconds = props.getProperty("afk.timeout_seconds", timeoutSeconds.toString())
                .trim().toLongOrNull()?.coerceAtLeast(10L) ?: 300L
            afkMessageTemplate = props.getProperty("afk.message", afkMessageTemplate)
            returnMessageTemplate = props.getProperty("afk.return_message", returnMessageTemplate)
            tablistFormat = props.getProperty("afk.tablist_format", tablistFormat)
            discordEnabled = props.getProperty("afk.discord_enabled", discordEnabled.toString())
                .trim().equals("true", ignoreCase = true)
            discordAfkTemplate = props.getProperty("afk.discord_message", discordAfkTemplate)
            discordReturnTemplate = props.getProperty("afk.discord_return_message", discordReturnTemplate)

            props.setProperty("afk.timeout_seconds", timeoutSeconds.toString())
            props.setProperty("afk.message", afkMessageTemplate)
            props.setProperty("afk.return_message", returnMessageTemplate)
            props.setProperty("afk.tablist_format", tablistFormat)
            props.setProperty("afk.discord_enabled", discordEnabled.toString())
            props.setProperty("afk.discord_message", discordAfkTemplate)
            props.setProperty("afk.discord_return_message", discordReturnTemplate)

            Files.newBufferedWriter(configPath, StandardCharsets.UTF_8).use { writer ->
                props.store(
                    writer,
                    "Configuracion AFK. Soporta #HEX (<color=#RRGGBB>...</color>), <prism=#col1,#col2>...</prism>, <bold>, <italic>. Variables: {player}, {time}"
                )
            }
            loadDiscordBridgeCredentials()
        } catch (e: Exception) {
            LOGGER.error("Error cargando configuracion AFK", e)
        }
    }

    private fun tickPlayers(server: MinecraftServer) {
        val now = System.currentTimeMillis()
        val timeoutMs = timeoutSeconds * 1000L

        for (player in server.playerList.players) {
            val st = states.computeIfAbsent(player.uuid) {
                AfkState(player.x, player.y, player.z, player.yRot, player.xRot, now)
            }

            if (!st.isAfk) {
                if (now - st.lastActiveMs >= timeoutMs) {
                    transitionAfk(server, player, st, afk = true, now = now)
                }
            } else {
                val mins = ((now - st.afkSinceMs) / 60_000L).coerceAtLeast(0L)
                if (mins != st.lastDisplayedMinutes) {
                    st.lastDisplayedMinutes = mins
                    broadcastDisplayNameUpdate(server, player)
                }
            }
        }
    }

    private fun broadcastDisplayNameUpdate(server: MinecraftServer, target: ServerPlayer) {
        val packet = ClientboundPlayerInfoUpdatePacket(
            ClientboundPlayerInfoUpdatePacket.Action.UPDATE_DISPLAY_NAME,
            target
        )
        for (viewer in server.playerList.players) {
            viewer.connection.send(packet)
        }
    }

    private fun broadcastMessage(server: MinecraftServer, template: String, player: ServerPlayer) {
        val playerNameComp = CustomNamesMod.getNameComponent(player.uuid, false)
            ?: Component.literal(player.gameProfile.name)
        val comp = RichText.parse(template, mapOf("player" to playerNameComp))
        server.playerList.broadcastSystemMessage(comp, false)
    }

    fun getTabListSuffix(uuid: UUID): Component? {
        val st = states[uuid] ?: return null
        if (!st.isAfk) return null
        val mins = ((System.currentTimeMillis() - st.afkSinceMs) / 60_000L).coerceAtLeast(0L)
        val timeStr = formatAfkTime(mins)
        return RichText.parse(tablistFormat, mapOf("time" to timeStr))
    }

    private fun formatAfkTime(totalMinutes: Long): String {
        if (totalMinutes <= 0L) return ""
        val hours = totalMinutes / 60L
        val mins = totalMinutes % 60L
        return when {
            hours > 0L && mins > 0L -> " ${hours}h${mins}m"
            hours > 0L -> " ${hours}h"
            else -> " ${mins}m"
        }
    }

    private fun formatDuration(totalSeconds: Long): String {
        val sec = totalSeconds.coerceAtLeast(0L)
        val days = sec / 86400L
        val hours = (sec % 86400L) / 3600L
        val minutes = (sec % 3600L) / 60L
        val seconds = sec % 60L
        return buildString {
            if (days > 0L) append("${days}d ")
            if (hours > 0L || days > 0L) append("${hours}h ")
            if (minutes > 0L || hours > 0L || days > 0L) append("${minutes}m ")
            append("${seconds}s")
        }.trim()
    }

    private fun registerCommands(dispatcher: CommandDispatcher<CommandSourceStack>) {
        dispatcher.register(
            Commands.literal("jugado")
                .executes { ctx ->
                    val player = ctx.source.playerOrException
                    sendPlayedInfo(ctx.source, player)
                    1
                }
                .then(
                    Commands.argument("jugador", StringArgumentType.word())
                        .suggests { ctx, builder ->
                            SharedSuggestionProvider.suggest(collectKnownPlayerNames(ctx.source.server), builder)
                        }
                        .executes { ctx ->
                            val rawName = StringArgumentType.getString(ctx, "jugador")
                            sendPlayedInfoByName(ctx.source, rawName)
                            1
                        }
                )
        )

        dispatcher.register(
            Commands.literal("afk")
                .executes { ctx ->
                    val player = ctx.source.playerOrException
                    toggleManualAfk(ctx.source.server, player)
                    1
                }
                .then(
                    Commands.literal("recargar")
                        .requires { com.desgraciamon.badges.AdminAuth.isAdminSource(it) }
                        .executes { ctx ->
                            loadConfig()
                            ctx.source.sendSuccess(
                                { RichText.parse("<color=#68D391>Configuración AFK recargada.</color>") },
                                false
                            )
                            1
                        }
                )
        )
    }

    private fun toggleManualAfk(server: MinecraftServer, player: ServerPlayer) {
        val now = System.currentTimeMillis()
        val st = states.computeIfAbsent(player.uuid) {
            AfkState(player.x, player.y, player.z, player.yRot, player.xRot, now)
        }
        st.x = player.x
        st.y = player.y
        st.z = player.z
        st.yRot = player.yRot
        st.xRot = player.xRot

        transitionAfk(server, player, st, afk = !st.isAfk, now = now)
    }

    private fun sendPlayedInfoByName(source: CommandSourceStack, rawName: String) {
        val server = source.server
        val online = server.playerList.getPlayerByName(rawName)
        if (online != null) {
            sendPlayedInfo(source, online)
            return
        }

        val profile = findCachedProfile(server, rawName)
        if (profile == null) {
            source.sendFailure(
                RichText.parse(
                    "<color=#F87171>No se encontraron registros de '{player}' en el servidor.</color>",
                    mapOf("player" to rawName)
                )
            )
            return
        }

        val worldRoot = server.getWorldPath(LevelResource.ROOT)
        val statsFile = worldRoot.resolve("stats").resolve("${profile.id}.json")
        val playerDataFile = worldRoot.resolve("playerdata").resolve("${profile.id}.dat")
        if (!Files.exists(statsFile) && !Files.exists(playerDataFile)) {
            source.sendFailure(
                RichText.parse(
                    "<color=#F87171>No se encontraron estadísticas guardadas para '{player}'.</color>",
                    mapOf("player" to profile.name)
                )
            )
            return
        }

        val totalTicks = readOfflinePlayTimeTicks(statsFile)
        val totalSeconds = totalTicks / 20L
        val nameComp = CustomNamesMod.getNameComponent(profile.id, false)
            ?: Component.literal(profile.name)

        val msg = RichText.parse(
            "<color=#7DD3FC><bold>Tiempo jugado de </bold></color>{player}<color=#7DD3FC>:</color>\n" +
                "<color=#A0AEC0>- Total en el servidor: </color><color=#E0F2FE>{total}</color>\n" +
                "<color=#A0AEC0>- Sesión actual: </color><color=#94A3B8>Desconectado</color>",
            mapOf(
                "player" to nameComp,
                "total" to formatDuration(totalSeconds)
            )
        )
        source.sendSuccess({ msg }, false)
    }

    private fun collectKnownPlayerNames(server: MinecraftServer): List<String> {
        val names = LinkedHashSet<String>()
        for (p in server.playerList.players) {
            names.add(p.gameProfile.name)
        }
        val userCachePath = resolveUserCachePath(server)
        if (userCachePath != null && Files.exists(userCachePath)) {
            runCatching {
                val arr = JsonParser.parseString(Files.readString(userCachePath, StandardCharsets.UTF_8)).asJsonArray
                for (el in arr) {
                    val obj = el.asJsonObject
                    val n = obj.get("name")?.asString?.trim()
                    if (!n.isNullOrBlank()) names.add(n)
                }
            }
        }
        return names.toList()
    }

    private fun resolveUserCachePath(server: MinecraftServer): Path? {
        val fromServer = runCatching { server.serverDirectory.resolve("usercache.json") }.getOrNull()
        if (fromServer != null && Files.exists(fromServer)) return fromServer
        val fallback = Path.of("usercache.json")
        return if (Files.exists(fallback)) fallback else fromServer
    }

    private fun findCachedProfile(server: MinecraftServer, rawName: String): GameProfile? {
        val userCachePath = resolveUserCachePath(server)
        if (userCachePath != null && Files.exists(userCachePath)) {
            val found = runCatching {
                val arr = JsonParser.parseString(Files.readString(userCachePath, StandardCharsets.UTF_8)).asJsonArray
                for (el in arr) {
                    val obj = el.asJsonObject
                    val name = obj.get("name")?.asString?.trim() ?: continue
                    val uuidStr = obj.get("uuid")?.asString?.trim() ?: continue
                    if (name.equals(rawName, ignoreCase = true)) {
                        return@runCatching GameProfile(UUID.fromString(uuidStr), name)
                    }
                }
                null
            }.getOrNull()
            if (found != null) return found
        }
        return runCatching { server.profileCache?.get(rawName)?.orElse(null) }.getOrNull()
    }

    private fun readOfflinePlayTimeTicks(statsFile: Path): Long {
        if (!Files.exists(statsFile)) return 0L
        return runCatching {
            val root = JsonParser.parseString(Files.readString(statsFile, StandardCharsets.UTF_8)).asJsonObject
            val custom = root.getAsJsonObject("stats")?.getAsJsonObject("minecraft:custom") ?: return@runCatching 0L
            custom.get("minecraft:play_time")?.asLong
                ?: custom.get("minecraft:play_one_minute")?.asLong
                ?: 0L
        }.getOrDefault(0L).coerceAtLeast(0L)
    }

    private fun sendPlayedInfo(source: CommandSourceStack, target: ServerPlayer) {
        val totalTicks = target.stats.getValue(Stats.CUSTOM.get(Stats.PLAY_TIME)).toLong()
        val totalSeconds = totalTicks / 20L
        val sessionSeconds = JoinMessagesMod.getSessionDurationSeconds(target.uuid)

        val nameComp = CustomNamesMod.getNameComponent(target.uuid, false)
            ?: Component.literal(target.gameProfile.name)

        val msg = RichText.parse(
            "<color=#7DD3FC><bold>Tiempo jugado de </bold></color>{player}<color=#7DD3FC>:</color>\n" +
                "<color=#A0AEC0>- Total en el servidor: </color><color=#E0F2FE>{total}</color>\n" +
                "<color=#A0AEC0>- Sesión actual: </color><color=#68D391>{session}</color>",
            mapOf(
                "player" to nameComp,
                "total" to formatDuration(totalSeconds),
                "session" to formatDuration(sessionSeconds)
            )
        )
        source.sendSuccess({ msg }, false)
    }
}
