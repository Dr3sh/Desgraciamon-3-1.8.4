package com.desgraciamon.joinmessages

import com.desgraciamon.badges.BadgeData
import com.desgraciamon.badges.RichText
import com.desgraciamon.badges.TextCatalog
import net.fabricmc.api.ModInitializer
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback
import net.fabricmc.fabric.api.event.Event
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.commands.Commands
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.chat.MutableComponent
import net.minecraft.network.chat.Style
import net.minecraft.network.chat.TextColor
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.level.ServerPlayer
import org.slf4j.LoggerFactory
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class JoinMessagesMod : ModInitializer {
    override fun onInitialize() {
        loadConfig()
        registerVanishIntegration()
        registerSessionTimePlaceholder()
        com.desgraciamon.afk.AfkManager.init()
        LOGGER.info("Desgraciamon Join Messages inicializado correctamente con soporte de insignias y formato de chat.")
    }

    private fun registerVanishIntegration() {
        val vanishEventsCls = runCatching { Class.forName("me.drex.vanish.api.VanishEvents") }.getOrNull() ?: return
        runCatching {
            val afterVanishPhase = ResourceLocation.fromNamespaceAndPath("desgraciamon", "after_vanish")

            val vanishMsgField = vanishEventsCls.getField("VANISH_MESSAGE_EVENT")
            @Suppress("UNCHECKED_CAST")
            val vanishMsgEvent = vanishMsgField.get(null) as Event<Any>
            val vanishListenerCls = Class.forName("me.drex.vanish.api.VanishEvents\$VanishMessageEvent")
            val vanishProxy = java.lang.reflect.Proxy.newProxyInstance(
                vanishListenerCls.classLoader,
                arrayOf(vanishListenerCls)
            ) { _, method, args ->
                if (method.name == "getVanishMessage" && args != null && args.isNotEmpty()) {
                    leaveMessage(args[0] as ServerPlayer)
                } else null
            }
            // VanishEvents.VANISH_MESSAGE_EVENT toma el resultado del último listener registrado;
            // esta fase garantiza que Desgraciamon sobrescriba el mensaje por defecto de Vanish.
            vanishMsgEvent.addPhaseOrdering(Event.DEFAULT_PHASE, afterVanishPhase)
            vanishMsgEvent.register(afterVanishPhase, vanishProxy)

            val unVanishMsgField = vanishEventsCls.getField("UN_VANISH_MESSAGE_EVENT")
            @Suppress("UNCHECKED_CAST")
            val unVanishMsgEvent = unVanishMsgField.get(null) as Event<Any>
            val unVanishListenerCls = Class.forName("me.drex.vanish.api.VanishEvents\$UnVanishMessageEvent")
            val unVanishProxy = java.lang.reflect.Proxy.newProxyInstance(
                unVanishListenerCls.classLoader,
                arrayOf(unVanishListenerCls)
            ) { _, method, args ->
                if (method.name == "getUnVanishMessage" && args != null && args.isNotEmpty()) {
                    joinMessage(args[0] as ServerPlayer)
                } else null
            }
            unVanishMsgEvent.addPhaseOrdering(Event.DEFAULT_PHASE, afterVanishPhase)
            unVanishMsgEvent.register(afterVanishPhase, unVanishProxy)
            LOGGER.info("Integracion con Vanish activada para sincronizar mensajes de entrada/salida.")
        }.onFailure {
            LOGGER.warn("No se pudo registrar integracion con VanishEvents", it)
        }
    }

    private fun registerSessionTimePlaceholder() {
        ServerPlayConnectionEvents.JOIN.register { handler, _, _ ->
            sessionJoinTimes[handler.player.uuid] = System.currentTimeMillis()
        }
        ServerPlayConnectionEvents.DISCONNECT.register { handler, _ ->
            sessionJoinTimes.remove(handler.player.uuid)
        }

        val placeholdersCls = runCatching { Class.forName("eu.pb4.placeholders.api.Placeholders") }.getOrNull() ?: return
        runCatching {
            val handlerCls = Class.forName("eu.pb4.placeholders.api.PlaceholderHandler")
            val resultCls = Class.forName("eu.pb4.placeholders.api.PlaceholderResult")
            val registerMethod = placeholdersCls.getMethod("register", ResourceLocation::class.java, handlerCls)
            val valueMethod = resultCls.getMethod("value", String::class.java)

            val proxy = java.lang.reflect.Proxy.newProxyInstance(
                handlerCls.classLoader,
                arrayOf(handlerCls)
            ) { _, method, args ->
                if (method.name == "onPlaceholderRequest" && args != null && args.isNotEmpty()) {
                    val ctx = args[0]
                    val player = runCatching { ctx.javaClass.getMethod("player").invoke(ctx) as? ServerPlayer }.getOrNull()
                    val joinedAt = if (player != null) sessionJoinTimes[player.uuid] else null
                    val totalSec = if (joinedAt != null) ((System.currentTimeMillis() - joinedAt) / 1000L).coerceAtLeast(0L) else 0L
                    val hours = totalSec / 3600L
                    val minutes = (totalSec % 3600L) / 60L
                    val seconds = totalSec % 60L
                    val formatted = when {
                        hours > 0L -> "%dh %02dm %02ds".format(hours, minutes, seconds)
                        minutes > 0L -> "%dm %02ds".format(minutes, seconds)
                        else -> "${seconds}s"
                    }
                    valueMethod.invoke(null, formatted)
                } else null
            }

            registerMethod.invoke(null, ResourceLocation.fromNamespaceAndPath("desgraciamon", "session_time"), proxy)
            LOGGER.info("Placeholder %desgraciamon:session_time% registrado en PlaceholderAPI.")

            val vanishApiCls = runCatching { Class.forName("me.drex.vanish.api.VanishAPI") }.getOrNull()
            val isVanishedMethod = vanishApiCls?.methods?.firstOrNull {
                it.name == "isVanished" && it.parameterCount == 1
            }
            val onlineProxy = java.lang.reflect.Proxy.newProxyInstance(
                handlerCls.classLoader,
                arrayOf(handlerCls)
            ) { _, method, args ->
                if (method.name == "onPlaceholderRequest" && args != null && args.isNotEmpty()) {
                    val ctx = args[0]
                    val server = runCatching {
                        ctx.javaClass.getMethod("server").invoke(ctx) as? net.minecraft.server.MinecraftServer
                    }.getOrNull()
                    val visibleCount = if (server != null) {
                        server.playerList.players.count { p ->
                            val vanished = if (isVanishedMethod != null) {
                                runCatching { isVanishedMethod.invoke(null, p) as? Boolean ?: false }.getOrDefault(false)
                            } else false
                            !vanished
                        }
                    } else 0
                    valueMethod.invoke(null, visibleCount.toString())
                } else null
            }
            registerMethod.invoke(null, ResourceLocation.fromNamespaceAndPath("desgraciamon", "online"), onlineProxy)
            LOGGER.info("Placeholder %desgraciamon:online% registrado en PlaceholderAPI (excluye vanisheados).")
        }.onFailure {
            LOGGER.warn("No se pudo registrar placeholders en PlaceholderAPI", it)
        }
    }

    companion object {
        private val LOGGER = LoggerFactory.getLogger("DesgraciamonJoinMessages")
        private val sessionJoinTimes = ConcurrentHashMap<UUID, Long>()

        fun getSessionDurationSeconds(uuid: UUID): Long {
            val joinedAt = sessionJoinTimes[uuid] ?: return 0L
            return ((System.currentTimeMillis() - joinedAt) / 1000L).coerceAtLeast(0L)
        }
        private val configPath: Path = Path.of("config", "desgraciamon4-join-messages", "messages.properties")
        private var joinTemplate = "{player} se conectó"
        private var joinColor = 0x3E74D1
        private var leaveTemplate = "{player} se desconectó"
        private var leaveColor = 0x9E9E9E

        fun loadConfig() {
            try {
                Files.createDirectories(configPath.parent)
                val properties = Properties()
                if (Files.exists(configPath)) {
                    Files.newBufferedReader(configPath, StandardCharsets.UTF_8).use(properties::load)
                }

                val rawJoin = properties.getProperty("join.message", joinTemplate)
                val rawJoinColor = properties.getProperty("join.color")
                val rawLeave = properties.getProperty("leave.message", leaveTemplate)
                val rawLeaveColor = properties.getProperty("leave.color")

                joinTemplate = if (rawJoin == "{player} se ha conectado") "{player} se conectó" else rawJoin
                joinColor = if (rawJoinColor.equals("#55FF55", ignoreCase = true)) 0x3E74D1 else parseColor(rawJoinColor, joinColor)
                leaveTemplate = if (rawLeave == "{player} se ha desconectado") "{player} se desconectó" else rawLeave
                leaveColor = if (rawLeaveColor.equals("#FF5555", ignoreCase = true)) 0x9E9E9E else parseColor(rawLeaveColor, leaveColor)

                properties.setProperty("join.message", joinTemplate)
                properties.setProperty("join.color", "#%06X".format(joinColor))
                properties.setProperty("leave.message", leaveTemplate)
                properties.setProperty("leave.color", "#%06X".format(leaveColor))
                Files.newBufferedWriter(configPath, StandardCharsets.UTF_8).use { writer ->
                    properties.store(writer, "Personalizar mensajes de conexion y desconexion. Variables: {player}, {badges}")
                }
            } catch (e: Exception) {
                LOGGER.error("Error al cargar la configuracion de join/leave messages", e)
            }
        }

        private fun parseColor(value: String?, fallback: Int): Int {
            val raw = value?.trim() ?: return fallback
            val hex = raw.removePrefix("#")
            val normalized = when {
                hex.matches(Regex("[0-9a-fA-F]{3}")) -> hex.map { "$it$it" }.joinToString("")
                hex.matches(Regex("[0-9a-fA-F]{6}")) -> hex
                else -> return fallback
            }
            return normalized.toInt(16)
        }

        fun joinMessage(player: ServerPlayer): Component = format(joinTemplate, joinColor, player)

        fun leaveMessage(player: ServerPlayer): Component = format(leaveTemplate, leaveColor, player)

        private fun format(template: String, defaultColor: Int, player: ServerPlayer): Component {
            val badgesComp: MutableComponent = Component.empty()

            val customNameComp = com.desgraciamon.customnames.CustomNamesMod.getNameComponent(player.uuid, false)
            val baseNameComp = customNameComp ?: Component.literal(player.gameProfile.name)
            val nameStyle = Style.EMPTY
                .withColor(TextColor.fromRgb(defaultColor))
                .withClickEvent(ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/tell ${player.gameProfile.name} "))
                .withHoverEvent(
                    HoverEvent(
                        HoverEvent.Action.SHOW_ENTITY,
                        HoverEvent.EntityTooltipInfo(player.type, player.uuid, Component.literal(player.gameProfile.name))
                    )
                )
            val playerNameComp = if (customNameComp != null) {
                baseNameComp.copy().withStyle {
                    it.withClickEvent(ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/tell ${player.gameProfile.name} "))
                        .withHoverEvent(HoverEvent(HoverEvent.Action.SHOW_ENTITY, HoverEvent.EntityTooltipInfo(player.type, player.uuid, Component.literal(player.gameProfile.name))))
                }
            } else {
                baseNameComp.copy().withStyle(nameStyle)
            }

            // Nunca incluir insignias en los mensajes de conexión/desconexión
            val effectiveTemplate = template
                .replace(" {badges}", "")
                .replace("{badges} ", "")
                .replace("{badges}", "")

            val colorHex = "#%06X".format(defaultColor)
            val hasRichTags = effectiveTemplate.contains("<color", ignoreCase = true) ||
                effectiveTemplate.contains("<prism", ignoreCase = true) ||
                effectiveTemplate.contains("<gradient", ignoreCase = true)
            val styledTemplate = if (!hasRichTags) {
                "<color=$colorHex>$effectiveTemplate</color>"
            } else {
                effectiveTemplate
            }

            return RichText.parse(
                styledTemplate,
                mapOf(
                    "badges" to badgesComp,
                    "player" to playerNameComp
                )
            )
        }
    }
}
