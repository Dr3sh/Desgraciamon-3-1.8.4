package com.desgraciamon.events

import com.desgraciamon.announcements.RichText
import com.google.gson.GsonBuilder
import com.google.gson.reflect.TypeToken
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent
import org.slf4j.LoggerFactory
import java.io.File
import java.nio.file.Files

object EventTextCatalog {
    private val gson = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()
    private val logger = LoggerFactory.getLogger("desgraciamon4-events")

    val defaultTexts: Map<String, String> = mapOf(
        "event.header" to "<color={color}><bold>Evento</bold></color>",
        "event.body.all" to "<color={color}>Los jugadores que logren {action} en {time} recibirán recompensa.</color>",
        "event.body.top_n" to "<color={color}>Los primeros {max_winners} jugadores que logren {action} en {time} recibirán recompensa según su posición.</color>",
        "event.body.single" to "<color={color}>El primer jugador que logre {action} en {time} recibirá recompensa.</color>",
        "event.delivery.warning" to "<color=#F87171><bold>Nota:</bold> Los ítems se consumen automáticamente al entrar a tu inventario.</color>",
        "event.rewards.single" to "<color={color}><bold>Recompensa: ({reward})</bold></color>",
        "event.rewards.header" to "<color={color}><bold>Recompensas:</bold></color>",
        "event.rewards.position" to "<color={color}><bold>{pos}.° ({reward})</bold></color>",
        "event.complete.all" to "<color={color}>{player} completó el evento de hoy.</color>",
        "event.complete.position" to "<color={color}>{player} fue el {ordinal} en terminar ({remaining}).</color>",
        "event.complete.final" to "<color={color}>{player} fue el {ordinal} en terminar, el evento se da por terminado.</color>",
        "event.ended.timeout" to "<color={color}>El tiempo del evento ha terminado.</color>",
        "event.ended.cancelled" to "<color={color}>El evento ha sido detenido por un administrador.</color>",
        "event.ended.completed" to "<color={color}>El evento ha terminado.</color>",
        "event.ended.no_winners" to "<color={color}>Nadie logró completar el evento.</color>",
        "event.ended.winner_single" to "<color={color}><bold>Ganador:</bold> {player}</color>",
        "event.ended.positions_header" to "<color={color}><bold>Posiciones:</bold></color>",
        "event.ended.position_row" to "<color={color}><bold>{pos}.°</bold> {player}</color>",
        "event.ended.all_header" to "<color={color}><bold>Completaron el evento:</bold></color>",
        "event.ended.all_row" to "<color={color}>{player}</color>",
        "event.reward_received" to "<color={color}><bold>Recibiste tu premio del evento: ({reward})</bold></color>"
    )

    private var texts: Map<String, String> = defaultTexts

    fun defaultFile(): File {
        val dir = File("config/desgraciamon4-events/.texts")
        dir.mkdirs()
        runCatching { Files.setAttribute(dir.toPath(), "dos:hidden", true) }
        return File(dir, "text.json")
    }

    @JvmOverloads
    fun load(file: File = defaultFile()) {
        runCatching {
            file.parentFile?.mkdirs()
            if (!file.exists()) {
                file.writeText(gson.toJson(defaultTexts), Charsets.UTF_8)
            }
            val type = object : TypeToken<Map<String, String>>() {}.type
            val overrides: Map<String, String> = file.reader(Charsets.UTF_8).use {
                gson.fromJson(it, type) ?: emptyMap()
            }
            val cleaned = overrides.mapValues { (k, v) ->
                if (v.isBlank()) defaultTexts[k] ?: v else v
            }
            texts = defaultTexts + cleaned
            file.writeText(gson.toJson(texts), Charsets.UTF_8)
        }.onFailure { ex ->
            texts = defaultTexts
            logger.error("No se pudo cargar text.json de eventos: ${ex.message}", ex)
        }
    }

    fun reload(): Boolean {
        load()
        return true
    }

    fun raw(key: String): String = texts[key] ?: defaultTexts[key] ?: key

    fun normalizeColorHex(rawHex: String?, fallback: String = "#FF9900"): String {
        val candidate = rawHex?.trim().orEmpty()
        val withHash = if (candidate.startsWith("#")) candidate else "#$candidate"
        return if (withHash.matches(Regex("^#[0-9a-fA-F]{6}$"))) withHash.uppercase() else fallback
    }

    fun rawFormatted(key: String, colorHex: String, vararg values: Pair<String, Any?>): String {
        val safeColor = normalizeColorHex(colorHex)
        var text = raw(key).replace("{color}", safeColor)
        for ((k, v) in values) {
            text = text.replace("{$k}", v?.toString().orEmpty())
        }
        return text
    }

    fun component(key: String, colorHex: String, vararg values: Pair<String, Any?>): MutableComponent {
        val safeColor = normalizeColorHex(colorHex)
        val template = raw(key).replace("{color}", safeColor)
        val map = values.associate { it.first to it.second }
        return RichText.parse(template, map)
    }

