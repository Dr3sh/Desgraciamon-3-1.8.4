package com.desgraciamon.badges

import com.cobblemon.mod.common.Cobblemon
import com.cobblemon.mod.common.api.events.CobblemonEvents
import com.cobblemon.mod.common.api.pokedex.PokedexEntryProgress
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies
import com.cobblemon.mod.common.pokemon.Pokemon
import com.google.gson.GsonBuilder
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.core.RegistryAccess
import net.minecraft.nbt.NbtAccounter
import net.minecraft.nbt.NbtIo
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.stats.Stats
import net.minecraft.world.level.storage.LevelResource
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.function.Function

object AutoBadgeManager {

    data class TypeDef(
        val key: String,
        val badgePrefix: String,
        val spanishName: String
    )

    data class LegendaryGroupDef(
        val badgeId: String,
        val displayName: String,
        val requiredSpecies: Set<String>
    )

    data class PlayerProgress(
        val distinctSpecies: LinkedHashSet<String> = LinkedHashSet(),
        val typeCounts: LinkedHashMap<String, Int> = LinkedHashMap(),
        var shinies: Int = 0,
        var legendaries: Int = 0,
        var hasShinyLegendary: Boolean = false,
        var playTimeTicks: Long = 0L
    )

    data class SyncSummary(
        val playersScanned: Int,
        val badgesGranted: Int,
        val badgesRevoked: Int
    )

    data class PlaytimeRule(
        val hours: Long = 0L,
        val badgeId: String = ""
    )

    data class CountRule(
        val count: Int = 0,
        val badgeId: String = ""
    )

    data class LegendaryGroupRule(
        val badgeId: String = "",
        val displayName: String = "",
        val requiredSpecies: List<String> = emptyList()
    )

    data class AutoBadgesConfig(
        var enabled: Boolean = true,
        var playtimeBadges: MutableList<PlaytimeRule>? = null,
        var shinyBadges: MutableList<CountRule>? = null,
        var legendaryShinyBadgeId: String? = null,
        var typeBadges: MutableMap<String, MutableList<CountRule>>? = null,
        var legendaryGroups: MutableList<LegendaryGroupRule>? = null
    )

    data class ReloadReport(
        val totalRules: Int,
        val unknownBadgeIds: List<String>
    )

    val TYPE_DEFS: List<TypeDef> = listOf(
        TypeDef("normal", "tipos/normal", "Normal"),
        TypeDef("fire", "tipos/fire", "Fuego"),
        TypeDef("water", "tipos/water", "Agua"),
        TypeDef("grass", "tipos/planta", "Planta"),
        TypeDef("electric", "tipos/electrico", "Eléctrico"),
        TypeDef("ice", "tipos/hielo", "Hielo"),
        TypeDef("fighting", "tipos/lucha", "Lucha"),
        TypeDef("poison", "tipos/veneno", "Veneno"),
        TypeDef("ground", "tipos/tierra", "Tierra"),
        TypeDef("flying", "tipos/volador", "Volador"),
        TypeDef("psychic", "tipos/psiquico", "Psíquico"),
        TypeDef("bug", "tipos/bicho", "Bicho"),
        TypeDef("rock", "tipos/roca", "Roca"),
        TypeDef("ghost", "tipos/fantasma", "Fantasma"),
        TypeDef("dragon", "tipos/dragon", "Dragón"),
        TypeDef("dark", "tipos/siniestro", "Siniestro"),
        TypeDef("steel", "tipos/acero", "Acero"),
        TypeDef("fairy", "tipos/hada", "Hada")
    )

    private val TYPE_KEYS: Set<String> = TYPE_DEFS.map { it.key }.toSet()
    private val DEFAULT_TYPE_THRESHOLDS: List<Int> = listOf(25, 50, 100)

    private val DEFAULT_PLAYTIME_BADGES: List<PlaytimeRule> = listOf(
        PlaytimeRule(24L, "hitos/tiempo_24h"),
        PlaytimeRule(48L, "hitos/tiempo_48h"),
        PlaytimeRule(72L, "hitos/tiempo_72h"),
        PlaytimeRule(100L, "hitos/tiempo_100h"),
        PlaytimeRule(200L, "hitos/tiempo_200h")
    )

    private val DEFAULT_SHINY_BADGES: List<CountRule> = listOf(
        CountRule(1, "shinies/shiny_1"),
        CountRule(5, "shinies/shiny_5"),
        CountRule(20, "shinies/shiny_20"),
        CountRule(50, "shinies/shiny_50"),
        CountRule(100, "shinies/shiny_100")
    )

    private const val DEFAULT_LEGENDARY_SHINY_BADGE = "legendarios/legendario_shiny"

