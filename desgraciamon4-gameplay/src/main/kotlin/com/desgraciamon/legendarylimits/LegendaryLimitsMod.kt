package com.desgraciamon.legendarylimits

import com.addoncobblemon.legendarycooldown.RefundTracker
import com.cobblemon.mod.common.api.Priority
import com.cobblemon.mod.common.api.events.CobblemonEvents
import com.cobblemon.mod.common.api.events.pokeball.PokeBallCaptureCalculatedEvent
import com.cobblemon.mod.common.api.events.pokeball.ThrownPokeballHitEvent
import com.cobblemon.mod.common.api.events.pokemon.PokemonCapturedEvent
import com.cobblemon.mod.common.api.events.pokemon.PokemonGainedEvent
import com.cobblemon.mod.common.api.events.pokemon.TradeEvent
import com.cobblemon.mod.common.api.events.pokemon.evolution.EvolutionCompleteEvent
import com.cobblemon.mod.common.api.events.storage.ReleasePokemonEvent
import com.cobblemon.mod.common.api.pokeball.catching.CaptureContext
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies
import com.cobblemon.mod.common.util.getPlayer
import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.arguments.IntegerArgumentType
import com.mojang.brigadier.suggestion.SuggestionProvider
import net.fabricmc.api.ModInitializer
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands
import net.minecraft.commands.SharedSuggestionProvider
import net.minecraft.commands.arguments.ResourceLocationArgument
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import java.util.UUID

class LegendaryLimitsMod : ModInitializer {
    private val pendingSyncs = linkedSetOf<UUID>()

    private fun scheduleSync(playerUuid: UUID) {
        pendingSyncs.add(playerUuid)
    }

    private fun flushPendingSyncs(server: MinecraftServer) {
        if (pendingSyncs.isEmpty()) return
        val toProcess = pendingSyncs.toList()
        pendingSyncs.clear()
        val data = LegendaryLimitsData.get(server)
        for (uuid in toProcess) {
            val player = server.playerList.getPlayer(uuid) ?: continue
            data.syncPlayer(player)
        }
    }

    private val allSpeciesSuggestions = SuggestionProvider<CommandSourceStack> { _, builder ->
        SharedSuggestionProvider.suggestResource(
            PokemonSpecies.species.map { it.resourceIdentifier },
            builder
        )
    }

    private val limitedSpeciesSuggestions = SuggestionProvider<CommandSourceStack> { _, builder ->
        val trackedIds = linkedSetOf<ResourceLocation>()
        for (species in PokemonSpecies.species) {
            val id = species.resourceIdentifier
            if (LegendaryLimitsConfig.isTrackedSpecies(id.toString(), species)) {
                trackedIds.add(id)
            }
        }
        for ((rawId, limit) in LegendaryLimitsConfig.current.speciesLimits) {
            if (limit >= 0) {
                ResourceLocation.tryParse(rawId)?.let { trackedIds.add(it) }
            }
        }
        SharedSuggestionProvider.suggestResource(trackedIds, builder)
    }