    fun formatDurationText(durationSeconds: Int): String {
        val total = durationSeconds.coerceAtLeast(1)
        val minutes = total / 60
        val seconds = total % 60
        return when {
            minutes > 0 && seconds == 0 -> if (minutes == 1) "1 minuto" else "$minutes minutos"
            minutes > 0 -> "$minutes min ${seconds}s"
            else -> if (seconds == 1) "1 segundo" else "$seconds segundos"
        }
    }

    private val SINGULAR_PHRASES = mapOf(
        "Caramelos Exp. M" to "Caramelo Exp. M",
        "Caramelos Exp. L" to "Caramelo Exp. L",
        "Caramelos Exp. XL" to "Caramelo Exp. XL",
        "Caramelos Raros" to "Caramelo Raro",
        "Pociones Máximas" to "Poción Máxima",
        "Revivir Máximos" to "Revivir Máximo",
        "Elixires Máximos" to "Elixir Máximo",
        "Monedas Reliquia" to "Moneda Reliquia",
        "Bolsas de Monedas Reliquia" to "Bolsa de Monedas Reliquia",
        "Sacos de Monedas Reliquia" to "Saco de Monedas Reliquia",
        "Piedras Lunares" to "Piedra Lunar",
        "Piedras Solares" to "Piedra Solar",
        "Piedras Fuego" to "Piedra Fuego",
        "Piedras Agua" to "Piedra Agua",
        "Piedras Trueno" to "Piedra Trueno",
        "Piedras Hoja" to "Piedra Hoja",
        "Piedras Hielo" to "Piedra Hielo",
        "Manzanas Doradas" to "Manzana Dorada",
        "Hierros (Vitamina)" to "Hierro (Vitamina)",
        "Lingotes de Netherita" to "Lingote de Netherita",
        "Cápsulas Habilidad" to "Cápsula Habilidad",
        "Botas Gruesas" to "Botas Gruesas",
        "Restos" to "Restos"
    )

    fun singularizeSpanishItemName(name: String): String {
        val trimmed = name.trim()
        SINGULAR_PHRASES[trimmed]?.let { return it }
        return when {
            trimmed.endsWith(" Balls") -> trimmed.dropLast(1)
            trimmed.endsWith("es") && !trimmed.endsWith("tes") && trimmed.length > 4 -> trimmed.dropLast(2)
            trimmed.endsWith("s") && !trimmed.endsWith("os") && trimmed.length > 3 -> trimmed.dropLast(1)
            trimmed.endsWith("s") && trimmed.length > 3 -> trimmed.dropLast(1)
            else -> trimmed
        }
    }

    fun formatRewardSummary(reward: ResolvedReward): String {
        val parts = mutableListOf<String>()
        if (reward.money > 0L) {
            parts.add("$" + formatNumber(reward.money))
        }
        for (item in reward.items) {
            if (item.count <= 1) {
                parts.add(singularizeSpanishItemName(item.displayName))
            } else {
                parts.add("${item.count} ${item.displayName}")
            }
        }
        return if (parts.isEmpty()) "Sin premio" else parts.joinToString(" + ")
    }

    fun formatNumber(value: Long): String {
        val str = value.toString()
        val sb = StringBuilder()
        var count = 0
        for (i in str.length - 1 downTo 0) {
            sb.append(str[i])
            count++
            if (count % 3 == 0 && i > 0 && str[i - 1] != '-') {
                sb.append(',')
            }
        }
        return sb.reverse().toString()
    }

    fun spanishOrdinal(position: Int): String = when (position) {
        1 -> "primero"
        2 -> "segundo"
        3 -> "tercero"
        4 -> "cuarto"
        5 -> "quinto"
        6 -> "sexto"
        7 -> "séptimo"
        8 -> "octavo"
        9 -> "noveno"
        10 -> "décimo"
        else -> "${position}.°"
    }

    fun remainingPositionsText(remaining: Int): String {
        return if (remaining == 1) "queda 1 posición" else "quedan $remaining posiciones"
    }