    private val DEFAULT_LEGENDARY_GROUPS: List<LegendaryGroupDef> = listOf(
        LegendaryGroupDef("legendarios/trio_aves_kanto", "Trío de Aves de Kanto", setOf("articuno", "zapdos", "moltres")),
        LegendaryGroupDef("legendarios/trio_perros_johto", "Trío de Perros de Johto", setOf("raikou", "entei", "suicune")),
        LegendaryGroupDef("legendarios/duo_torre_johto", "Dúo de la Torre de Johto", setOf("lugia", "hooh")),
        LegendaryGroupDef("legendarios/trio_regis", "Trío de Regis", setOf("regirock", "regice", "registeel")),
        LegendaryGroupDef("legendarios/duo_eon_hoenn", "Dúo Eón de Hoenn", setOf("latias", "latios")),
        LegendaryGroupDef("legendarios/trio_clima_hoenn", "Trío del Clima de Hoenn", setOf("kyogre", "groudon", "rayquaza")),
        LegendaryGroupDef("legendarios/trio_lago_sinnoh", "Trío del Lago de Sinnoh", setOf("uxie", "mesprit", "azelf")),
        LegendaryGroupDef("legendarios/trio_creacion_sinnoh", "Trío de la Creación de Sinnoh", setOf("dialga", "palkia", "giratina")),
        LegendaryGroupDef("legendarios/trio_espadas_teselia", "Trío de Espadas de Teselia", setOf("cobalion", "terrakion", "virizion")),
        LegendaryGroupDef("legendarios/trio_nubes_teselia", "Trío de Nubes de Teselia", setOf("tornadus", "thundurus", "landorus")),
        LegendaryGroupDef("legendarios/trio_tao_teselia", "Trío Tao de Teselia", setOf("reshiram", "zekrom", "kyurem")),
        LegendaryGroupDef("legendarios/trio_aura_kalos", "Trío del Aura de Kalos", setOf("xerneas", "yveltal", "zygarde")),
        LegendaryGroupDef("legendarios/guardianes_tapu", "Guardianes Tapu", setOf("tapukoko", "tapulele", "tapubulu", "tapufini")),
        LegendaryGroupDef("legendarios/trio_luz_alola", "Trío de la Luz de Alola", setOf("solgaleo", "lunala", "necrozma")),
        LegendaryGroupDef("legendarios/heroes_galar", "Héroes de Galar", setOf("zacian", "zamazenta", "eternatus")),
        LegendaryGroupDef("legendarios/tesoros_ruina_paldea", "Tesoros de la Ruina de Paldea", setOf("wochien", "chienpao", "tinglu", "chiyu")),
        LegendaryGroupDef("legendarios/paradoja_paldea", "Paradoja de Paldea", setOf("koraidon", "miraidon"))
    )

    private fun defaultTypeRulesMap(): Map<String, List<CountRule>> {
        val out = LinkedHashMap<String, List<CountRule>>(TYPE_DEFS.size)
        for (td in TYPE_DEFS) {
            out[td.key] = DEFAULT_TYPE_THRESHOLDS.map { t -> CountRule(t, "${td.badgePrefix}_$t") }
        }
        return out
    }

    @Volatile
    private var activePlaytimeRules: List<PlaytimeRule> = DEFAULT_PLAYTIME_BADGES

    @Volatile
    private var activeShinyRules: List<CountRule> = DEFAULT_SHINY_BADGES

    @Volatile
    private var activeLegendaryShinyBadgeId: String = DEFAULT_LEGENDARY_SHINY_BADGE

    @Volatile
    private var activeTypeRules: Map<String, List<CountRule>> = defaultTypeRulesMap()

    @Volatile
    private var activeLegendaryGroups: List<LegendaryGroupDef> = DEFAULT_LEGENDARY_GROUPS

    fun activePlaytimeBadges(): List<PlaytimeRule> = activePlaytimeRules
    fun activeShinyBadges(): List<CountRule> = activeShinyRules
    fun typeThresholdsFor(typeKey: String): List<Int> =
        activeTypeRules[typeKey.lowercase(Locale.ROOT)]?.map { it.count }?.filter { it > 0 }?.distinct()?.sorted()
            ?.takeIf { it.isNotEmpty() } ?: DEFAULT_TYPE_THRESHOLDS