    override fun onInitialize() {
        LegendaryLimitsConfig.load()

        ServerLifecycleEvents.SERVER_STARTED.register { server ->
            pendingSyncs.clear()
            LegendaryLimitsConfig.invalidateCache()
            LegendaryLimitsData.get(server).resyncAllPlayers(server)
        }

        ServerLifecycleEvents.SERVER_STOPPING.register { _ ->
            pendingSyncs.clear()
        }

        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register { _, _, _ ->
            LegendaryLimitsConfig.invalidateCache()
        }

        ServerPlayConnectionEvents.JOIN.register { handler, _, _ ->
            scheduleSync(handler.player.uuid)
        }

        ServerPlayConnectionEvents.DISCONNECT.register { handler, _ ->
            pendingSyncs.remove(handler.player.uuid)
            LegendaryLimitsData.get(handler.player.server).syncPlayer(handler.player)
        }

        ServerTickEvents.END_SERVER_TICK.register { server ->
            if (server.tickCount % 200 == 0) {
                pendingSyncs.clear()
                val data = LegendaryLimitsData.get(server)
                server.playerList.players.forEach { player ->
                    data.syncPlayer(player)
                }
            } else {
                flushPendingSyncs(server)
            }
        }

        CobblemonEvents.THROWN_POKEBALL_HIT.subscribe(Priority.HIGH, ::onPokeballHit)
        CobblemonEvents.POKE_BALL_CAPTURE_CALCULATED.subscribe(Priority.HIGH, ::onCaptureCalculated)
        CobblemonEvents.POKEMON_CAPTURED.subscribe(Priority.NORMAL, ::onPokemonCaptured)
        CobblemonEvents.POKEMON_RELEASED_EVENT_POST.subscribe(Priority.NORMAL, ::onPokemonReleased)
        CobblemonEvents.EVOLUTION_COMPLETE.subscribe(Priority.NORMAL, ::onEvolutionComplete)
        CobblemonEvents.TRADE_EVENT_POST.subscribe(Priority.NORMAL, ::onTradePost)
        CobblemonEvents.POKEMON_GAINED.subscribe(Priority.NORMAL, ::onPokemonGained)

        CommandRegistrationCallback.EVENT.register { dispatcher, _, _ ->
            registerCommands(dispatcher)
        }
    }

    private fun onPokeballHit(event: ThrownPokeballHitEvent) {
        if (event.isCanceled) return
        val player = event.pokeBall.owner as? ServerPlayer ?: return
        val pokemon = event.pokemon.pokemon

        val status = LegendaryLimitsService.getLimitStatus(
            player.server,
            pokemon.species.resourceIdentifier.toString(),
            pokemon.species
        )

        if (!status.canCapture) {
            RefundTracker.mark(event.pokeBall.uuid, event.pokeBall.pokeBall.item().defaultInstance)

            val ownersText = if (status.owners.isNotEmpty()) {
                " Dueño(s): ${status.owners.joinToString(", ")}."
            } else {
                ""
            }
            val msg = Component.literal(
                "§c¡Límite global del servidor alcanzado para ${status.displayName} " +
                    "(${status.currentCount}/${status.effectiveLimit})!$ownersText"
            )
            player.displayClientMessage(msg, true)
            player.sendSystemMessage(msg)

            if (event.pokemon.battleId != null) {
                event.pokeBall.captureFuture.complete(false)
            }
            event.cancel()
        }
    }

    private fun onCaptureCalculated(event: PokeBallCaptureCalculatedEvent) {
        val player = event.thrower as? ServerPlayer ?: return
        val pokemon = event.pokemonEntity.pokemon

        val status = LegendaryLimitsService.getLimitStatus(
            player.server,
            pokemon.species.resourceIdentifier.toString(),
            pokemon.species
        )

        if (!status.canCapture) {
            event.captureResult = CaptureContext(
                numberOfShakes = 0,
                isSuccessfulCapture = false,
                isCriticalCapture = false
            )
        }
    }

    private fun onPokemonCaptured(event: PokemonCapturedEvent) {
        val player = event.player
        val data = LegendaryLimitsData.get(player.server)
        data.syncPokemon(player.uuid, player.name.string, event.pokemon)
        scheduleSync(player.uuid)
    }

    private fun onPokemonReleased(event: ReleasePokemonEvent.Post) {
        val player = event.player
        val data = LegendaryLimitsData.get(player.server)
        data.remove(event.pokemon.uuid)
        scheduleSync(player.uuid)
    }

