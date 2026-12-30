package com.desgraciamon.legendarylimits

import com.cobblemon.mod.common.api.pokemon.labels.CobblemonPokemonLabels
import com.cobblemon.mod.common.pokemon.Pokemon
import com.cobblemon.mod.common.pokemon.Species
import com.google.gson.GsonBuilder
import java.io.File
import java.util.concurrent.ConcurrentHashMap

object LegendaryLimitsConfig {
    private const val COSMOG_ID = "cobblemon:cosmog"
    private const val COSMOEM_ID = "cobblemon:cosmoem"
    private const val SOLGALEO_ID = "cobblemon:solgaleo"
    private const val LUNALA_ID = "cobblemon:lunala"

    data class ConfigData(
        var enabled: Boolean = true,
        var defaultLegendaryLimit: Int = 1,
        var excludeUltraBeasts: Boolean = true,
        var cosmogGroupBaseLimit: Int = 2,
        var cosmogReducedBySolgaleoLunala: Boolean = true,
        var speciesLimits: MutableMap<String, Int> = linkedMapOf(
            "cobblemon:articuno" to 2,
            "cobblemon:zapdos" to 2,
            "cobblemon:moltres" to 2
        )
    )

    private val gson = GsonBuilder().setPrettyPrinting().create()
    private val configFile = File("config/desgraciamon-legendary-limits.json")

    @Volatile
    var current: ConfigData = defaultConfig()
        private set

    @Volatile
    private var trackedExplicitSpecies: Set<String> = emptySet()

    @Volatile
    private var exemptExplicitSpecies: Set<String> = emptySet()

    private val trackedSpeciesCache = ConcurrentHashMap<Species, Boolean>()
    private val ultraBeastCache = ConcurrentHashMap<Species, Boolean>()
    private val legendaryOrMythicalCache = ConcurrentHashMap<Species, Boolean>()

    val ULTRA_BEAST_NAMES: Set<String> = hashSetOf(
        "nihilego", "buzzwole", "pheromosa", "xurkitree", "celesteela",
        "kartana", "guzzlord", "poipole", "naganadel", "stakataka", "blacephalon"
    )

    init {
        rebuildCache(current)
    }

    fun invalidateCache() {
        rebuildCache(current)
    }

    private fun rebuildCache(cfg: ConfigData) {
        val tracked = HashSet<String>()
        val exempt = HashSet<String>()
        for ((rawKey, limit) in cfg.speciesLimits) {
            val normalizedKey = normalizeSpeciesId(rawKey)
            if (normalizedKey.isEmpty()) continue
            if (limit >= 0) {
                tracked.add(normalizedKey)
            } else {
                exempt.add(normalizedKey)
            }
        }
        trackedExplicitSpecies = tracked
        exemptExplicitSpecies = exempt
        trackedSpeciesCache.clear()
        ultraBeastCache.clear()
        legendaryOrMythicalCache.clear()
    }

    private fun defaultConfig(): ConfigData = ConfigData(
        enabled = true,
        defaultLegendaryLimit = 1,
        excludeUltraBeasts = true,
        cosmogGroupBaseLimit = 2,
        cosmogReducedBySolgaleoLunala = true,
        speciesLimits = linkedMapOf(
            "cobblemon:articuno" to 2,
            "cobblemon:zapdos" to 2,
            "cobblemon:moltres" to 2
        )
    )

    fun normalizeSpeciesId(raw: String): String {
        val len = raw.length
        if (len == 0) return ""
        if (!raw[0].isWhitespace() && !raw[len - 1].isWhitespace()) {
            var hasColon = false
            var fast = true
            for (i in 0 until len) {
                val c = raw[i]
                if (c == '#' || c.isUpperCase()) {
                    fast = false
                    break
                }
                if (c == ':') {
                    hasColon = true
                }
            }
            if (fast && hasColon) return raw
        }

        val clean = raw.trim().lowercase().substringBefore('#')
        if (clean.isEmpty()) return ""
        return if (clean.contains(':')) clean else "cobblemon:$clean"
    }

    fun isUltraBeast(pokemon: Pokemon): Boolean {
        return pokemon.isUltraBeast() || isUltraBeast(pokemon.species)
    }

