package com.desgraciamon.events

import com.cobblemon.mod.common.api.Priority
import com.cobblemon.mod.common.api.events.CobblemonEvents
import com.cobblemon.mod.common.api.events.battles.BattleFaintedEvent
import com.cobblemon.mod.common.api.events.battles.BattleVictoryEvent
import com.cobblemon.mod.common.api.events.pokemon.PokemonCapturedEvent
import com.cobblemon.mod.common.api.events.pokemon.evolution.EvolutionCompleteEvent
import com.cobblemon.mod.common.battles.actor.PlayerBattleActor
import com.desgraciamon.badges.RctProgressBridge
import com.desgraciamon.economy.CobbleDollarsBridge
import net.fabricmc.api.ModInitializer
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry
import net.fabricmc.fabric.api.networking.v1.S2CPlayChannelEvents
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents
import net.minecraft.server.level.ServerPlayer
import org.slf4j.LoggerFactory
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class TimedEventsMod : ModInitializer {
    private val lastBalances = ConcurrentHashMap<UUID, Long>()
    private val lastDefeatedRct = ConcurrentHashMap<UUID, Set<String>>()
    private val pendingRctReads = ConcurrentHashMap<UUID, Int>()
    private var balancePollTicks = 0

    override fun onInitialize() {
        PayloadTypeRegistry.playS2C().register(EventSyncPayload.TYPE, EventSyncPayload.CODEC)
        PayloadTypeRegistry.playS2C().register(EventNoticePayload.TYPE, EventNoticePayload.CODEC)

        S2CPlayChannelEvents.REGISTER.register { handler, _, _, types ->
            if (types.contains(EventSyncPayload.TYPE.id)) {
                TimedEventManager.syncToPlayer(handler.player)
            }
        }

        CommandRegistrationCallback.EVENT.register { dispatcher, _, _ ->
            EventCommands.register(dispatcher)
        }

        ServerLifecycleEvents.SERVER_STARTED.register { server ->
            TimedEventManager.initForServer(server)
        }

        ServerLifecycleEvents.SERVER_STOPPING.register {
            TimedEventManager.stopServer()
        }

        ServerPlayConnectionEvents.JOIN.register { handler, _, _ ->
            val player = handler.player
            if (CobbleDollarsBridge.isAvailable()) {
                lastBalances[player.uuid] = CobbleDollarsBridge.getBalance(player).toLong()
            }
            pendingRctReads[player.uuid] = 10
            TimedEventManager.onPlayerJoin(player)
        }

        ServerPlayConnectionEvents.DISCONNECT.register { handler, _ ->
            lastBalances.remove(handler.player.uuid)
            lastDefeatedRct.remove(handler.player.uuid)
            pendingRctReads.remove(handler.player.uuid)
        }

        ServerTickEvents.END_SERVER_TICK.register { server ->
            TimedEventManager.tick()

            if (pendingRctReads.isNotEmpty()) {
                val iter = pendingRctReads.entries.iterator()
                while (iter.hasNext()) {
                    val entry = iter.next()
                    val left = entry.value - 1
                    if (left <= 0) {
                        iter.remove()
                        server.playerList.getPlayer(entry.key)?.let { p ->
                            lastDefeatedRct[p.uuid] = RctProgressBridge.readFor(p).defeatedTrainerIds
                        }
                    } else {
                        entry.setValue(left)
                    }
                }
            }

            if (++balancePollTicks % 20 == 0 && CobbleDollarsBridge.isAvailable()) {
                for (player in server.playerList.players) {
                    val current = CobbleDollarsBridge.getBalance(player).toLong()
                    val prev = lastBalances.put(player.uuid, current) ?: continue
                    val delta = current - prev
                    if (delta > 0L) {
                        TimedEventManager.onMoneyEarned(player, delta)
                    } else if (delta < 0L) {
                        TimedEventManager.onMoneySpent(player, -delta)
                    }
                }
            }
        }

        CobblemonEvents.POKEMON_CAPTURED.subscribe(::onPokemonCaptured)
        CobblemonEvents.BATTLE_FAINTED.subscribe(::onPokemonDefeated)
        CobblemonEvents.EVOLUTION_COMPLETE.subscribe(::onPokemonEvolved)
        CobblemonEvents.BATTLE_VICTORY.subscribe(Priority.HIGH, ::onBattleVictory)

        logger.info("Desgraciamon Timed Events inicializado correctamente.")
    }

    private fun onPokemonCaptured(event: PokemonCapturedEvent) {
        TimedEventManager.onPokemonCaptured(event.player, event.pokemon)
    }

    private fun onPokemonDefeated(event: BattleFaintedEvent) {
        val defeatedPokemon = event.killed.originalPokemon
        val defeatedActor = event.battle.actors.firstOrNull { actor ->
            actor.pokemonList.any { it.originalPokemon.uuid == defeatedPokemon.uuid }
        }
        event.battle.actors.filterIsInstance<PlayerBattleActor>()
            .filter { defeatedActor == null || it.getSide() != defeatedActor.getSide() }
            .mapNotNull { it.entity }
            .forEach { player ->
                TimedEventManager.onPokemonDefeated(player, defeatedPokemon)
            }
    }

    private fun onPokemonEvolved(event: EvolutionCompleteEvent) {
        val owner = event.pokemon.getOwnerPlayer() ?: return
        val initialSpeciesId = event.sourcePokemon.species.resourceIdentifier.toString()
        TimedEventManager.onPokemonEvolved(owner, initialSpeciesId)
    }

    private fun onBattleVictory(event: BattleVictoryEvent) {
        val winnerPlayers = event.winners.filterIsInstance<PlayerBattleActor>().mapNotNull { it.entity }
        if (winnerPlayers.isEmpty()) return

        val showdownMeta = runCatching {
            Class.forName("com.desgraciamon.showdownarena.ShowdownArenaCommands")
                .getMethod("getBattleMeta", UUID::class.java)
                .invoke(null, event.battle.battleId)
        }.getOrNull()

        if (showdownMeta != null) {
            winnerPlayers.forEach { TimedEventManager.onShowdownVictory(it) }
            return
        }

        if (event.battle.isPvP) {
            winnerPlayers.forEach { TimedEventManager.onPvpVictory(it) }
            return
        }

        val rctTrainerIds = resolveRctBattleTrainerIds(event.battle.battleId)
        for (player in winnerPlayers) {
            val prevDefeated = lastDefeatedRct[player.uuid].orEmpty()
            val currDefeated = RctProgressBridge.readFor(player).defeatedTrainerIds
            lastDefeatedRct[player.uuid] = currDefeated
            val newlyDefeated = currDefeated - prevDefeated

            when {
                rctTrainerIds.isNotEmpty() -> rctTrainerIds.forEach { TimedEventManager.onRctNpcDefeated(player, it) }
                newlyDefeated.isNotEmpty() -> newlyDefeated.forEach { TimedEventManager.onRctNpcDefeated(player, it) }
            }
        }
    }

    private fun resolveRctBattleTrainerIds(battleId: UUID): List<String> {
        return runCatching {
            val rctClass = Class.forName("com.gitlab.srcmc.rctmod.api.RCTMod")
            val rctInstance = rctClass.getMethod("getInstance").invoke(null) ?: return emptyList()
            val tm = rctInstance.javaClass.getMethod("getTrainerManager").invoke(rctInstance) ?: return emptyList()
            val opt = tm.javaClass.getMethod("getBattle", UUID::class.java).invoke(tm, battleId) as? java.util.Optional<*>
                ?: return emptyList()
            val battle = opt.orElse(null) ?: return emptyList()
            val mobs = battle.javaClass.getMethod("getTrainerSideMobs").invoke(battle) as? Collection<*>
                ?: return emptyList()
            mobs.mapNotNull { mob ->
                if (mob == null) null else runCatching {
                    val data = tm.javaClass.getMethod("getData", mob.javaClass).invoke(tm, mob)
                    data?.javaClass?.getMethod("getTrainerId")?.invoke(data) as? String
                }.getOrNull() ?: runCatching {
                    mob.javaClass.getMethod("getTrainerId").invoke(mob) as? String
                }.getOrNull() ?: ""
            }.ifEmpty { listOf("") }
        }.getOrDefault(emptyList())
    }

    companion object {
        private val logger = LoggerFactory.getLogger("desgraciamon4-events")
    }
}
