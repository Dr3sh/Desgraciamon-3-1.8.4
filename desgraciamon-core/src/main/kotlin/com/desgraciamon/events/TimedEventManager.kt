package com.desgraciamon.events

import com.cobblemon.mod.common.api.pokemon.PokemonProperties
import com.cobblemon.mod.common.api.pokemon.stats.Stats
import com.cobblemon.mod.common.pokemon.Pokemon
import com.desgraciamon.announcements.BulletinStore
import com.desgraciamon.announcements.DailyMissionCatalog
import com.desgraciamon.announcements.ObjectiveType
import com.desgraciamon.economy.CobbleDollarsBridge
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import org.slf4j.LoggerFactory
import java.time.Clock
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID
import java.util.concurrent.ThreadLocalRandom

object TimedEventManager {
    private val logger = LoggerFactory.getLogger("desgraciamon4-events")

    private fun coreStats(): List<Stats> = listOf(
        Stats.HP,
        Stats.ATTACK,
        Stats.DEFENCE,
        Stats.SPECIAL_ATTACK,
        Stats.SPECIAL_DEFENCE,
        Stats.SPEED
    )

    @Volatile
    private var server: MinecraftServer? = null
    private var tickCounter = 0

    fun resolveZoneId(raw: String = EventStore.settings.timezone): ZoneId {
        return runCatching { ZoneId.of(raw.trim()) }.getOrElse { ZoneId.of("America/Caracas") }
    }

    fun initForServer(mcServer: MinecraftServer) {
        server = mcServer
        EventStore.initForServer(mcServer)
        reconcileOnStartup()
    }

    fun stopServer() {
        EventStore.saveState()
        server = null
    }

    private fun reconcileOnStartup(nowMs: Long = System.currentTimeMillis()) {
        val active = EventStore.state.activeEvent
        if (active != null) {
            if (nowMs >= active.endsAtEpochMs) {
                // El evento terminó mientras el servidor estaba caído o apagado
                endActiveEvent(broadcastKey = "event.ended.timeout", nowMs = nowMs)
            } else {
                // Reanuda con el tiempo exacto restante sincronizado a la hora de Venezuela
                syncAllPlayers()
            }
        }
        ensureDailySchedule(nowMs)
    }

    fun tick(nowMs: Long = System.currentTimeMillis()) {
        val srv = server ?: return
        if (++tickCounter % 20 != 0) return

        ensureDailySchedule(nowMs)

        val active = EventStore.state.activeEvent
        if (active != null) {
            if (nowMs >= active.endsAtEpochMs) {
                endActiveEvent(broadcastKey = "event.ended.timeout", nowMs = nowMs)
                return
            }
            if (active.definition.objectiveType == ObjectiveType.GET_ITEM) {
                scanGetItemProgress(srv, active)
            }
            return
        }

        // Comprobar si toca disparar el siguiente evento aleatorio del día
        val st = EventStore.state
        val nowSec = nowMs / 1000L
        val dueIndex = st.scheduledEpochSeconds.indexOfFirst { it <= nowSec }
        if (dueIndex >= 0) {
            val onlineCount = srv.playerList.players.size
            if (onlineCount >= EventStore.settings.minOnlinePlayers) {
                st.scheduledEpochSeconds.removeAt(dueIndex)
                val picked = pickDailyRandomEvent()
                if (picked != null) {
                    startEvent(picked, nowMs = nowMs)
                } else {
                    EventStore.saveState()
                }
            }
        }
    }

