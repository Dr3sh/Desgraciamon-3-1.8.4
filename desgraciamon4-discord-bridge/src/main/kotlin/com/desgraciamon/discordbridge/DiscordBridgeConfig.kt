package com.desgraciamon.discordbridge

import java.io.File
import java.util.Properties

data class DiscordBridgeConfig(
    var botToken: String = "",
    var guildId: String = "",
    var skinChannelId: String = "",
    var hitosRoleId: String = "",
    var adminUserIds: String = "",
    var statusMessages: String = DEFAULT_STATUS_MESSAGES,
    var statusIntervalSeconds: Int = 20
) {
    fun parsedStatusMessages(): List<String> {
        val items = statusMessages.split('|').map { it.trim() }.filter { it.isNotEmpty() }
        return if (items.isNotEmpty()) items else DEFAULT_STATUS_MESSAGES.split('|')
    }

    fun isAdminUser(userId: String?): Boolean {
        if (userId.isNullOrBlank()) return false
        val configured = adminUserIds.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        return configured.contains(userId.trim())
    }

    fun hasConfiguredAdminUsers(): Boolean {
        return adminUserIds.split(',').any { it.trim().isNotEmpty() }
    }

    fun save() {
        runCatching {
            file.parentFile?.mkdirs()
            val properties = Properties()
            if (file.exists()) {
                file.inputStream().use(properties::load)
            }
            properties.setProperty("botToken", botToken)
            properties.setProperty("guildId", guildId)
            properties.setProperty("skinChannelId", skinChannelId)
            properties.setProperty("hitosRoleId", hitosRoleId)
            properties.setProperty("adminUserIds", adminUserIds)
            properties.setProperty("statusMessages", statusMessages)
            properties.setProperty("statusIntervalSeconds", statusIntervalSeconds.toString())
            file.outputStream().use { properties.store(it, "Desgraciamon 4 Discord Bridge Configuration") }
        }.onFailure {
            DiscordBridgeMod.logger.error("Could not save Discord Bridge config", it)
        }
    }

    companion object {
        const val DEFAULT_STATUS_MESSAGES =
            "DESGRACIAMON 3!!|Y antau?|clip forzado|NOO!! NO SEÑOR EN DICIEMBRE HAY DESGRACIAMON|y el token?|maldita maria|hay que matar al abogado"
        private val file = File("config/desgraciamon4-discord-bridge.properties")

        fun load(): DiscordBridgeConfig {
            if (!file.exists()) {
                file.parentFile?.mkdirs()
                val defaults = DiscordBridgeConfig()
                defaults.save()
                return defaults
            }
            return runCatching {
                val properties = Properties().apply { file.inputStream().use(::load) }
                val loaded = DiscordBridgeConfig(
                    botToken = properties.getProperty("botToken", "").trim(),
                    guildId = properties.getProperty("guildId", "").trim(),
                    skinChannelId = properties.getProperty("skinChannelId", "").trim(),
                    hitosRoleId = properties.getProperty("hitosRoleId", "").trim(),
                    adminUserIds = properties.getProperty("adminUserIds", "").trim(),
                    statusMessages = properties.getProperty("statusMessages", DEFAULT_STATUS_MESSAGES).trim()
                        .ifBlank { DEFAULT_STATUS_MESSAGES },
                    statusIntervalSeconds = properties.getProperty("statusIntervalSeconds", "20").trim()
                        .toIntOrNull()?.coerceIn(10, 300) ?: 20
                )
                if (!properties.containsKey("statusMessages") || !properties.containsKey("statusIntervalSeconds")) {
                    loaded.save()
                }
                loaded
            }.getOrElse {
                DiscordBridgeMod.logger.error("Could not read Discord Bridge config", it)
                DiscordBridgeConfig()
            }
        }
    }
}