    private fun onEvolutionComplete(event: EvolutionCompleteEvent) {
        val pokemon = event.pokemon
        val owner = pokemon.getOwnerPlayer() as? ServerPlayer
        val server = owner?.server ?: com.cobblemon.mod.common.util.server() ?: return
        val data = LegendaryLimitsData.get(server)

        if (owner != null) {
            data.syncPokemon(owner.uuid, owner.name.string, pokemon)
            scheduleSync(owner.uuid)
        } else {
            val ownerUuid = pokemon.getOwnerUUID() ?: return
            val existingName = server.profileCache?.get(ownerUuid)?.orElse(null)?.name
                ?: ownerUuid.toString().substring(0, 8)
            data.syncPokemon(ownerUuid, existingName, pokemon)
        }
    }

    private fun onTradePost(event: TradeEvent.Post) {
        val p1 = event.tradeParticipant1.uuid.getPlayer() as? ServerPlayer
        val p2 = event.tradeParticipant2.uuid.getPlayer() as? ServerPlayer
        if (p1 != null) scheduleSync(p1.uuid)
        if (p2 != null) scheduleSync(p2.uuid)
    }

    private fun onPokemonGained(event: PokemonGainedEvent) {
        val pokemon = event.pokemon
        val server = com.cobblemon.mod.common.util.server()
            ?: (pokemon.getOwnerPlayer() as? ServerPlayer)?.server
            ?: return
        val data = LegendaryLimitsData.get(server)
        val player = server.playerList.getPlayer(event.playerId)
        if (player != null) {
            data.syncPokemon(player.uuid, player.name.string, pokemon)
            scheduleSync(player.uuid)
        } else {
            val name = server.profileCache?.get(event.playerId)?.orElse(null)?.name
                ?: event.playerId.toString().substring(0, 8)
            data.syncPokemon(event.playerId, name, pokemon)
        }
    }

    private fun registerCommands(dispatcher: CommandDispatcher<CommandSourceStack>) {
        dispatcher.register(buildCommandTree("legendarios"))
    }