    fun ensureDailySchedule(
        nowMs: Long = System.currentTimeMillis(),
        forceReschedule: Boolean = false
    ) {
        val zone = resolveZoneId()
        val zdt = ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMs), zone)
        val todayKey = zdt.toLocalDate().toString()
        val st = EventStore.state

        if (!forceReschedule && st.dayKey == todayKey) {
            return
        }

        st.dayKey = todayKey
        st.scheduledEpochSeconds.clear()
        if (!forceReschedule) {
            st.completedTodayCount = 0
            st.todayUsedTypes.clear()
            st.todayHadElite = false
        }

        val remainingEvents = (EventStore.settings.eventsPerDay - st.completedTodayCount).coerceAtLeast(0)
        if (remainingEvents > 0) {
            val generated = generateRandomScheduleForDay(
                now = zdt,
                count = remainingEvents,
                windowStartStr = EventStore.settings.windowStart,
                windowEndStr = EventStore.settings.windowEnd,
                minGapMinutes = EventStore.settings.minGapMinutes
            )
            st.scheduledEpochSeconds.addAll(generated)
        }
        EventStore.saveState()
    }

    fun generateRandomScheduleForDay(
        now: ZonedDateTime,
        count: Int,
        windowStartStr: String,
        windowEndStr: String,
        minGapMinutes: Int,
        random: java.util.Random = ThreadLocalRandom.current()
    ): List<Long> {
        if (count <= 0) return emptyList()
        val startTime = parseLocalTime(windowStartStr, LocalTime.of(8, 0))
        val endTime = parseLocalTime(windowEndStr, LocalTime.of(19, 0))

        val day = now.toLocalDate()
        val windowStartSec = day.atTime(startTime).atZone(now.zone).toEpochSecond()
        val windowEndSec = day.atTime(endTime).atZone(now.zone).toEpochSecond()
        val nowSec = now.toEpochSecond()

        val effectiveStart = maxOf(windowStartSec, nowSec + 10L)
        if (effectiveStart >= windowEndSec) return emptyList()

        val minGapSec = minGapMinutes.coerceAtLeast(0) * 60L
        val picked = mutableListOf<Long>()
        var attempts = 0

        while (picked.size < count && attempts < 500) {
            attempts++
            val span = (windowEndSec - effectiveStart).coerceAtLeast(1L)
            val candidate = effectiveStart + (random.nextDouble() * span).toLong()
            if (picked.all { kotlin.math.abs(it - candidate) >= minGapSec }) {
                picked.add(candidate)
            }
        }

        // Fallback si la ventana restante es estrecha respecto al minGap
        while (picked.size < count && attempts < 600) {
            attempts++
            val span = (windowEndSec - effectiveStart).coerceAtLeast(1L)
            val candidate = effectiveStart + (random.nextDouble() * span).toLong()
            if (picked.none { kotlin.math.abs(it - candidate) < 60L }) {
                picked.add(candidate)
            }
        }

        return picked.sorted()
    }

    private fun parseLocalTime(raw: String, fallback: LocalTime): LocalTime {
        return runCatching { LocalTime.parse(raw.trim()) }.getOrElse { fallback }
    }

    fun pickDailyRandomEvent(
        difficultyFilter: EventDifficulty? = null,
        respectDailyVariety: Boolean = true,
        random: java.util.Random = ThreadLocalRandom.current()
    ): EventDefinition? {
        val eligibleCatalog = EventStore.events.filter { it.objectiveType != ObjectiveType.OBTAIN_BADGE }
        if (eligibleCatalog.isEmpty()) return null
        val st = EventStore.state

        var candidates = eligibleCatalog.filter { def ->
            if (difficultyFilter != null && def.difficulty != difficultyFilter) return@filter false
            if (respectDailyVariety) {
                if (def.id == st.lastEventId) return@filter false
                if (!EventStore.settings.allowSameDayRepeatType &&
                    st.todayUsedTypes.contains(def.objectiveType.name)
                ) return@filter false
                if (!EventStore.settings.allowTwoElitePerDay &&
                    st.todayHadElite &&
                    def.difficulty == EventDifficulty.ELITE
                ) return@filter false
            }
            true
        }

        if (candidates.isEmpty()) {
            candidates = if (difficultyFilter != null) {
                eligibleCatalog.filter { it.difficulty == difficultyFilter }
            } else {
                eligibleCatalog.filter { it.id != st.lastEventId }.ifEmpty { eligibleCatalog }
            }
        }

        if (candidates.isEmpty()) return null
        val totalWeight = candidates.sumOf { it.weight.coerceAtLeast(1) }
        var roll = random.nextInt(totalWeight)
        for (item in candidates) {
            roll -= item.weight.coerceAtLeast(1)
            if (roll < 0) return item
        }
        return candidates.last()
    }

    fun resolveRewardsForEvent(
        def: EventDefinition,
        random: java.util.Random = ThreadLocalRandom.current()
    ): MutableMap<Int, ResolvedReward> {
        val result = linkedMapOf<Int, ResolvedReward>()
        val usedPoolIds = mutableSetOf<String>()

        if (def.maxWinners <= 0) {
            result[0] = rollRewardFromDifficulty(def.difficulty, usedPoolIds, random)
        } else {
            val rolled = (1..def.maxWinners).map { pos ->
                val tier = def.difficulty.stepDown(pos - 1)
                rollRewardFromDifficulty(tier, usedPoolIds, random)
            }
            // Garantizar que el dinero siempre vaya estrictamente de mayor a menor según la posición (1.° > 2.° > ...)
            val sortedMoney = rolled.map { it.money }.sortedDescending().toMutableList()
            for (i in 1 until sortedMoney.size) {
                if (sortedMoney[i] >= sortedMoney[i - 1]) {
                    sortedMoney[i] = (sortedMoney[i - 1] - 100L).coerceAtLeast(100L)
                }
            }
            rolled.forEachIndexed { idx, reward ->
                result[idx + 1] = reward.copy(money = sortedMoney[idx])
            }
        }
        return result
    }

    fun rollRewardFromDifficulty(
        difficulty: EventDifficulty,
        excludePoolIds: MutableSet<String> = mutableSetOf(),
        random: java.util.Random = ThreadLocalRandom.current()
    ): ResolvedReward {
        val allPools = EventStore.rewards
        val tierPools = allPools.filter { it.difficulty == difficulty && !excludePoolIds.contains(it.id) }
            .ifEmpty { allPools.filter { it.difficulty == difficulty } }
            .ifEmpty { allPools }

        if (tierPools.isEmpty()) {
            return ResolvedReward(money = 1000L, items = mutableListOf())
        }

        val totalWeight = tierPools.sumOf { it.weight.coerceAtLeast(1) }
        var roll = random.nextInt(totalWeight)
        var chosen = tierPools.last()
        for (entry in tierPools) {
            roll -= entry.weight.coerceAtLeast(1)
            if (roll < 0) {
                chosen = entry
                break
            }
        }
        excludePoolIds.add(chosen.id)

        val minM = chosen.minMoney.coerceAtLeast(0L)
        val maxM = chosen.maxMoney.coerceAtLeast(minM)
        val money = if (maxM > minM) {
            val raw = minM + (random.nextDouble() * (maxM - minM + 1)).toLong()
            // Redondear a múltiplos de 50 para que se vea limpio en el chat
            ((raw + 25L) / 50L) * 50L
        } else {
            minM
        }

        val items = chosen.items.map { spec ->
            val minC = spec.minCount.coerceAtLeast(1)
            val maxC = spec.maxCount.coerceAtLeast(minC)
            val count = if (maxC > minC) minC + random.nextInt(maxC - minC + 1) else minC
            ResolvedRewardItem(
                itemId = spec.itemId,
                displayName = spec.displayName.ifBlank { spec.itemId },
                count = count
            )
        }.toMutableList()

        return ResolvedReward(money = money, items = items)
    }

    fun startEvent(
        def: EventDefinition,
        nowMs: Long = System.currentTimeMillis(),
        countAsDaily: Boolean = true
    ): ActiveEventState {
        if (EventStore.state.activeEvent != null) {
            endActiveEvent(broadcastKey = null, nowMs = nowMs)
        }

        val durationMs = def.durationSeconds.coerceAtLeast(10) * 1000L
        val rewards = resolveRewardsForEvent(def)
        val isPrivate = def.premiosPrivadosOverride ?: EventStore.settings.premiosPrivados

        val baselines = mutableMapOf<String, Int>()
        val srv = server
        if (srv != null && def.objectiveType == ObjectiveType.GET_ITEM) {
            val normId = normalizeItemId(def.itemId)
            for (player in srv.playerList.players) {
                baselines[player.uuid.toString()] = countPlayerInventoryItem(player, normId)
            }
        }

        val active = ActiveEventState(
            definition = def.copy(),
            targetAmount = def.amount.coerceAtLeast(1),
            startedAtEpochMs = nowMs,
            endsAtEpochMs = nowMs + durationMs,
            premiosPrivados = isPrivate,
            positionRewards = rewards,
            progressByPlayer = mutableMapOf(),
            winners = mutableListOf(),
            itemBaselines = baselines
        )

        val st = EventStore.state
        st.activeEvent = active
        st.lastEventId = def.id
        if (countAsDaily) {
            st.completedTodayCount += 1
            st.todayUsedTypes.add(def.objectiveType.name)
            if (def.difficulty == EventDifficulty.ELITE) {
                st.todayHadElite = true
            }
        }
        EventStore.saveState()

        val colorHex = EventStore.settings.chatColorHex
        val title = EventTextCatalog.rawFormatted("event.header", colorHex)
        val body = EventTextCatalog.buildStartNoticeBody(active, colorHex)
        val effectiveDurationSec = if (body.contains("[[PAGE]]")) {
            maxOf(EventStore.settings.hudNoticeDurationSeconds, 12)
        } else {
            EventStore.settings.hudNoticeDurationSeconds
        }
        broadcastHudNotice(
            noticeId = "timed_event_start_${active.startedAtEpochMs}",
            title = title,
            body = body,
            durationSeconds = effectiveDurationSec
        )
        if (srv != null) {
            val chatReminder = EventTextCatalog.buildStartChatReminder(active, colorHex)
            srv.playerList.players.forEach { p ->
                chatReminder.forEach { line -> p.sendSystemMessage(line) }
            }
        }
        syncAllPlayers()
        return active
    }

    fun stopActiveEventByAdmin(): Boolean {
        if (EventStore.state.activeEvent == null) return false
        endActiveEvent(broadcastKey = "event.ended.cancelled")
        return true
    }

    fun restartActiveTimer(newDurationSeconds: Int? = null, nowMs: Long = System.currentTimeMillis()): Boolean {
        val active = EventStore.state.activeEvent ?: return false
        val seconds = (newDurationSeconds ?: active.definition.durationSeconds).coerceAtLeast(5)
        active.definition.durationSeconds = seconds
        active.endsAtEpochMs = nowMs + (seconds * 1000L)
        EventStore.saveState()
        syncAllPlayers()
        return true
    }

    fun setActiveTargetAmount(newAmount: Int): Boolean {
        val active = EventStore.state.activeEvent ?: return false
        active.targetAmount = newAmount.coerceAtLeast(1)
        EventStore.saveState()
        syncAllPlayers()
        return true
    }

    fun debugSetProgress(player: ServerPlayer, amount: Int): Boolean {
        val active = EventStore.state.activeEvent ?: return false
        val key = player.uuid.toString()
        val clamped = amount.coerceAtLeast(0)
        active.progressByPlayer[key] = clamped
        if (clamped >= active.targetAmount && !active.winners.contains(key)) {
            handlePlayerCompletion(player, active)
        } else {
            EventStore.saveState()
            syncToPlayer(player)
        }
        return true
    }

    private fun endActiveEvent(broadcastKey: String?, nowMs: Long = System.currentTimeMillis()) {
        val active = EventStore.state.activeEvent ?: return
        EventStore.state.activeEvent = null
        EventStore.saveState()

        if (broadcastKey != null) {
            val colorHex = EventStore.settings.chatColorHex
            val body = EventTextCatalog.buildEndNoticeBody(active, broadcastKey, colorHex)
            broadcastHudNotice(
                noticeId = "timed_event_end_${nowMs}",
                title = EventTextCatalog.rawFormatted("event.header", colorHex),
                body = body,
                durationSeconds = EventStore.settings.hudNoticeDurationSeconds
            )
        }
        syncAllPlayers()
    }

    data class AutoDeliveryStep(
        val newBaseline: Int,
        val toConsume: Int
    )

    fun computeAutoDelivery(
        current: Int,
        baseline: Int,
        currentProgress: Int,
        targetAmount: Int
    ): AutoDeliveryStep {
        if (current < baseline) {
            return AutoDeliveryStep(newBaseline = current, toConsume = 0)
        }
        val gained = (current - baseline).coerceAtLeast(0)
        val needed = (targetAmount - currentProgress).coerceAtLeast(0)
        val toConsume = minOf(gained, needed)
        return AutoDeliveryStep(newBaseline = baseline, toConsume = toConsume)
    }

    private fun countPlayerInventoryItem(player: ServerPlayer, targetId: String): Int {
        if (targetId.isBlank()) return 0
        var total = 0
        for (stack in player.inventory.items) {
            if (!stack.isEmpty && normalizeItemId(BuiltInRegistries.ITEM.getKey(stack.item).toString()) == targetId) {
                total += stack.count
            }
        }
        for (stack in player.inventory.offhand) {
            if (!stack.isEmpty && normalizeItemId(BuiltInRegistries.ITEM.getKey(stack.item).toString()) == targetId) {
                total += stack.count
            }
        }
        return total
    }

    private fun consumePlayerInventoryItem(player: ServerPlayer, targetId: String, amount: Int): Int {
        if (targetId.isBlank() || amount <= 0) return 0
        var remaining = amount
        fun drainList(list: net.minecraft.core.NonNullList<ItemStack>) {
            for (i in 0 until list.size) {
                if (remaining <= 0) break
                val stack = list[i]
                if (stack.isEmpty) continue
                if (normalizeItemId(BuiltInRegistries.ITEM.getKey(stack.item).toString()) != targetId) continue
                val take = minOf(remaining, stack.count)
                stack.shrink(take)
                remaining -= take
            }
        }
        drainList(player.inventory.items)
        drainList(player.inventory.offhand)
        val consumed = amount - remaining
        if (consumed > 0) {
            player.inventory.setChanged()
            player.inventoryMenu.broadcastChanges()
        }
        return consumed
    }

    fun onPlayerJoin(player: ServerPlayer) {
        val active = EventStore.state.activeEvent
        if (active != null && active.definition.objectiveType == ObjectiveType.GET_ITEM) {
            val key = player.uuid.toString()
            if (!active.itemBaselines.containsKey(key)) {
                val normId = normalizeItemId(active.definition.itemId)
                active.itemBaselines[key] = countPlayerInventoryItem(player, normId)
                EventStore.saveState()
            }
        }
        syncToPlayer(player)
    }

    private fun scanGetItemProgress(srv: MinecraftServer, active: ActiveEventState) {
        val targetId = normalizeItemId(active.definition.itemId)
        if (targetId.isBlank()) return
        for (player in srv.playerList.players.toList()) {
            if (EventStore.state.activeEvent == null) return
            val key = player.uuid.toString()
            if (active.winners.contains(key)) continue
            val current = countPlayerInventoryItem(player, targetId)
            val baseline = active.itemBaselines.getOrPut(key) { current }
            val prev = active.progressByPlayer[key] ?: 0
            val step = computeAutoDelivery(current, baseline, prev, active.targetAmount)
            if (step.newBaseline != baseline) {
                active.itemBaselines[key] = step.newBaseline
                EventStore.saveState()
            }
            if (step.toConsume > 0) {
                val consumed = consumePlayerInventoryItem(player, targetId, step.toConsume)
                if (consumed > 0) {
                    incrementProgress(player, consumed)
                    if (EventStore.state.activeEvent == null) return
                }
            }
        }
    }

    // ==================== HOOKS DE PROGRESO ====================

    fun onPokemonCaptured(player: ServerPlayer, pokemon: Pokemon) {
        val active = EventStore.state.activeEvent ?: return
        val type = active.definition.objectiveType
        if (type != ObjectiveType.CATCH_TYPE && type != ObjectiveType.CATCH_SPECIES) return
        if (matchesPokemon(active.definition, pokemon)) {
            incrementProgress(player, 1)
        }
    }

    fun onPokemonDefeated(player: ServerPlayer, pokemon: Pokemon) {
        val active = EventStore.state.activeEvent ?: return
        if (active.definition.objectiveType != ObjectiveType.DEFEAT_POKEMON) return
        if (matchesPokemon(active.definition, pokemon)) {
            incrementProgress(player, 1)
        }
    }

    fun onPokemonEvolved(player: ServerPlayer, initialSpeciesId: String) {
        val active = EventStore.state.activeEvent ?: return
        if (active.definition.objectiveType != ObjectiveType.EVOLVE_SPECIES) return
        if (isExcludedSpecialPokemon(emptySet(), initialSpeciesId)) return
        val expected = normalizeSpeciesId(active.definition.pokemonId)
        if (expected.isBlank() || expected == normalizeSpeciesId(initialSpeciesId)) {
            incrementProgress(player, 1)
        }
    }

    fun onPvpVictory(player: ServerPlayer) {
        val active = EventStore.state.activeEvent ?: return
        val type = active.definition.objectiveType
        if (type == ObjectiveType.WIN_PVP || type == ObjectiveType.WIN_PVP_OR_SHOWDOWN) {
            incrementProgress(player, 1)
        }
    }

    fun onShowdownVictory(player: ServerPlayer) {
        val active = EventStore.state.activeEvent ?: return
        val type = active.definition.objectiveType
        if (type == ObjectiveType.WIN_SHOWDOWN || type == ObjectiveType.WIN_PVP_OR_SHOWDOWN) {
            incrementProgress(player, 1)
        }
    }

    fun onRctNpcDefeated(player: ServerPlayer, trainerId: String) {
        val active = EventStore.state.activeEvent ?: return
        if (active.definition.objectiveType != ObjectiveType.DEFEAT_RCT_NPC) return
        val expected = active.definition.pokemonId.trim().lowercase()
        if (expected.isBlank() || expected == trainerId.trim().lowercase()) {
            incrementProgress(player, 1)
        }
    }

    fun onItemCrafted(player: ServerPlayer, itemId: String, count: Int) {
        if (count <= 0) return
        val active = EventStore.state.activeEvent ?: return
        if (active.definition.objectiveType != ObjectiveType.CRAFT_ITEM) return
        val expected = normalizeItemId(active.definition.itemId)
        if (expected.isBlank() || expected == normalizeItemId(itemId)) {
            incrementProgress(player, count)
        }
    }

    fun onBadgeObtained(player: ServerPlayer, badgeId: String) {
        val active = EventStore.state.activeEvent ?: return
        if (active.definition.objectiveType != ObjectiveType.OBTAIN_BADGE) return
        val expected = active.definition.badgeId.trim()
        if (expected.isBlank() || expected.equals(badgeId.trim(), ignoreCase = true)) {
            incrementProgress(player, 1)
        }
    }

    fun onMoneyEarned(player: ServerPlayer, delta: Long) {
        if (delta <= 0L) return
        val active = EventStore.state.activeEvent ?: return
        if (active.definition.objectiveType == ObjectiveType.EARN_MONEY) {
            incrementProgress(player, delta.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
        }
    }

    fun onMoneySpent(player: ServerPlayer, delta: Long) {
        if (delta <= 0L) return
        val active = EventStore.state.activeEvent ?: return
        if (active.definition.objectiveType == ObjectiveType.SPEND_MONEY) {
            incrementProgress(player, delta.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
        }
    }

    private fun incrementProgress(player: ServerPlayer, delta: Int) {
        if (delta <= 0) return
        val active = EventStore.state.activeEvent ?: return
        val key = player.uuid.toString()
        if (active.winners.contains(key)) return

        val next = ((active.progressByPlayer[key] ?: 0) + delta).coerceAtMost(active.targetAmount)
        active.progressByPlayer[key] = next

        if (next >= active.targetAmount) {
            handlePlayerCompletion(player, active)
        } else {
            EventStore.saveState()
            syncToPlayer(player)
        }
    }

    private fun handlePlayerCompletion(player: ServerPlayer, active: ActiveEventState) {
        val key = player.uuid.toString()
        if (active.winners.contains(key)) return

        val maxW = active.definition.maxWinners
        if (maxW > 0 && active.winners.size >= maxW) return

        active.winners.add(key)
        active.winnerNames.add(player.gameProfile.name)
        val position = active.winners.size
        val rewardKey = if (maxW <= 0) 0 else position
        val reward = active.positionRewards[rewardKey]
            ?: active.positionRewards.values.lastOrNull()
            ?: ResolvedReward(money = 1000L)

        // Nunca quitar objetos ni Pokémon; solo otorgar premios
        grantReward(player, reward)

        val colorHex = EventStore.settings.chatColorHex
        val playerName = player.gameProfile.name
        val header = EventTextCatalog.rawFormatted("event.header", colorHex)

        if (maxW <= 0) {
            val body = EventTextCatalog.rawFormatted("event.complete.all", colorHex, "player" to playerName)
            broadcastHudNotice("timed_event_done_${System.currentTimeMillis()}", header, body, 8)
            EventStore.saveState()
            syncToPlayer(player)
        } else {
            val remaining = (maxW - position).coerceAtLeast(0)
            val ordinal = EventTextCatalog.spanishOrdinal(position)
            if (remaining <= 0) {
                val completeLine = EventTextCatalog.rawFormatted(
                    "event.complete.final",
                    colorHex,
                    "player" to playerName,
                    "ordinal" to ordinal
                )
                val summaryBody = EventTextCatalog.buildEndNoticeBody(active, "event.ended.completed", colorHex)
                val fullBody = "$completeLine\n\n$summaryBody"
                broadcastHudNotice(
                    "timed_event_end_${System.currentTimeMillis()}",
                    header,
                    fullBody,
                    EventStore.settings.hudNoticeDurationSeconds
                )
                // El último cupo corta inmediatamente el evento
                EventStore.state.activeEvent = null
                EventStore.saveState()
                syncAllPlayers()
            } else {
                val body = EventTextCatalog.rawFormatted(
                    "event.complete.position",
                    colorHex,
                    "player" to playerName,
                    "ordinal" to ordinal,
                    "remaining" to EventTextCatalog.remainingPositionsText(remaining)
                )
                broadcastHudNotice("timed_event_pos_${position}_${System.currentTimeMillis()}", header, body, 8)
                EventStore.saveState()
                syncToPlayer(player)
            }
        }
    }

    private fun grantReward(player: ServerPlayer, reward: ResolvedReward) {
        if (reward.money > 0L && CobbleDollarsBridge.isAvailable()) {
            runCatching { CobbleDollarsBridge.deposit(player, reward.money) }
                .onFailure { logger.warn("No se pudo acreditar dinero de evento a ${player.gameProfile.name}: ${it.message}") }
        }
        for (spec in reward.items) {
            if (spec.count <= 0) continue
            val rl = ResourceLocation.tryParse(spec.itemId.trim()) ?: continue
            val item = BuiltInRegistries.ITEM.get(rl)
            if (item == Items.AIR) {
                logger.warn("Ítem de premio de evento no encontrado en registro: ${spec.itemId}")
                continue
            }
            var left = spec.count
            val maxStack = item.defaultMaxStackSize.coerceAtLeast(1)
            while (left > 0) {
                val batch = minOf(left, maxStack)
                val stack = ItemStack(item, batch)
                if (!player.inventory.add(stack) && !stack.isEmpty) {
                    player.drop(stack, false)
                }
                left -= batch
            }
        }
    }

    fun isExcludedSpecialPokemon(labels: Set<String>, speciesPath: String): Boolean {
        val normLabels = labels.map { it.trim().lowercase() }.toSet()
        if (normLabels.contains("legendary") ||
            normLabels.contains("mythical") ||
            normLabels.contains("ultra_beast") ||
            normLabels.contains("ultrabeast") ||
            normLabels.contains("paradox")
        ) {
            return true
        }
        val cleanSpecies = speciesPath.trim().lowercase()
            .substringAfter(':')
            .substringBefore('#')
            .replace("_", "")
            .replace("-", "")
        return cleanSpecies.isNotBlank() && cleanSpecies in DailyMissionCatalog.EXCLUDED_SPECIES
    }

    fun isExcludedSpecialPokemon(pokemon: Pokemon): Boolean {
        if (pokemon.isLegendary() || pokemon.isMythical() || pokemon.isUltraBeast()) {
            return true
        }
        val combinedLabels = LinkedHashSet<String>()
        combinedLabels.addAll(pokemon.species.labels)
        combinedLabels.addAll(pokemon.form.labels)
        return isExcludedSpecialPokemon(combinedLabels, pokemon.species.resourceIdentifier.path)
    }

    fun matchesTypes(pokemonTypes: Set<String>, primaryFilter: String, secondaryFilter: String): Boolean {
        val normTypes = pokemonTypes.map { it.trim().lowercase() }.toSet()
        val type1 = primaryFilter.trim().lowercase()
        val type2 = secondaryFilter.trim().lowercase()
        if (type1.isNotBlank() && !normTypes.contains(type1)) return false
        if (type2.isNotBlank() && !normTypes.contains(type2)) return false
        return true
    }

    fun matchesPokemon(def: EventDefinition, pokemon: Pokemon): Boolean {
        if (isExcludedSpecialPokemon(pokemon)) return false

        val speciesId = pokemon.species.resourceIdentifier.toString().lowercase()
        val expectedSpecies = normalizeSpeciesId(def.pokemonId)
        if (expectedSpecies.isNotBlank() && speciesId != expectedSpecies) return false

        val types = pokemon.types.map { it.name.lowercase() }.toSet()
        if (!matchesTypes(types, def.pokemonType, def.secondaryPokemonType)) return false

        if (def.gender.isNotBlank() && !pokemon.gender.name.equals(def.gender.trim(), ignoreCase = true)) {
            return false
        }
        if (def.shiny != null && pokemon.shiny != def.shiny) {
            return false
        }
        if (def.minLevel > 0 && pokemon.level < def.minLevel) {
            return false
        }
        if (def.minEvolutionStage > 0) {
            val stage = BulletinStore.evolutionStageOf(pokemon.form)
            if (stage < def.minEvolutionStage) return false
        }

        if (def.minPerfectIvs > 0 || def.minTotalIvs > 0) {
            val ivValues = coreStats().map { pokemon.ivs.getOrDefault(it) }
            val perfectCount = ivValues.count { it >= 31 }
            val totalIvs = ivValues.sum()
            if (def.minPerfectIvs > 0 && perfectCount < def.minPerfectIvs) return false
            if (def.minTotalIvs > 0 && totalIvs < def.minTotalIvs) return false
        }

        if (def.minTotalEvs > 0) {
            val totalEvs = coreStats().sumOf { pokemon.evs.getOrDefault(it) }
            if (totalEvs < def.minTotalEvs) return false
        }

        if (def.pokemonProperties.isNotBlank()) {
            val matches = runCatching { PokemonProperties.parse(def.pokemonProperties).matches(pokemon) }.getOrDefault(false)
            if (!matches) return false
        }
        return true
    }

    fun broadcastHudNotice(noticeId: String, title: String, body: String, durationSeconds: Int) {
        val srv = server ?: return
        val payload = EventNoticePayload(
            noticeId = noticeId,
            title = title,
            body = body,
            colorHex = EventStore.settings.chatColorHex,
            durationSeconds = durationSeconds.coerceIn(3, 300)
        )
        srv.playerList.players.forEach { player ->
            runCatching {
                if (ServerPlayNetworking.canSend(player, EventNoticePayload.TYPE)) {
                    ServerPlayNetworking.send(player, payload)
                }
            }
        }
    }

    fun sendHudNotice(player: ServerPlayer, noticeId: String, title: String, body: String, durationSeconds: Int) {
        val payload = EventNoticePayload(
            noticeId = noticeId,
            title = title,
            body = body,
            colorHex = EventStore.settings.chatColorHex,
            durationSeconds = durationSeconds.coerceIn(3, 300)
        )
        runCatching {
            if (ServerPlayNetworking.canSend(player, EventNoticePayload.TYPE)) {
                ServerPlayNetworking.send(player, payload)
            }
        }
    }

    fun syncAllPlayers() {
        val srv = server ?: return
        srv.playerList.players.forEach { syncToPlayer(it) }
    }

    fun syncToPlayer(player: ServerPlayer) {
        val active = EventStore.state.activeEvent
        val colorHex = EventStore.settings.chatColorHex
        val payload = if (active == null) {
            EventSyncPayload.inactive(colorHex)
        } else {
            val key = player.uuid.toString()
            val prog = (active.progressByPlayer[key] ?: 0).coerceAtMost(active.targetAmount)
            val totalDurationMs = active.definition.durationSeconds.coerceAtLeast(1) * 1000L
            val remainingMs = (active.endsAtEpochMs - System.currentTimeMillis()).coerceAtLeast(0L)
            EventSyncPayload(
                active = true,
                hudLabel = formatHudLabel(active.definition),
                progress = prog,
                targetAmount = active.targetAmount,
                remainingMs = remainingMs,
                totalDurationMs = totalDurationMs,
                colorHex = colorHex,
                completedByPlayer = active.winners.contains(key)
            )
        }
        runCatching {
            if (ServerPlayNetworking.canSend(player, EventSyncPayload.TYPE)) {
                ServerPlayNetworking.send(player, payload)
            }
        }
    }

    fun formatHudLabel(def: EventDefinition): String {
        val base = def.hudLabel.ifBlank { def.actionDescription }.trim()
        if (def.objectiveType == ObjectiveType.CRAFT_ITEM && !base.startsWith("Craftear", ignoreCase = true)) {
            return "Craftear $base"
        }
        return base
    }

    fun normalizeItemId(raw: String): String {
        val trimmed = raw.trim().lowercase()
        if (trimmed.isBlank()) return ""
        return if (trimmed.contains(':')) trimmed else "minecraft:$trimmed"
    }

    fun normalizeSpeciesId(raw: String): String {
        val trimmed = raw.trim().lowercase()
        if (trimmed.isBlank()) return ""
        return if (trimmed.contains(':')) trimmed else "cobblemon:$trimmed"
    }
}
