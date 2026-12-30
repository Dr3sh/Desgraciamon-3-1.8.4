package com.desgraciamon.badges

import com.desgraciamon.customnames.CustomNamesMod
import com.google.gson.JsonParser
import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.arguments.StringArgumentType
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands
import net.minecraft.commands.SharedSuggestionProvider
import net.minecraft.network.chat.Component
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID

object PlayerProfileCommand {

    fun register(dispatcher: CommandDispatcher<CommandSourceStack>) {
        for (alias in listOf("perfil", "estadisticas")) {
            dispatcher.register(
                Commands.literal(alias)
                    .executes { ctx ->
                        val player = ctx.source.playerOrException
                        showProfile(ctx.source, player.uuid, player.gameProfile.name, player)
                        1
                    }
                    .then(
                        Commands.argument("jugador", StringArgumentType.word())
                            .suggests { ctx, builder ->
                                SharedSuggestionProvider.suggest(collectKnownNames(ctx.source.server), builder)
                            }
                            .executes { ctx ->
                                val raw = StringArgumentType.getString(ctx, "jugador")
                                val server = ctx.source.server
                                val online = server.playerList.getPlayerByName(raw)
                                if (online != null) {
                                    showProfile(ctx.source, online.uuid, online.gameProfile.name, online)
                                    1
                                } else {
                                    val cached = findOfflineProfile(server, raw)
                                    if (cached == null) {
                                        ctx.source.sendFailure(
                                            RichText.parse(
                                                "<color=#F87171>No se encontraron datos de '{player}' en el servidor.</color>",
                                                mapOf("player" to raw)
                                            )
                                        )
                                        0
                                    } else {
                                        showProfile(ctx.source, cached.first, cached.second, null)
                                        1
                                    }
                                }
                            }
                    )
            )
        }
    }

    private fun showProfile(
        source: CommandSourceStack,
        uuid: UUID,
        fallbackName: String,
        onlinePlayer: ServerPlayer?
    ) {
        val server = source.server
        val prog = AutoBadgeManager.getPlayerProgress(server, uuid, onlinePlayer)
        val typeCounts = AutoBadgeManager.getTypeCounts(server, uuid)
        val deaths = AutoBadgeManager.readDeaths(server, onlinePlayer, uuid)
        val totalMinutes = (prog.playTimeTicks / 20L) / 60L
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        val unlockedCount = BadgeData.unlockedBadges(uuid).size
        val totalBadges = TextCatalog.allBadgeIds().size

        val nextPlaytime = AutoBadgeManager.activePlaytimeBadges().firstOrNull { hours < it.hours }
        val nextPlaytimeText = if (nextPlaytime != null) " (sig. insignia: ${nextPlaytime.hours}h)" else " (máximo)"

        val nextShiny = AutoBadgeManager.activeShinyBadges().firstOrNull { prog.shinies < it.count }
        val nextShinyText = if (nextShiny != null) " (sig.: ${nextShiny.count})" else " (máximo)"

        val nameComp = CustomNamesMod.getNameComponent(uuid, false) ?: Component.literal(fallbackName)

        source.sendSuccess({
            RichText.parse(
                "<prism=#00F2FE,#4FACFE><bold>========== Perfil de </bold></prism>{player}<prism=#00F2FE,#4FACFE><bold> ==========</bold></prism>",
                mapOf("player" to nameComp)
            )
        }, false)

        source.sendSuccess({
            RichText.parse(
                "<color=#94A3B8>• Tiempo jugado: </color><color=#E0F2FE><bold>${hours}h ${minutes}m</bold></color><color=#64748B>$nextPlaytimeText</color>\n" +
                    "<color=#94A3B8>• Muertes: </color><color=#FCA5A5><bold>$deaths</bold></color>   " +
                    "<color=#94A3B8>• Insignias: </color><color=#FDE047><bold>$unlockedCount/$totalBadges</bold></color>\n" +
                    "<color=#94A3B8>• Pokédex (especies distintas): </color><color=#68D391><bold>${prog.distinctSpecies.size}</bold></color>\n" +
                    "<color=#94A3B8>• Shinies: </color><color=#FDE047><bold>${prog.shinies}</bold></color><color=#64748B>$nextShinyText</color>   " +
                    "<color=#94A3B8>• Legendarios: </color><color=#C084FC><bold>${prog.legendaries}</bold></color>"
            )
        }, false)

        // Capturas por tipo (18 tipos en 6 filas de 3 columnas)
        source.sendSuccess({
            RichText.parse("<color=#7DD3FC><bold>— Capturas por Tipo (especies distintas) —</bold></color>")
        }, false)

        val defs = AutoBadgeManager.TYPE_DEFS
        val rows = defs.chunked(3)
        for (row in rows) {
            val line = row.joinToString(" <color=#475569>|</color> ") { td ->
                val count = typeCounts[td.key] ?: 0
                val thresholds = AutoBadgeManager.typeThresholdsFor(td.key)
                val nextTarget = thresholds.firstOrNull { count < it } ?: thresholds.last()
                val reachedIdx = thresholds.count { count >= it }
                val color = when {
                    reachedIdx >= thresholds.size -> "#FFD700"
                    reachedIdx >= 2 -> "#38BDF8"
                    reachedIdx >= 1 -> "#4ADE80"
                    else -> "#CBD5E1"
                }
                "<color=#94A3B8>${td.spanishName}:</color> <color=$color><bold>$count</bold></color><color=#64748B>/$nextTarget</color>"
            }
            source.sendSuccess({ RichText.parse(line) }, false)
        }
    }

    private fun collectKnownNames(server: MinecraftServer): List<String> {
        val names = LinkedHashSet<String>()
        server.playerList.players.forEach { names.add(it.gameProfile.name) }
        val userCache = resolveUserCache(server)
        if (userCache != null && Files.exists(userCache)) {
            runCatching {
                val arr = JsonParser.parseString(Files.readString(userCache, StandardCharsets.UTF_8)).asJsonArray
                for (el in arr) {
                    val n = el.asJsonObject.get("name")?.asString?.trim()
                    if (!n.isNullOrBlank()) names.add(n)
                }
            }
        }
        return names.toList()
    }

    private fun findOfflineProfile(server: MinecraftServer, rawName: String): Pair<UUID, String>? {
        val userCache = resolveUserCache(server)
        if (userCache != null && Files.exists(userCache)) {
            val found = runCatching {
                val arr = JsonParser.parseString(Files.readString(userCache, StandardCharsets.UTF_8)).asJsonArray
                for (el in arr) {
                    val obj = el.asJsonObject
                    val n = obj.get("name")?.asString?.trim() ?: continue
                    val u = obj.get("uuid")?.asString?.trim() ?: continue
                    if (n.equals(rawName, ignoreCase = true)) {
                        return@runCatching UUID.fromString(u) to n
                    }
                }
                null
            }.getOrNull()
            if (found != null) return found
        }
        val gp = runCatching { server.profileCache?.get(rawName)?.orElse(null) }.getOrNull() ?: return null
        return gp.id to gp.name
    }

    private fun resolveUserCache(server: MinecraftServer): Path? {
        val fromServer = runCatching { server.serverDirectory.resolve("usercache.json") }.getOrNull()
        if (fromServer != null && Files.exists(fromServer)) return fromServer
        val fallback = Path.of("usercache.json")
        return if (Files.exists(fallback)) fallback else fromServer
    }
}