    private fun buildCommandTree(rootName: String) =
        Commands.literal(rootName)
            .then(
                Commands.literal("estado")
                    .then(
                        Commands.argument("species", ResourceLocationArgument.id())
                            .suggests(limitedSpeciesSuggestions)
                            .executes { ctx ->
                                val server = ctx.source.server
                                val speciesId = resolveArgSpeciesId(ResourceLocationArgument.getId(ctx, "species"))
                                val status = LegendaryLimitsService.getLimitStatus(server, speciesId)
                                val data = LegendaryLimitsData.get(server)

                                val entries = if (speciesId == "cobblemon:cosmog" || speciesId == "cobblemon:cosmoem") {
                                    data.entriesForSpecies("cobblemon:cosmog") + data.entriesForSpecies("cobblemon:cosmoem")
                                } else {
                                    data.entriesForSpecies(speciesId)
                                }

                                val ownersSummary = if (entries.isEmpty()) {
                                    "Ninguno"
                                } else {
                                    entries.groupBy { it.ownerName.ifBlank { it.ownerUuid.toString().substring(0, 8) } }
                                        .entries
                                        .joinToString(", ") { (name, items) ->
                                            val countPart = if (items.size > 1) " x${items.size}" else ""
                                            val debugPart = if (items.any { it.isDebug }) " §e[DEBUG]§f" else ""
                                            "$name$countPart$debugPart"
                                        }
                                }

                                val sb = StringBuilder()
                                sb.append("§6=== Estado: §e${status.displayName} §6===\n")
                                if (!status.tracked) {
                                    sb.append("§a✔ Sin límite activo\n")
                                } else {
                                    val stateStr = if (status.canCapture) {
                                        "§a✔ DISPONIBLE PARA CAPTURA"
                                    } else {
                                        "§c✖ LÍMITE ALCANZADO (BLOQUEADO)"
                                    }
                                    val remaining = (status.effectiveLimit - status.currentCount).coerceAtLeast(0)
                                    sb.append("$stateStr\n")
                                    sb.append("§7Cupo global: §f${status.currentCount}/${status.effectiveLimit} §7(Libres: §f$remaining §7| Base: §f${status.baseLimit}§7)\n")
                                }

                                if (speciesId == "cobblemon:cosmog" || speciesId == "cobblemon:cosmoem") {
                                    val cosmogCount = data.countSpecies("cobblemon:cosmog")
                                    val cosmoemCount = data.countSpecies("cobblemon:cosmoem")
                                    val solgaleoCount = data.countSpecies("cobblemon:solgaleo")
                                    val lunalaCount = data.countSpecies("cobblemon:lunala")
                                    sb.append("§7Desglose grupo: §fCosmog=$cosmogCount §7| §fCosmoem=$cosmoemCount §7| §fSolgaleo=$solgaleoCount §7| §fLunala=$lunalaCount\n")
                                }

                                sb.append("§7Dueño(s) actual(es): §f$ownersSummary\n")
                                sb.append("§7Regla: §f${status.note}")

                                ctx.source.sendSuccess({ Component.literal(sb.toString()) }, false)
                                1
                            }
                    )
            )
            .then(
                Commands.literal("lista")
                    .executes { ctx ->
                        val server = ctx.source.server
                        val data = LegendaryLimitsData.get(server)
                        val entries = data.allEntries()
                        if (entries.isEmpty()) {
                            ctx.source.sendSuccess({ Component.literal("§7No hay Pokémon registrados actualmente en /legendarios.") }, false)
                            return@executes 1
                        }

                        val bySpecies = entries.groupBy { it.speciesId }
                        val lines = bySpecies.entries
                            .map { (speciesId, list) ->
                                val status = LegendaryLimitsService.getLimitStatus(server, speciesId)
                                val owners = list.groupBy { it.ownerName }
                                    .entries
                                    .joinToString(", ") { (name, items) ->
                                        val debugTag = if (items.any { it.isDebug }) "*" else ""
                                        "$name$debugTag"
                                    }
                                status.displayName to "§e• ${status.displayName} §7- §f$owners"
                            }
                            .sortedBy { it.first.lowercase() }
                            .joinToString("\n") { it.second }
                        ctx.source.sendSuccess({
                            Component.literal("§6Legendarios registrados:\n$lines")
                        }, false)
                        1
                    }
            )
            .then(
                Commands.literal("resincronizar")
                    .requires { it.hasPermission(2) }
                    .executes { ctx ->
                        val stats = LegendaryLimitsData.get(ctx.source.server).resyncAllPlayers(ctx.source.server)
                        ctx.source.sendSuccess({
                            Component.literal(
                                "§aResincronización completada: ${stats.playersScanned} jugadores escaneados, " +
                                    "${stats.totalTracked} Pokémon registrados en ${stats.uniqueSpecies} especies."
                            )
                        }, true)
                        1
                    }
            )
            .then(
                Commands.literal("recargar")
                    .requires { it.hasPermission(2) }
                    .executes { ctx ->
                        LegendaryLimitsConfig.load()
                        val data = LegendaryLimitsData.get(ctx.source.server)
                        val stats = data.resyncAllPlayers(ctx.source.server)
                        ctx.source.sendSuccess({
                            Component.literal(
                                "§aConfiguración de límites recargada (enabled=${LegendaryLimitsConfig.current.enabled}, " +
                                    "custom=${LegendaryLimitsConfig.current.speciesLimits.size}). " +
                                    "Registros activos: ${stats.totalTracked}."
                            )
                        }, true)
                        1
                    }
            )
            .then(
                Commands.literal("limite")
                    .requires { it.hasPermission(2) }
                    .then(
                        Commands.argument("especie", ResourceLocationArgument.id())
                            .suggests(allSpeciesSuggestions)
                            .then(
                                Commands.argument("cantidad", IntegerArgumentType.integer(-1))
                                    .executes { ctx ->
                                        val speciesId = resolveArgSpeciesId(ResourceLocationArgument.getId(ctx, "especie"))
                                        val limit = IntegerArgumentType.getInteger(ctx, "cantidad")
                                        LegendaryLimitsConfig.current.speciesLimits[speciesId] = limit
                                        LegendaryLimitsConfig.save()
                                        val stats = LegendaryLimitsData.get(ctx.source.server).resyncAllPlayers(ctx.source.server)
                                        val msg = if (limit < 0) {
                                            "§aEspecie §e$speciesId §aexenta de límite ($limit). Registros activos: ${stats.totalTracked}."
                                        } else {
                                            "§aLímite de §e$speciesId §aestablecido a §f$limit§a y guardado en config. Registros activos: ${stats.totalTracked}."
                                        }
                                        ctx.source.sendSuccess({ Component.literal(msg) }, true)
                                        1
                                    }
                            )
                    )
            )
            .then(
                Commands.literal("depurar")
                    .requires { it.hasPermission(2) }
                    .then(
                        Commands.literal("agregar")
                            .then(
                                Commands.argument("especie", ResourceLocationArgument.id())
                                    .suggests(allSpeciesSuggestions)
                                    .executes { ctx ->
                                        executeDebugAdd(ctx.source, ResourceLocationArgument.getId(ctx, "especie"), 1)
                                    }
                                    .then(
                                        Commands.argument("cantidad", IntegerArgumentType.integer(1, 50))
                                            .executes { ctx ->
                                                val count = IntegerArgumentType.getInteger(ctx, "cantidad")
                                                executeDebugAdd(ctx.source, ResourceLocationArgument.getId(ctx, "especie"), count)
                                            }
                                    )
                            )
                    )
                    .then(
                        Commands.literal("limpiar")
                            .then(
                                Commands.literal("todos")
                                    .executes { ctx ->
                                        val removed = LegendaryLimitsData.get(ctx.source.server).clearAll()
                                        ctx.source.sendSuccess({
                                            Component.literal("§eSe eliminaron todos los registros ($removed). Usa /legendarios resincronizar para reconstruir desde los jugadores.")
                                        }, true)
                                        1
                                    }
                            )
                            .then(
                                Commands.argument("especie", ResourceLocationArgument.id())
                                    .suggests(limitedSpeciesSuggestions)
                                    .executes { ctx ->
                                        val speciesId = resolveArgSpeciesId(ResourceLocationArgument.getId(ctx, "especie"))
                                        val removed = LegendaryLimitsData.get(ctx.source.server).removeBySpecies(speciesId)
                                        ctx.source.sendSuccess({
                                            Component.literal("§eSe eliminaron $removed registros de §f$speciesId§e.")
                                        }, true)
                                        1
                                    }
                            )
                    )
            )

    private fun executeDebugAdd(source: CommandSourceStack, rawId: ResourceLocation, count: Int): Int {
        val speciesId = resolveArgSpeciesId(rawId)
        val data = LegendaryLimitsData.get(source.server)
        val ownerUuid = (source.entity as? ServerPlayer)?.uuid ?: UUID(0L, 0L)
        val ownerName = "DEBUG(${source.textName})"
        repeat(count) {
            data.upsert(
                pokemonUuid = UUID.randomUUID(),
                speciesId = speciesId,
                ownerUuid = ownerUuid,
                ownerName = ownerName,
                isDebug = true
            )
        }
        val status = LegendaryLimitsService.getLimitStatus(source.server, speciesId)
        source.sendSuccess({
            Component.literal(
                "§e[DEBUG] Añadido(s) $count registro(s) sintético(s) de §f$speciesId§e. " +
                    "Estado actual: §f${status.currentCount}/${status.effectiveLimit} §7(${status.note})"
            )
        }, true)
        return 1
    }

    private fun resolveArgSpeciesId(id: ResourceLocation): String {
        return if (id.namespace == "minecraft") {
            "cobblemon:${id.path}".lowercase()
        } else {
            id.toString().lowercase()
        }
    }
}