    fun isUltraBeast(species: Species): Boolean {
        return ultraBeastCache.computeIfAbsent(species) { s ->
            if (s.labels.any {
                    it.equals(CobblemonPokemonLabels.ULTRA_BEAST, ignoreCase = true) ||
                        it.equals("ultra_beast", ignoreCase = true)
                }
            ) {
                return@computeIfAbsent true
            }
            val path = s.resourceIdentifier.path.lowercase()
            val name = s.name.lowercase()
            ULTRA_BEAST_NAMES.contains(path) || ULTRA_BEAST_NAMES.contains(name)
        }
    }

    fun isLegendaryOrMythical(species: Species): Boolean {
        return legendaryOrMythicalCache.computeIfAbsent(species) { s ->
            s.labels.any {
                it.equals(CobblemonPokemonLabels.LEGENDARY, ignoreCase = true) ||
                    it.equals("legendary", ignoreCase = true) ||
                    it.equals(CobblemonPokemonLabels.MYTHICAL, ignoreCase = true) ||
                    it.equals("mythical", ignoreCase = true)
            }
        }
    }

    fun isTrackedSpecies(species: Species): Boolean {
        val cfg = current
        if (!cfg.enabled) return false
        trackedSpeciesCache[species]?.let { return it }
        val id = normalizeSpeciesId(species.resourceIdentifier.toString())
        val result = evaluateTrackedNormalized(cfg, id, species)
        trackedSpeciesCache[species] = result
        return result
    }

    fun isTrackedSpecies(speciesId: String, species: Species?): Boolean {
        val cfg = current
        if (!cfg.enabled) return false
        val id = normalizeSpeciesId(speciesId)
        if (id.isEmpty()) return false
        return evaluateTrackedNormalized(cfg, id, species)
    }

    private fun evaluateTrackedNormalized(cfg: ConfigData, id: String, species: Species?): Boolean {
        if (id.isEmpty()) return false
        if (id in trackedExplicitSpecies) return true
        if (id in exemptExplicitSpecies) {
            return cfg.cosmogReducedBySolgaleoLunala &&
                (id == SOLGALEO_ID || id == LUNALA_ID)
        }

        if (id == COSMOG_ID || id == COSMOEM_ID) return true
        if (cfg.cosmogReducedBySolgaleoLunala && (id == SOLGALEO_ID || id == LUNALA_ID)) {
            return true
        }

        if (species == null) return false
        if (cfg.excludeUltraBeasts && isUltraBeast(species)) return false
        return isLegendaryOrMythical(species)
    }

    @Synchronized
    fun load() {
        val parent = configFile.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }
        if (!configFile.exists()) {
            val defaults = defaultConfig()
            current = defaults
            rebuildCache(defaults)
            save(defaults)
            return
        }

        val loaded = runCatching {
            configFile.bufferedReader(Charsets.UTF_8).use { reader ->
                gson.fromJson(reader, ConfigData::class.java)
            }
        }.getOrNull()

        if (loaded == null) {
            val defaults = defaultConfig()
            current = defaults
            rebuildCache(defaults)
            return
        }

        val normalizedLimits = linkedMapOf<String, Int>()
        @Suppress("USELESS_ELVIS")
        val rawLimits = loaded.speciesLimits ?: linkedMapOf()
        for ((rawKey, value) in rawLimits) {
            val normalizedKey = normalizeSpeciesId(rawKey)
            if (normalizedKey.isNotEmpty()) {
                normalizedLimits[normalizedKey] = value
            }
        }

        val updated = ConfigData(
            enabled = loaded.enabled,
            defaultLegendaryLimit = loaded.defaultLegendaryLimit.coerceAtLeast(0),
            excludeUltraBeasts = loaded.excludeUltraBeasts,
            cosmogGroupBaseLimit = loaded.cosmogGroupBaseLimit.coerceAtLeast(0),
            cosmogReducedBySolgaleoLunala = loaded.cosmogReducedBySolgaleoLunala,
            speciesLimits = normalizedLimits
        )
        current = updated
        rebuildCache(updated)
    }

    @Synchronized
    fun save(config: ConfigData = current) {
        val parent = configFile.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }
        configFile.bufferedWriter(Charsets.UTF_8).use { writer ->
            gson.toJson(config, writer)
        }
        rebuildCache(config)
    }
}
