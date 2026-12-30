package com.desgraciamon.events

import com.google.gson.GsonBuilder
import com.google.gson.reflect.TypeToken
import net.minecraft.server.MinecraftServer
import net.minecraft.world.level.storage.LevelResource
import org.slf4j.LoggerFactory
import java.io.File

object EventStore {
    private val gson = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()
    private val logger = LoggerFactory.getLogger("desgraciamon4-events")

    private var configDir = File("config/desgraciamon4-events")
    private var stateFile = File(configDir, "state.json")

    var settings: EventSettings = EventSettings()
        private set
    var events: List<EventDefinition> = emptyList()
        private set
    var rewards: List<RewardPoolEntry> = emptyList()
        private set
    var state: PersistedEventsState = PersistedEventsState()
        private set

    fun configurePaths(customConfigDir: File, customStateFile: File) {
        configDir = customConfigDir
        stateFile = customStateFile
    }

    fun initForServer(server: MinecraftServer) {
        configDir = File("config/desgraciamon4-events")
        val worldDir = server.getWorldPath(LevelResource.ROOT).resolve("data/desgraciamon4-events").toFile()
        worldDir.mkdirs()
        stateFile = File(worldDir, "state.json")
        loadAll()
        loadState()
    }

    fun loadAll() {
        configDir.mkdirs()
        loadSettings()
        loadEvents()
        loadRewards()
        EventTextCatalog.load(File(File(configDir, ".texts").also { it.mkdirs() }, "text.json"))
    }

    private fun loadSettings() {
        val file = File(configDir, "settings.json")
        if (!file.exists()) {
            settings = EventSettings()
            runCatching { file.writeText(gson.toJson(settings), Charsets.UTF_8) }
            return
        }
        settings = runCatching {
            file.reader(Charsets.UTF_8).use { gson.fromJson(it, EventSettings::class.java) } ?: EventSettings()
        }.getOrElse { ex ->
            logger.error("Error leyendo settings.json de eventos, usando valores por defecto", ex)
            EventSettings()
        }
        if (settings.eventsPerDay < 0) settings.eventsPerDay = 0
        if (settings.minGapMinutes < 0) settings.minGapMinutes = 0
        if (settings.minOnlinePlayers < 0) settings.minOnlinePlayers = 0
        settings.chatColorHex = EventTextCatalog.normalizeColorHex(settings.chatColorHex, "#FF9900")
    }

    private fun loadEvents() {
        val file = File(configDir, "events.json")
        if (!file.exists()) {
            val seeded = EventCatalogSeed.defaultEvents()
            events = seeded
            runCatching { file.writeText(gson.toJson(seeded), Charsets.UTF_8) }
            return
        }
        val listType = object : TypeToken<List<EventDefinition>>() {}.type
        val loaded: List<EventDefinition> = runCatching {
            file.reader(Charsets.UTF_8).use { gson.fromJson<List<EventDefinition>>(it, listType) } ?: emptyList()
        }.getOrElse { ex ->
            logger.error("Error leyendo events.json, usando catálogo por defecto", ex)
            EventCatalogSeed.defaultEvents()
        }
        events = loaded.ifEmpty { EventCatalogSeed.defaultEvents() }
    }

    private fun loadRewards() {
        val file = File(configDir, "rewards.json")
        if (!file.exists()) {
            val seeded = EventCatalogSeed.defaultRewards()
            rewards = seeded
            runCatching { file.writeText(gson.toJson(seeded), Charsets.UTF_8) }
            return
        }
        val listType = object : TypeToken<List<RewardPoolEntry>>() {}.type
        val loaded: List<RewardPoolEntry> = runCatching {
            file.reader(Charsets.UTF_8).use { gson.fromJson<List<RewardPoolEntry>>(it, listType) } ?: emptyList()
        }.getOrElse { ex ->
            logger.error("Error leyendo rewards.json, usando pools por defecto", ex)
            EventCatalogSeed.defaultRewards()
        }
        rewards = loaded.ifEmpty { EventCatalogSeed.defaultRewards() }
    }

    fun loadState() {
        if (!stateFile.exists()) {
            state = PersistedEventsState()
            return
        }
        state = runCatching {
            stateFile.reader(Charsets.UTF_8).use { gson.fromJson(it, PersistedEventsState::class.java) }
                ?: PersistedEventsState()
        }.getOrElse { ex ->
            logger.error("Error leyendo state.json de eventos", ex)
            PersistedEventsState()
        }
    }

    @Synchronized
    fun saveState() {
        runCatching {
            stateFile.parentFile?.mkdirs()
            stateFile.writeText(gson.toJson(state), Charsets.UTF_8)
        }.onFailure { ex ->
            logger.error("Error guardando state.json de eventos", ex)
        }
    }
}