    private val gson = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()
    private val progressByPlayer = ConcurrentHashMap<UUID, PlayerProgress>()
    private val lastBroadcastMs = ConcurrentHashMap<String, Long>()
    private const val BROADCAST_COOLDOWN_MS = 60_000L
    private val saveExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "desgraciamon-badges-io").apply { isDaemon = true }
    }

    @Volatile
    private var progressFile: File? = null

    @Volatile
    private var configFile: File? = null

    @Volatile
    var autoGrantEnabled: Boolean = true
        private set

    @Volatile
    private var activeServer: MinecraftServer? = null

    @Volatile
    private var listenersRegistered = false

    private var tickCounter = 0

    fun registerSharedServices() {
        FabricLoader.getInstance().objectShare.put(
            "desgraciamon:type_counts",
            Function<UUID, Map<String, Int>> { uuid ->
                val srv = activeServer
                if (srv != null) getTypeCounts(srv, uuid) else LinkedHashMap(progressByPlayer[uuid]?.typeCounts ?: emptyMap())
            }
        )
    }

    @Volatile
    private var legacyConfigFile: File? = null

    fun initForServer(server: MinecraftServer) {
        activeServer = server
        val worldRoot = server.getWorldPath(LevelResource.ROOT)
        val dir = worldRoot.resolve("data/desgraciamon4_badges").toFile()
        dir.mkdirs()
        progressFile = File(dir, "progress.json")
        legacyConfigFile = File(dir, "auto_badges_config.json")
        configFile = FabricLoader.getInstance().configDir.resolve("desgraciamon4_badges/auto_badges.json").toFile()
        loadConfig()
        loadProgress()
        registerListenersOnce()
    }

    fun setAutoGrantEnabled(enabled: Boolean) {
        autoGrantEnabled = enabled
        saveConfig()
    }

    fun onServerStarted(server: MinecraftServer) {
        activeServer = server
        val summary = syncAllPlayers(server, notify = false)
        BadgesMod.LOGGER.info(
            "AutoBadgeManager backfill completado (autoGrantEnabled={}): {} jugadores escaneados, {} insignias otorgadas, {} revocadas.",
            autoGrantEnabled,
            summary.playersScanned,
            summary.badgesGranted,
            summary.badgesRevoked
        )
    }

    fun resetServer() {
        saveProgress(sync = true)
        saveConfig()
        activeServer = null
        progressFile = null
        configFile = null
        legacyConfigFile = null
        progressByPlayer.clear()
        lastBroadcastMs.clear()
        tickCounter = 0
    }

    private fun registerListenersOnce() {
        if (listenersRegistered) return
        listenersRegistered = true

        runCatching {
            CobblemonEvents.POKEMON_CAPTURED.subscribe { event ->
                val player = event.player
                val srv = player.server ?: activeServer ?: return@subscribe
                srv.execute {
                    onPokemonAcquired(srv, player, event.pokemon, isCaptureOrHatch = true)
                }
            }
            CobblemonEvents.EVOLUTION_COMPLETE.subscribe { event ->
                val player = event.pokemon.getOwnerPlayer() ?: return@subscribe
                val srv = player.server ?: activeServer ?: return@subscribe
                srv.execute {
                    onPokemonAcquired(srv, player, event.pokemon, isCaptureOrHatch = false)
                }
            }
            CobblemonEvents.HATCH_EGG_POST.subscribe { event ->
                val player = event.player
                val srv = player.server ?: activeServer ?: return@subscribe
                srv.execute {
                    onPokemonAcquired(srv, player, event.pokemon, isCaptureOrHatch = true)
                }
            }
            CobblemonEvents.POKEMON_RELEASED_EVENT_POST.subscribe { event ->
                val player = event.player
                val srv = player.server ?: activeServer ?: return@subscribe
                srv.execute {
                    reconcileLegendaryGroupsForPlayer(srv, player.uuid, notify = true)
                }
            }
            CobblemonEvents.TRADE_EVENT_POST.subscribe { event ->
                val srv = activeServer ?: return@subscribe
                val p1Uuid = event.tradeParticipant1.uuid
                val p2Uuid = event.tradeParticipant2.uuid
                srv.execute {
                    srv.playerList.getPlayer(p1Uuid)?.let { onPokemonAcquired(srv, it, event.tradeParticipant2Pokemon, isCaptureOrHatch = false) }
                        ?: reconcileLegendaryGroupsForPlayer(srv, p1Uuid, notify = true)
                    srv.playerList.getPlayer(p2Uuid)?.let { onPokemonAcquired(srv, it, event.tradeParticipant1Pokemon, isCaptureOrHatch = false) }
                        ?: reconcileLegendaryGroupsForPlayer(srv, p2Uuid, notify = true)
                    reconcileAllLegendaryGroups(srv, notify = true)
                }
            }
        }.onFailure { e ->
            BadgesMod.LOGGER.warn("No se pudieron registrar todos los listeners de Cobblemon en AutoBadgeManager: ${e.message}")
        }

        ServerTickEvents.END_SERVER_TICK.register { server ->
            tickCounter++
            if (tickCounter % 200 == 0) {
                reconcileOnlineLegendaryGroups(server, notify = true)
            }
            if (tickCounter % 1200 == 0) {
                for (player in server.playerList.players) {
                    refreshPlaytimeAndEvaluate(server, player, notify = true)
                }
                saveProgress()
            }
        }
    }

    fun onPlayerJoin(server: MinecraftServer, player: ServerPlayer) {
        val existing = progressByPlayer[player.uuid]
        if (existing != null) {
            // Player already loaded/backfilled at startup: avoid reading Discord NBT from disk on join
            existing.playTimeTicks = readPlayTimeTicks(server, player, player.uuid)
            if (autoGrantEnabled) {
                var changed = evaluatePermanentBadges(server, player.uuid, existing, notify = false) > 0
                val (lg, lr) = reconcileLegendaryGroupsForPlayer(server, player.uuid, notify = false)
                if (lg > 0 || lr > 0) changed = true
                if (changed) {
                    BadgeNetwork.syncAll(server, includeIcons = false)
                    saveProgress()
                }
            }
            return
        }
        // First time seen: silent full sync avoids flooding global chat or freezing later joins
        syncPlayer(server, player.uuid, onlinePlayer = player, notify = false)
        saveProgress()
    }

    private fun onPokemonAcquired(
        server: MinecraftServer,
        player: ServerPlayer,
        pokemon: Pokemon,
        isCaptureOrHatch: Boolean
    ) {
        val uuid = player.uuid
        val prog = progressByPlayer.computeIfAbsent(uuid) { PlayerProgress() }
        val speciesKey = normalizeSpeciesKey(pokemon.species.resourceIdentifier.toString())
        val isNewSpecies = prog.distinctSpecies.add(speciesKey)

        if (isCaptureOrHatch && pokemon.shiny) {
            prog.shinies += 1
        }
        if (pokemon.shiny && (pokemon.isLegendary() || pokemon.isMythical())) {
            prog.hasShinyLegendary = true
        }

        // Also union with current PC + Party so owned counts stay accurate
        val owned = collectOwnedPokemon(server, uuid)
        val ownedShinies = owned.count { it.shiny }
        val ownedLegendaries = owned.count { it.isLegendary() || it.isMythical() }
        if (ownedShinies > prog.shinies) prog.shinies = ownedShinies
        if (ownedLegendaries > prog.legendaries) prog.legendaries = ownedLegendaries
        if (owned.any { it.shiny && (it.isLegendary() || it.isMythical()) }) {
            prog.hasShinyLegendary = true
        }
        for (p in owned) {
            prog.distinctSpecies.add(normalizeSpeciesKey(p.species.resourceIdentifier.toString()))
        }

        if (isNewSpecies || prog.typeCounts.isEmpty()) {
            recomputeTypeCounts(prog, owned, uuid)
        }

        prog.playTimeTicks = readPlayTimeTicks(server, player, uuid)

        if (autoGrantEnabled) {
            val granted = evaluatePermanentBadges(server, uuid, prog, notify = true)
            val (legGranted, legRevoked) = reconcileLegendaryGroupsForPlayer(server, uuid, notify = true)
            if (granted > 0 || legGranted > 0 || legRevoked > 0) {
                BadgeNetwork.syncAll(server, includeIcons = false)
            }
        }
        saveProgress()
    }

    fun syncAllPlayers(server: MinecraftServer, notify: Boolean): SyncSummary {
        val allUuids = collectAllKnownPlayerUuids(server)
        val bridgeStats = readDiscordBridgeStats(server)
        var totalGranted = 0
        var totalRevoked = 0

        for (uuid in allUuids) {
            val online = server.playerList.getPlayer(uuid)
            val (g, _) = syncPlayerInternal(server, uuid, online, bridgeStats[uuid], notify, checkLegendaryGroups = false)
            totalGranted += g
        }

        if (autoGrantEnabled) {
            val (lg, lr) = reconcileAllLegendaryGroups(server, allUuids, notify)
            totalGranted += lg
            totalRevoked += lr
        }

        saveProgress()
        if (totalGranted > 0 || totalRevoked > 0) {
            BadgeNetwork.syncAll(server, includeIcons = false)
        }
        return SyncSummary(allUuids.size, totalGranted, totalRevoked)
    }

    fun syncPlayer(server: MinecraftServer, uuid: UUID, onlinePlayer: ServerPlayer? = null, notify: Boolean = true): Pair<Int, Int> {
        val bridgeStats = readDiscordBridgeStats(server)[uuid]
        val result = syncPlayerInternal(server, uuid, onlinePlayer ?: server.playerList.getPlayer(uuid), bridgeStats, notify, checkLegendaryGroups = true)
        if (result.first > 0 || result.second > 0) {
            BadgeNetwork.syncAll(server, includeIcons = false)
        }
        return result
    }

    private fun syncPlayerInternal(
        server: MinecraftServer,
        uuid: UUID,
        onlinePlayer: ServerPlayer?,
        bridgeRecord: BridgePlayerStats?,
        notify: Boolean,
        checkLegendaryGroups: Boolean
    ): Pair<Int, Int> {
        val prog = progressByPlayer.computeIfAbsent(uuid) { PlayerProgress() }

        // 1. Cobblemon Pokedex OWNED species
        runCatching {
            val dex = Cobblemon.playerDataManager.getPokedexData(uuid)
            for ((speciesId, record) in dex.speciesRecords) {
                if (record.getKnowledge() == PokedexEntryProgress.OWNED) {
                    prog.distinctSpecies.add(normalizeSpeciesKey(speciesId.toString()))
                }
            }
        }

        // 2. Current PC + Party
        val owned = collectOwnedPokemon(server, uuid)
        for (p in owned) {
            prog.distinctSpecies.add(normalizeSpeciesKey(p.species.resourceIdentifier.toString()))
            if (p.shiny && (p.isLegendary() || p.isMythical())) {
                prog.hasShinyLegendary = true
            }
        }

        val ownedShinies = owned.count { it.shiny }
        val ownedLegendaries = owned.count { it.isLegendary() || it.isMythical() }
        val bridgeShinies = bridgeRecord?.shinies ?: 0
        val bridgeLegendaries = bridgeRecord?.legendaries ?: 0

        prog.shinies = maxOf(prog.shinies, ownedShinies, bridgeShinies)
        prog.legendaries = maxOf(prog.legendaries, ownedLegendaries, bridgeLegendaries)
        prog.playTimeTicks = readPlayTimeTicks(server, onlinePlayer, uuid)

        recomputeTypeCounts(prog, owned, uuid)

        if (!autoGrantEnabled) {
            return 0 to 0
        }

        var granted = evaluatePermanentBadges(server, uuid, prog, notify)
        var revoked = 0
        if (checkLegendaryGroups) {
            val (lg, lr) = reconcileLegendaryGroupsForPlayer(server, uuid, notify)
            granted += lg
            revoked += lr
        }
        return granted to revoked
    }

    private fun refreshPlaytimeAndEvaluate(server: MinecraftServer, player: ServerPlayer, notify: Boolean) {
        val prog = progressByPlayer.computeIfAbsent(player.uuid) { PlayerProgress() }
        prog.playTimeTicks = readPlayTimeTicks(server, player, player.uuid)
        if (!autoGrantEnabled) return
        val hours = prog.playTimeTicks / 72_000L
        var granted = 0
        for (rule in activePlaytimeRules) {
            if (hours >= rule.hours && grantIfAvailable(server, player.uuid, rule.badgeId, notify)) {
                granted++
            }
        }
        if (granted > 0) {
            BadgeNetwork.syncAll(server, includeIcons = false)
        }
    }

    private fun evaluatePermanentBadges(
        server: MinecraftServer,
        uuid: UUID,
        prog: PlayerProgress,
        notify: Boolean
    ): Int {
        var granted = 0

        // 1. Type badges (configurable thresholds and exact badge IDs per type; dual types count in both)
        val typeRules = activeTypeRules
        for ((typeKey, rules) in typeRules) {
            val count = prog.typeCounts[typeKey] ?: 0
            for (rule in rules) {
                if (count >= rule.count && grantIfAvailable(server, uuid, rule.badgeId, notify)) {
                    granted++
                }
            }
        }

        // 2. Playtime badges
        val hours = prog.playTimeTicks / 72_000L
        for (rule in activePlaytimeRules) {
            if (hours >= rule.hours && grantIfAvailable(server, uuid, rule.badgeId, notify)) {
                granted++
            }
        }

        // 3. Shiny badges
        for (rule in activeShinyRules) {
            if (prog.shinies >= rule.count && grantIfAvailable(server, uuid, rule.badgeId, notify)) {
                granted++
            }
        }

        // 4. Legendary shiny badge
        val legShinyId = activeLegendaryShinyBadgeId
        if (legShinyId.isNotEmpty() && prog.hasShinyLegendary && grantIfAvailable(server, uuid, legShinyId, notify)) {
            granted++
        }

        return granted
    }

    private fun reconcileOnlineLegendaryGroups(server: MinecraftServer, notify: Boolean) {
        if (!autoGrantEnabled) return
        val onlinePlayers = server.playerList.players
        if (onlinePlayers.isEmpty()) return
        val onlineUuids = onlinePlayers.map { it.uuid }.toSet()
        val ownedCache = HashMap<UUID, Set<String>>()
        fun ownedOf(u: UUID): Set<String> = ownedCache.computeIfAbsent(u) { ownedSpeciesShortNames(server, it) }

        var changed = false
        for (group in activeLegendaryGroups) {
            if (!TextCatalog.badgeExists(group.badgeId)) continue
            val holders = BadgeData.holdersOf(group.badgeId)
            var activeHolder: UUID? = null
            for (holder in holders) {
                // Skip disk PC reads for offline holders during periodic 10s ticks (offline players cannot trade/release)
                if (holder !in onlineUuids) {
                    if (activeHolder == null) {
                        activeHolder = holder
                    }
                    continue
                }
                if (ownedOf(holder).containsAll(group.requiredSpecies)) {
                    if (activeHolder == null) {
                        activeHolder = holder
                    } else if (BadgeData.revoke(holder, group.badgeId)) {
                        notifyRevoked(server, holder, group.badgeId, notify)
                        changed = true
                    }
                } else {
                    if (BadgeData.revoke(holder, group.badgeId)) {
                        notifyRevoked(server, holder, group.badgeId, notify)
                        changed = true
                    }
                }
            }
            if (activeHolder == null) {
                for (candidate in onlineUuids) {
                    if (ownedOf(candidate).containsAll(group.requiredSpecies)) {
                        if (grantIfAvailable(server, candidate, group.badgeId, notify)) {
                            changed = true
                        }
                        break
                    }
                }
            }
        }
        if (changed) {
            BadgeNetwork.syncAll(server, includeIcons = false)
        }
    }

    private fun reconcileLegendaryGroupsForPlayer(
        server: MinecraftServer,
        uuid: UUID,
        notify: Boolean
    ): Pair<Int, Int> {
        if (!autoGrantEnabled) return 0 to 0
        var granted = 0
        var revoked = 0
        val playerOwned = ownedSpeciesShortNames(server, uuid)

        for (group in activeLegendaryGroups) {
            if (!TextCatalog.badgeExists(group.badgeId)) continue
            val holders = BadgeData.holdersOf(group.badgeId)

            // Revoke from any current holder who no longer owns all required legendaries
            var validHolder: UUID? = null
            for (holder in holders) {
                val owned = if (holder == uuid) playerOwned else ownedSpeciesShortNames(server, holder)
                if (owned.containsAll(group.requiredSpecies)) {
                    if (validHolder == null) {
                        validHolder = holder
                    } else if (BadgeData.revoke(holder, group.badgeId)) {
                        notifyRevoked(server, holder, group.badgeId, notify)
                        revoked++
                    }
                } else {
                    if (BadgeData.revoke(holder, group.badgeId)) {
                        notifyRevoked(server, holder, group.badgeId, notify)
                        revoked++
                    }
                }
            }

            // If available, grant to this player if they own all required legendaries; otherwise check online players
            if (validHolder == null) {
                if (playerOwned.containsAll(group.requiredSpecies)) {
                    if (grantIfAvailable(server, uuid, group.badgeId, notify)) {
                        granted++
                    }
                } else {
                    for (other in server.playerList.players) {
                        if (other.uuid == uuid) continue
                        if (ownedSpeciesShortNames(server, other.uuid).containsAll(group.requiredSpecies)) {
                            if (grantIfAvailable(server, other.uuid, group.badgeId, notify)) {
                                granted++
                            }
                            break
                        }
                    }
                }
            }
        }
        return granted to revoked
    }

    private fun reconcileAllLegendaryGroups(
        server: MinecraftServer,
        candidateUuids: Set<UUID> = collectAllKnownPlayerUuids(server),
        notify: Boolean
    ): Pair<Int, Int> {
        var granted = 0
        var revoked = 0

        val ownedCache = HashMap<UUID, Set<String>>()
        fun ownedOf(u: UUID): Set<String> = ownedCache.computeIfAbsent(u) { ownedSpeciesShortNames(server, it) }

        for (group in activeLegendaryGroups) {
            if (!TextCatalog.badgeExists(group.badgeId)) continue
            val holders = BadgeData.holdersOf(group.badgeId)
            var validHolder: UUID? = null
            for (holder in holders) {
                if (ownedOf(holder).containsAll(group.requiredSpecies)) {
                    if (validHolder == null) {
                        validHolder = holder
                    } else if (BadgeData.revoke(holder, group.badgeId)) {
                        notifyRevoked(server, holder, group.badgeId, notify)
                        revoked++
                    }
                } else {
                    if (BadgeData.revoke(holder, group.badgeId)) {
                        notifyRevoked(server, holder, group.badgeId, notify)
                        revoked++
                    }
                }
            }

            if (validHolder == null) {
                for (candidate in candidateUuids) {
                    if (ownedOf(candidate).containsAll(group.requiredSpecies)) {
                        if (grantIfAvailable(server, candidate, group.badgeId, notify)) {
                            granted++
                        }
                        break
                    }
                }
            }
        }
        return granted to revoked
    }

    private fun grantIfAvailable(
        server: MinecraftServer,
        uuid: UUID,
        badgeId: String,
        notify: Boolean
    ): Boolean {
        if (!TextCatalog.badgeExists(badgeId)) return false
        if (BadgeData.hasUnlocked(uuid, badgeId)) return false
        val added = BadgeData.grant(uuid, badgeId)
        if (!added) return false

        if (notify) {
            val now = System.currentTimeMillis()
            val cooldownKey = "$uuid:$badgeId"
            val prev = lastBroadcastMs[cooldownKey] ?: 0L
            val canBroadcast = (now - prev) >= BROADCAST_COOLDOWN_MS
            if (canBroadcast) {
                lastBroadcastMs[cooldownKey] = now
            }

            val online = server.playerList.getPlayer(uuid)
            val playerName = online?.gameProfile?.name ?: resolvePlayerName(server, uuid)
            val badgeComp = TextCatalog.badgeComponent(badgeId, withHover = true)
            val nameComp = RichText.parse(TextCatalog.badgeNameRaw(badgeId))
            if (canBroadcast) {
                val broadcast = TextCatalog.component(
                    "badge.unlocked.broadcast",
                    "player" to playerName,
                    "badge" to badgeComp,
                    "name" to nameComp
                )
                server.playerList.broadcastSystemMessage(broadcast, false)
            }
            if (online != null) {
                val personal = TextCatalog.component(
                    "badge.unlocked.personal",
                    "badge" to badgeComp,
                    "name" to nameComp,
                    "key" to "F7"
                )
                online.sendSystemMessage(personal)
            }
        }
        return true
    }

    private fun notifyRevoked(server: MinecraftServer, uuid: UUID, badgeId: String, notify: Boolean) {
        if (!notify) return
        val online = server.playerList.getPlayer(uuid) ?: return
        val badgeComp = TextCatalog.badgeComponent(badgeId, withHover = true)
        val nameComp = RichText.parse(TextCatalog.badgeNameRaw(badgeId))
        val msg = RichText.parse(
            "<color=#FF6666>Has perdido la insignia</color> {badge} {name} <color=#FF6666>porque ya no tienes todos los legendarios del grupo en tu PC o equipo.</color>",
            mapOf("badge" to badgeComp, "name" to nameComp)
        )
        online.sendSystemMessage(msg)
    }

    fun getPlayerProgress(server: MinecraftServer, uuid: UUID, onlinePlayer: ServerPlayer? = null): PlayerProgress {
        val existing = progressByPlayer[uuid]
        if (existing == null || existing.typeCounts.isEmpty()) {
            syncPlayerInternal(server, uuid, onlinePlayer ?: server.playerList.getPlayer(uuid), readDiscordBridgeStats(server)[uuid], notify = false, checkLegendaryGroups = false)
        } else {
            existing.playTimeTicks = readPlayTimeTicks(server, onlinePlayer ?: server.playerList.getPlayer(uuid), uuid)
        }
        return progressByPlayer.computeIfAbsent(uuid) { PlayerProgress() }
    }

    fun getTypeCounts(server: MinecraftServer, uuid: UUID): Map<String, Int> {
        val prog = getPlayerProgress(server, uuid)
        val out = LinkedHashMap<String, Int>(TYPE_DEFS.size)
        for (td in TYPE_DEFS) {
            out[td.key] = prog.typeCounts[td.key] ?: 0
        }
        return out
    }

    private fun recomputeTypeCounts(prog: PlayerProgress, owned: List<Pokemon>, uuid: UUID) {
        // Map speciesId -> set of elemental type keys (base species + owned regional forms from Pokédex and PC/Party)
        val speciesTypes = HashMap<String, MutableSet<String>>()
        val dex = runCatching { Cobblemon.playerDataManager.getPokedexData(uuid) }.getOrNull()

        for (speciesKey in prog.distinctSpecies) {
            val rl = ResourceLocation.tryParse(speciesKey) ?: continue
            val species = runCatching { PokemonSpecies.getByIdentifier(rl) }.getOrNull() ?: continue
            val set = speciesTypes.computeIfAbsent(speciesKey) { LinkedHashSet() }
            for (t in species.types) {
                val tk = t.name.lowercase(Locale.ROOT)
                if (tk in TYPE_KEYS) set.add(tk)
            }
            // Include regional form types registered as OWNED in the player's Pokédex
            val dexRecord = dex?.speciesRecords?.get(rl)
            if (dexRecord != null) {
                for (form in species.forms) {
                    val formRec = runCatching { dexRecord.getFormRecord(form.name) }.getOrNull()
                    if (formRec != null && formRec.knowledge == PokedexEntryProgress.OWNED) {
                        for (t in form.types) {
                            val tk = t.name.lowercase(Locale.ROOT)
                            if (tk in TYPE_KEYS) set.add(tk)
                        }
                    }
                }
            }
        }
        // Include form-specific types for any currently owned Pokemon (e.g. Alolan/Hisuian forms)
        for (p in owned) {
            val speciesKey = normalizeSpeciesKey(p.species.resourceIdentifier.toString())
            val set = speciesTypes.computeIfAbsent(speciesKey) { LinkedHashSet() }
            for (t in p.types) {
                val tk = t.name.lowercase(Locale.ROOT)
                if (tk in TYPE_KEYS) set.add(tk)
            }
        }

        val counts = LinkedHashMap<String, Int>(TYPE_DEFS.size)
        for (td in TYPE_DEFS) counts[td.key] = 0
        for ((_, types) in speciesTypes) {
            for (tk in types) {
                counts[tk] = (counts[tk] ?: 0) + 1
            }
        }
        prog.typeCounts.clear()
        prog.typeCounts.putAll(counts)
    }

    private fun collectOwnedPokemon(server: MinecraftServer, uuid: UUID): List<Pokemon> {
        val reg: RegistryAccess = server.registryAccess()
        val pc = runCatching { Cobblemon.storage.getPC(uuid, reg).toList() }.getOrNull() ?: emptyList()
        val party = runCatching { Cobblemon.storage.getParty(uuid, reg).toList() }.getOrNull() ?: emptyList()
        return pc + party
    }

    private fun ownedSpeciesShortNames(server: MinecraftServer, uuid: UUID): Set<String> {
        val owned = collectOwnedPokemon(server, uuid)
        val out = HashSet<String>(owned.size)
        for (p in owned) {
            out.add(normalizeShortSpecies(p.species.resourceIdentifier.path))
        }
        return out
    }

    private fun normalizeShortSpecies(raw: String): String =
        raw.trim().lowercase(Locale.ROOT).replace("_", "").replace("-", "")

    private fun normalizeSpeciesKey(raw: String): String {
        val lower = raw.trim().lowercase(Locale.ROOT)
        return if (':' in lower) lower else "cobblemon:$lower"
    }

    fun readPlayTimeTicks(server: MinecraftServer, onlinePlayer: ServerPlayer?, uuid: UUID): Long {
        if (onlinePlayer != null) {
            return onlinePlayer.stats.getValue(Stats.CUSTOM.get(Stats.PLAY_TIME)).toLong().coerceAtLeast(0L)
        }
        val statsFile = server.getWorldPath(LevelResource.ROOT).resolve("stats").resolve("$uuid.json")
        if (!Files.exists(statsFile)) return 0L
        return runCatching {
            val root = JsonParser.parseString(Files.readString(statsFile, StandardCharsets.UTF_8)).asJsonObject
            val custom = root.getAsJsonObject("stats")?.getAsJsonObject("minecraft:custom") ?: return@runCatching 0L
            custom.get("minecraft:play_time")?.asLong
                ?: custom.get("minecraft:play_one_minute")?.asLong
                ?: 0L
        }.getOrDefault(0L).coerceAtLeast(0L)
    }

    fun readDeaths(server: MinecraftServer, onlinePlayer: ServerPlayer?, uuid: UUID): Int {
        if (onlinePlayer != null) {
            return onlinePlayer.stats.getValue(Stats.CUSTOM.get(Stats.DEATHS)).coerceAtLeast(0)
        }
        val statsFile = server.getWorldPath(LevelResource.ROOT).resolve("stats").resolve("$uuid.json")
        if (!Files.exists(statsFile)) return 0
        return runCatching {
            val root = JsonParser.parseString(Files.readString(statsFile, StandardCharsets.UTF_8)).asJsonObject
            val custom = root.getAsJsonObject("stats")?.getAsJsonObject("minecraft:custom") ?: return@runCatching 0
            custom.get("minecraft:deaths")?.asInt ?: 0
        }.getOrDefault(0).coerceAtLeast(0)
    }

    private fun collectAllKnownPlayerUuids(server: MinecraftServer): Set<UUID> {
        val uuids = LinkedHashSet<UUID>()
        server.playerList.players.forEach { uuids.add(it.uuid) }
        uuids.addAll(BadgeData.allTrackedUuids())
        uuids.addAll(progressByPlayer.keys)

        val worldRoot = server.getWorldPath(LevelResource.ROOT)
        val statsDir = worldRoot.resolve("stats")
        if (Files.isDirectory(statsDir)) {
            runCatching {
                Files.list(statsDir).use { stream ->
                    stream.forEach { p ->
                        val name = p.fileName.toString()
                        if (name.endsWith(".json")) {
                            runCatching { UUID.fromString(name.removeSuffix(".json")) }.getOrNull()?.let { uuids.add(it) }
                        }
                    }
                }
            }
        }
        val playerDataDir = worldRoot.resolve("playerdata")
        if (Files.isDirectory(playerDataDir)) {
            runCatching {
                Files.list(playerDataDir).use { stream ->
                    stream.forEach { p ->
                        val name = p.fileName.toString()
                        if (name.endsWith(".dat")) {
                            runCatching { UUID.fromString(name.removeSuffix(".dat")) }.getOrNull()?.let { uuids.add(it) }
                        }
                    }
                }
            }
        }
        return uuids
    }

    private data class BridgePlayerStats(val shinies: Int, val legendaries: Int)

    private fun readDiscordBridgeStats(server: MinecraftServer): Map<UUID, BridgePlayerStats> {
        val result = HashMap<UUID, BridgePlayerStats>()
        val datPath = server.getWorldPath(LevelResource.ROOT).resolve("data").resolve("desgraciamon4_discord_bridge.dat")
        if (!Files.exists(datPath)) return result
        runCatching {
            val root = NbtIo.readCompressed(datPath, NbtAccounter.unlimitedHeap())
            val data = root.getCompound("data")
            val statsTag = data.getCompound("stats")
            for (key in statsTag.allKeys) {
                val uuid = runCatching { UUID.fromString(key) }.getOrNull() ?: continue
                val entry = statsTag.getCompound(key)
                result[uuid] = BridgePlayerStats(
                    shinies = entry.getInt("shinies"),
                    legendaries = entry.getInt("legendaries")
                )
            }
        }
        return result
    }

    private fun resolvePlayerName(server: MinecraftServer, uuid: UUID): String {
        server.playerList.getPlayer(uuid)?.let { return it.gameProfile.name }
        server.profileCache?.get(uuid)?.orElse(null)?.name?.let { return it }
        return uuid.toString().substring(0, 8)
    }

    private fun normalizeBadgeId(raw: String?): String =
        raw?.trim()?.lowercase(Locale.ROOT) ?: ""

    private fun buildSnapshotConfig(): AutoBadgesConfig {
        val typeMap = LinkedHashMap<String, MutableList<CountRule>>(activeTypeRules.size)
        for ((k, v) in activeTypeRules) {
            typeMap[k] = v.map { CountRule(it.count, it.badgeId) }.toMutableList()
        }
        return AutoBadgesConfig(
            enabled = autoGrantEnabled,
            playtimeBadges = activePlaytimeRules.map { PlaytimeRule(it.hours, it.badgeId) }.toMutableList(),
            shinyBadges = activeShinyRules.map { CountRule(it.count, it.badgeId) }.toMutableList(),
            legendaryShinyBadgeId = activeLegendaryShinyBadgeId,
            typeBadges = typeMap,
            legendaryGroups = activeLegendaryGroups.map {
                LegendaryGroupRule(it.badgeId, it.displayName, it.requiredSpecies.toList())
            }.toMutableList()
        )
    }

    private fun resetToDefaults(enabled: Boolean = true) {
        autoGrantEnabled = enabled
        activePlaytimeRules = DEFAULT_PLAYTIME_BADGES
        activeShinyRules = DEFAULT_SHINY_BADGES
        activeLegendaryShinyBadgeId = DEFAULT_LEGENDARY_SHINY_BADGE
        activeTypeRules = defaultTypeRulesMap()
        activeLegendaryGroups = DEFAULT_LEGENDARY_GROUPS
    }

    private fun applyParsedConfig(cfg: AutoBadgesConfig) {
        autoGrantEnabled = cfg.enabled

        activePlaytimeRules = cfg.playtimeBadges?.mapNotNull { r ->
            val id = normalizeBadgeId(r.badgeId)
            if (r.hours > 0L && id.isNotEmpty()) PlaytimeRule(r.hours, id) else null
        }?.sortedBy { it.hours } ?: DEFAULT_PLAYTIME_BADGES

        activeShinyRules = cfg.shinyBadges?.mapNotNull { r ->
            val id = normalizeBadgeId(r.badgeId)
            if (r.count > 0 && id.isNotEmpty()) CountRule(r.count, id) else null
        }?.sortedBy { it.count } ?: DEFAULT_SHINY_BADGES

        activeLegendaryShinyBadgeId = if (cfg.legendaryShinyBadgeId != null) {
            normalizeBadgeId(cfg.legendaryShinyBadgeId)
        } else {
            DEFAULT_LEGENDARY_SHINY_BADGE
        }

        val parsedTypes = cfg.typeBadges
        if (parsedTypes != null) {
            val out = LinkedHashMap<String, List<CountRule>>(parsedTypes.size)
            for ((rawKey, list) in parsedTypes) {
                val tk = rawKey.trim().lowercase(Locale.ROOT)
                if (tk.isEmpty()) continue
                val rules = list.mapNotNull { r ->
                    val id = normalizeBadgeId(r.badgeId)
                    if (r.count > 0 && id.isNotEmpty()) CountRule(r.count, id) else null
                }.sortedBy { it.count }
                out[tk] = rules
            }
            activeTypeRules = out
        } else {
            activeTypeRules = defaultTypeRulesMap()
        }

        activeLegendaryGroups = cfg.legendaryGroups?.mapNotNull { g ->
            val id = normalizeBadgeId(g.badgeId)
            val species = g.requiredSpecies.map { normalizeShortSpecies(it) }.filter { it.isNotEmpty() }.toSet()
            if (id.isNotEmpty() && species.isNotEmpty()) {
                LegendaryGroupDef(id, g.displayName.ifBlank { id }, species)
            } else null
        } ?: DEFAULT_LEGENDARY_GROUPS
    }

    private fun loadConfig() {
        val target = configFile ?: return
        if (!target.exists()) {
            var initialEnabled = true
            val legacy = legacyConfigFile
            if (legacy != null && legacy.exists()) {
                runCatching {
                    val oldCfg = legacy.reader(StandardCharsets.UTF_8).use {
                        gson.fromJson(it, AutoBadgesConfig::class.java)
                    }
                    if (oldCfg != null) initialEnabled = oldCfg.enabled
                }
            }
            resetToDefaults(enabled = initialEnabled)
            saveConfig()
            return
        }
        runCatching {
            val cfg = target.reader(StandardCharsets.UTF_8).use {
                gson.fromJson(it, AutoBadgesConfig::class.java)
            }
            if (cfg == null) {
                resetToDefaults(enabled = true)
                return
            }
            applyParsedConfig(cfg)
            // Backfill any newly added top-level sections cleanly without overwriting edited ones
            val missingSections = cfg.playtimeBadges == null ||
                cfg.shinyBadges == null ||
                cfg.legendaryShinyBadgeId == null ||
                cfg.typeBadges == null ||
                cfg.legendaryGroups == null
            if (missingSections) {
                saveConfig()
            }
        }.onFailure {
            resetToDefaults(enabled = true)
            BadgesMod.LOGGER.error("Error cargando $target", it)
        }
    }

    fun reloadConfig(): ReloadReport {
        if (configFile == null) {
            configFile = FabricLoader.getInstance().configDir.resolve("desgraciamon4_badges/auto_badges.json").toFile()
        }
        loadConfig()

        val allIds = LinkedHashSet<String>()
        var total = 0
        for (r in activePlaytimeRules) {
            allIds.add(r.badgeId)
            total++
        }
        for (r in activeShinyRules) {
            allIds.add(r.badgeId)
            total++
        }
        if (activeLegendaryShinyBadgeId.isNotEmpty()) {
            allIds.add(activeLegendaryShinyBadgeId)
            total++
        }
        for ((_, list) in activeTypeRules) {
            for (r in list) {
                allIds.add(r.badgeId)
                total++
            }
        }
        for (g in activeLegendaryGroups) {
            allIds.add(g.badgeId)
            total++
        }
        val unknown = allIds.filter { !TextCatalog.badgeExists(it) }
        return ReloadReport(totalRules = total, unknownBadgeIds = unknown)
    }

    private fun saveConfig() {
        val target = configFile ?: return
        runCatching {
            target.parentFile?.mkdirs()
            val tmp = File(target.parentFile, "auto_badges.json.tmp")
            tmp.writeText(gson.toJson(buildSnapshotConfig()), StandardCharsets.UTF_8)
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        }.onFailure {
            BadgesMod.LOGGER.error("Error guardando $target", it)
        }
    }

    private fun loadProgress() {
        val target = progressFile ?: return
        progressByPlayer.clear()
        if (!target.exists()) return
        runCatching {
            val type = object : TypeToken<Map<String, PlayerProgress>>() {}.type
            val raw: Map<String, PlayerProgress> =
                target.reader(StandardCharsets.UTF_8).use { gson.fromJson(it, type) ?: emptyMap() }
            for ((k, v) in raw) {
                val uuid = runCatching { UUID.fromString(k) }.getOrNull() ?: continue
                progressByPlayer[uuid] = v
            }
        }.onFailure {
            BadgesMod.LOGGER.error("Error cargando $target", it)
        }
    }

    fun saveProgress(sync: Boolean = false) {
        val target = progressFile ?: return
        val snapshotJson = runCatching {
            val out = LinkedHashMap<String, PlayerProgress>()
            for ((uuid, prog) in progressByPlayer) {
                out[uuid.toString()] = PlayerProgress(
                    distinctSpecies = LinkedHashSet(prog.distinctSpecies),
                    typeCounts = LinkedHashMap(prog.typeCounts),
                    shinies = prog.shinies,
                    legendaries = prog.legendaries,
                    hasShinyLegendary = prog.hasShinyLegendary,
                    playTimeTicks = prog.playTimeTicks
                )
            }
            gson.toJson(out)
        }.onFailure {
            BadgesMod.LOGGER.error("Error serializando $target", it)
        }.getOrNull() ?: return

        val writeTask = Runnable {
            runCatching {
                target.parentFile?.mkdirs()
                val tmp = File(target.parentFile, "progress.json.tmp")
                tmp.writeText(snapshotJson, StandardCharsets.UTF_8)
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            }.onFailure {
                BadgesMod.LOGGER.error("Error guardando $target", it)
            }
        }
        if (sync) {
            runCatching { saveExecutor.submit(writeTask).get() }.onFailure { writeTask.run() }
        } else {
            saveExecutor.execute(writeTask)
        }
    }
}