    fun buildStartMessages(state: ActiveEventState, colorHex: String): List<Component> {
        val def = state.definition
        val timeText = formatDurationText(def.durationSeconds)
        val lines = mutableListOf<Component>()

        lines.add(component("event.header", colorHex))
        lines.add(Component.empty())

        val bodyComp = when {
            def.maxWinners <= 0 -> component(
                "event.body.all",
                colorHex,
                "action" to def.actionDescription,
                "time" to timeText
            )
            def.maxWinners == 1 -> component(
                "event.body.single",
                colorHex,
                "action" to def.actionDescription,
                "time" to timeText
            )
            else -> component(
                "event.body.top_n",
                colorHex,
                "max_winners" to def.maxWinners,
                "action" to def.actionDescription,
                "time" to timeText
            )
        }
        lines.add(bodyComp)
        if (def.objectiveType == com.desgraciamon.announcements.ObjectiveType.GET_ITEM) {
            lines.add(component("event.delivery.warning", colorHex))
        }

        if (!state.premiosPrivados && state.positionRewards.isNotEmpty()) {
            lines.add(Component.empty())
            if (def.maxWinners <= 1) {
                val key = if (def.maxWinners <= 0) 0 else 1
                val reward = state.positionRewards[key] ?: state.positionRewards.values.first()
                lines.add(
                    component(
                        "event.rewards.single",
                        colorHex,
                        "reward" to formatRewardSummary(reward)
                    )
                )
            } else {
                lines.add(component("event.rewards.header", colorHex))
                for (pos in 1..def.maxWinners) {
                    val reward = state.positionRewards[pos] ?: continue
                    lines.add(
                        component(
                            "event.rewards.position",
                            colorHex,
                            "pos" to pos,
                            "reward" to formatRewardSummary(reward)
                        )
                    )
                }
            }
        }

        return lines
    }

    fun buildStartChatReminder(state: ActiveEventState, colorHex: String): List<Component> {
        val def = state.definition
        val timeText = formatDurationText(def.durationSeconds)
        val lines = mutableListOf<Component>()

        val bodyComp = when {
            def.maxWinners <= 0 -> component(
                "event.body.all",
                colorHex,
                "action" to def.actionDescription,
                "time" to timeText
            )
            def.maxWinners == 1 -> component(
                "event.body.single",
                colorHex,
                "action" to def.actionDescription,
                "time" to timeText
            )
            else -> component(
                "event.body.top_n",
                colorHex,
                "max_winners" to def.maxWinners,
                "action" to def.actionDescription,
                "time" to timeText
            )
        }
        lines.add(bodyComp)
        if (def.objectiveType == com.desgraciamon.announcements.ObjectiveType.GET_ITEM) {
            lines.add(component("event.delivery.warning", colorHex))
        }
        return lines
    }

    fun buildStartNoticeBody(state: ActiveEventState, colorHex: String): String {
        val def = state.definition
        val timeText = formatDurationText(def.durationSeconds)
        val lines = mutableListOf<String>()

        val bodyLine = when {
            def.maxWinners <= 0 -> rawFormatted(
                "event.body.all",
                colorHex,
                "action" to def.actionDescription,
                "time" to timeText
            )
            def.maxWinners == 1 -> rawFormatted(
                "event.body.single",
                colorHex,
                "action" to def.actionDescription,
                "time" to timeText
            )
            else -> rawFormatted(
                "event.body.top_n",
                colorHex,
                "max_winners" to def.maxWinners,
                "action" to def.actionDescription,
                "time" to timeText
            )
        }
        lines.add(bodyLine)
        if (def.objectiveType == com.desgraciamon.announcements.ObjectiveType.GET_ITEM) {
            lines.add(rawFormatted("event.delivery.warning", colorHex))
        }

        if (!state.premiosPrivados && state.positionRewards.isNotEmpty()) {
            lines.add("[[PAGE]]")
            if (def.maxWinners <= 1) {
                val key = if (def.maxWinners <= 0) 0 else 1
                val reward = state.positionRewards[key] ?: state.positionRewards.values.first()
                lines.add(
                    rawFormatted(
                        "event.rewards.single",
                        colorHex,
                        "reward" to formatRewardSummary(reward)
                    )
                )
            } else {
                lines.add(rawFormatted("event.rewards.header", colorHex))
                for (pos in 1..def.maxWinners) {
                    val reward = state.positionRewards[pos] ?: continue
                    lines.add(
                        rawFormatted(
                            "event.rewards.position",
                            colorHex,
                            "pos" to pos,
                            "reward" to formatRewardSummary(reward)
                        )
                    )
                }
            }
        }

        return lines.joinToString("\n")
    }

    fun buildEndNoticeBody(state: ActiveEventState, reasonKey: String, colorHex: String): String {
        val lines = mutableListOf<String>()
        lines.add(rawFormatted(reasonKey, colorHex))
        lines.add("")

        val names = state.winnerNames
        when {
            names.isEmpty() -> {
                lines.add(rawFormatted("event.ended.no_winners", colorHex))
            }
            state.definition.maxWinners == 1 -> {
                lines.add(rawFormatted("event.ended.winner_single", colorHex, "player" to names.first()))
            }
            state.definition.maxWinners > 1 -> {
                lines.add(rawFormatted("event.ended.positions_header", colorHex))
                names.forEachIndexed { idx, playerName ->
                    lines.add(
                        rawFormatted(
                            "event.ended.position_row",
                            colorHex,
                            "pos" to (idx + 1),
                            "player" to playerName
                        )
                    )
                }
            }
            else -> {
                lines.add(rawFormatted("event.ended.all_header", colorHex))
                for (playerName in names) {
                    lines.add(rawFormatted("event.ended.all_row", colorHex, "player" to playerName))
                }
            }
        }
        return lines.joinToString("\n")
    }
}
