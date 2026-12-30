package com.desgraciamon.events

import com.desgraciamon.announcements.DailyMissionCatalog
import com.desgraciamon.announcements.ObjectiveType
import com.desgraciamon.economy.MarketStore
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Random

class TimedEventsTest {

    @Test
    fun `seed catalog has at least 50 distinct events per difficulty with no IV RNG or badges`() {
        val events = EventCatalogSeed.defaultEvents()
        assertEquals(240, events.size)
        assertEquals(240, events.map { it.id }.toSet().size)

        val byDiff = events.groupingBy { it.difficulty }.eachCount()
        assertEquals(65, byDiff[EventDifficulty.BASE])
        assertEquals(65, byDiff[EventDifficulty.MEDIO])
        assertEquals(55, byDiff[EventDifficulty.ALTO])
        assertEquals(55, byDiff[EventDifficulty.ELITE])
        assertTrue(byDiff.values.all { it >= 50 })

        for (ev in events) {
            assertFalse(ev.objectiveType == ObjectiveType.OBTAIN_BADGE, "Gym badge event not allowed: ${ev.id}")
            assertFalse(ev.actionDescription.contains("insignia", ignoreCase = true), "Gym badge text in ${ev.id}")
            assertEquals(0, ev.minPerfectIvs, "IV RNG event not allowed: ${ev.id}")
            assertEquals(0, ev.minTotalIvs, "Total IV RNG event not allowed: ${ev.id}")
            val speciesShort = ev.pokemonId.trim().lowercase().substringAfter(':')
            assertFalse(speciesShort.isNotEmpty() && speciesShort in DailyMissionCatalog.EXCLUDED_SPECIES, "Excluded species in ${ev.id}: $speciesShort")
            if (ev.objectiveType == ObjectiveType.GET_ITEM) {
                assertTrue(ev.actionDescription.startsWith("entregar "), "GET_ITEM must state delivery in ${ev.id}: ${ev.actionDescription}")
            }
            assertFalse(ev.actionDescription.isBlank(), "Blank actionDescription in ${ev.id}")
            assertFalse(ev.hudLabel.isBlank(), "Blank hudLabel in ${ev.id}")
            assertFalse(ev.actionDescription.contains("cobblemon:"), "Raw ID leaked in ${ev.id}")
            assertFalse(ev.actionDescription.contains("minecraft:"), "Raw ID leaked in ${ev.id}")
            assertFalse(ev.actionDescription.contains("is shiny", ignoreCase = true), "Technical tag leaked in ${ev.id}")
            assertFalse(ev.actionDescription.contains(" de hierro ") && !ev.actionDescription.contains("lingotes de hierro") && !ev.actionDescription.contains("hierro crudo") && !ev.actionDescription.contains("bloques de hierro"),
                "Ambiguous iron name in ${ev.id}: ${ev.actionDescription}")
        }
    }

    @Test
    fun `seed rewards has 50 pools per difficulty, no token_pirata, and balanced money`() {
        val rewards = EventCatalogSeed.defaultRewards()
        assertEquals(200, rewards.size)
        assertEquals(200, rewards.map { it.id }.toSet().size)

        val byDiff = rewards.groupingBy { it.difficulty }.eachCount()
        assertEquals(50, byDiff[EventDifficulty.BASE])
        assertEquals(50, byDiff[EventDifficulty.MEDIO])
        assertEquals(50, byDiff[EventDifficulty.ALTO])
        assertEquals(50, byDiff[EventDifficulty.ELITE])

        for (pool in rewards) {
            assertTrue(pool.items.isNotEmpty(), "Empty items in ${pool.id}")
            for (item in pool.items) {
                assertFalse(item.itemId.contains("token_pirata", ignoreCase = true), "token_pirata forbidden in ${pool.id}")
                assertFalse(item.displayName.contains("pirata", ignoreCase = true), "token_pirata forbidden in ${pool.id}")
            }
            when (pool.difficulty) {
                EventDifficulty.BASE -> assertTrue(pool.minMoney >= 1000L && pool.maxMoney <= 2500L, "Out of range BASE money in ${pool.id}")
                EventDifficulty.MEDIO -> assertTrue(pool.minMoney >= 2500L && pool.maxMoney <= 5000L, "Out of range MEDIO money in ${pool.id}")
                EventDifficulty.ALTO -> assertTrue(pool.minMoney >= 7500L && pool.maxMoney <= 12750L, "Out of range ALTO money in ${pool.id}")
                EventDifficulty.ELITE -> assertTrue(pool.minMoney >= 13500L && pool.maxMoney <= 22500L, "Out of range ELITE money in ${pool.id}")
            }
        }
    }

    @Test
    fun `venezuela schedule honors window, minGapMinutes, and daily variety rules`(@TempDir tempDir: Path) {
        EventStore.configurePaths(tempDir.toFile(), File(tempDir.toFile(), "state.json"))
        EventStore.loadAll()

        val zone = ZoneId.of("America/Caracas")
        val morning = ZonedDateTime.of(LocalDate.of(2026, 11, 29), LocalTime.of(6, 0), zone)
        val times = TimedEventManager.generateRandomScheduleForDay(
            now = morning,
            count = 2,
            windowStartStr = "08:00",
            windowEndStr = "19:00",
            minGapMinutes = 120,
            random = Random(42L)
        )
        assertEquals(2, times.size)
        assertTrue(times[1] - times[0] >= 120 * 60L)

        val windowStart = LocalDate.of(2026, 11, 29).atTime(8, 0).atZone(zone).toEpochSecond()
        val windowEnd = LocalDate.of(2026, 11, 29).atTime(19, 0).atZone(zone).toEpochSecond()
        for (t in times) {
            assertTrue(t in windowStart until windowEnd)
        }

        // Si ya salió ELITE hoy y un tipo de objetivo, no debe elegir otro ELITE ni repetir ese tipo
        EventStore.state.todayHadElite = true
        EventStore.state.todayUsedTypes.add(ObjectiveType.CATCH_TYPE.name)
        val picked = TimedEventManager.pickDailyRandomEvent(respectDailyVariety = true, random = Random(99L))
        assertTrue(picked != null)
        assertFalse(picked!!.difficulty == EventDifficulty.ELITE)
        assertFalse(picked.objectiveType == ObjectiveType.CATCH_TYPE)
    }

    @Test
    fun `chat messages follow voluntary wording, blank line separation, private rewards, and position wording`(@TempDir tempDir: Path) {
        EventStore.configurePaths(tempDir.toFile(), File(tempDir.toFile(), "state.json"))
        EventStore.loadAll()

        val def = EventDefinition(
            id = "test_fire",
            difficulty = EventDifficulty.ALTO,
            objectiveType = ObjectiveType.CATCH_TYPE,
            actionDescription = "capturar 10 Pokémon de tipo Fuego",
            hudLabel = "Capturas Fuego",
            amount = 10,
            durationSeconds = 600,
            maxWinners = 3
        )
        val rewards = TimedEventManager.resolveRewardsForEvent(def, Random(7L))
        val active = ActiveEventState(
            definition = def,
            targetAmount = 10,
            startedAtEpochMs = 1000L,
            endsAtEpochMs = 601_000L,
            premiosPrivados = false,
            positionRewards = rewards
        )

        val publicLines = EventTextCatalog.buildStartMessages(active, "#FF9900")
        assertEquals("Evento", publicLines[0].string)
        assertEquals("", publicLines[1].string)
        assertTrue(publicLines[2].string.contains("Los primeros 3 jugadores que logren capturar 10 Pokémon de tipo Fuego en 10 minutos"))
        assertFalse(publicLines[2].string.contains("tienen que", ignoreCase = true))
        assertEquals("", publicLines[3].string)
        assertEquals("Recompensas:", publicLines[4].string)
        assertTrue(publicLines[5].string.startsWith("1.° ("))
        assertTrue(publicLines[6].string.startsWith("2.° ("))
        assertTrue(publicLines[7].string.startsWith("3.° ("))

        val privateActive = active.copy(premiosPrivados = true)
        val privateLines = EventTextCatalog.buildStartMessages(privateActive, "#FF9900")
        assertEquals(3, privateLines.size)

        val publicNoticeBody = EventTextCatalog.buildStartNoticeBody(active, "#FF9900")
        assertTrue(publicNoticeBody.contains("Los primeros 3 jugadores que logren capturar 10 Pokémon de tipo Fuego en 10 minutos"))
        assertTrue(publicNoticeBody.contains("\n[[PAGE]]\n"))
        assertTrue(publicNoticeBody.contains("Recompensas:"))
        assertTrue(publicNoticeBody.contains("1.° ("))
        val privateNoticeBody = EventTextCatalog.buildStartNoticeBody(privateActive, "#FF9900")
        assertFalse(privateNoticeBody.contains("[[PAGE]]"))
        assertFalse(privateNoticeBody.contains("Recompensas:"))

        assertEquals("primero", EventTextCatalog.spanishOrdinal(1))
        assertEquals("quinto", EventTextCatalog.spanishOrdinal(5))
        assertEquals("queda 1 posición", EventTextCatalog.remainingPositionsText(1))
        assertEquals("quedan 4 posiciones", EventTextCatalog.remainingPositionsText(4))
    }

    @Test
    fun `megastone id detection includes empty megastone and all mega_showdown and zamega stones`() {
        assertTrue(MarketStore.isMegastoneItemId("mega_showdown:mega_stone"))
        assertTrue(MarketStore.isMegastoneItemId("mega_showdown:charizardite_x"))
        assertTrue(MarketStore.isMegastoneItemId("mega_showdown:lucarionite_z"))
        assertTrue(MarketStore.isMegastoneItemId("zamega:darkranite"))
        assertFalse(MarketStore.isMegastoneItemId("mega_showdown:keystone"))
        assertFalse(MarketStore.isMegastoneItemId("minecraft:diamond"))
        assertEquals("Megapiedra Vacía", MarketStore.formatMegastoneDisplayName("mega_showdown:mega_stone"))
        assertEquals("Charizardita X", MarketStore.formatMegastoneDisplayName("mega_showdown:charizardite_x"))
    }

    @Test
    fun `single winner text has no typo, singularizes count 1 items, and rewards are bold`(@TempDir tempDir: Path) {
        EventStore.configurePaths(tempDir.toFile(), File(tempDir.toFile(), "state.json"))
        EventStore.loadAll()

        val singleBody = EventTextCatalog.rawFormatted("event.body.single", "#FF9900", "action" to "capturar 1 Beldum", "time" to "20 minutos")
        assertTrue(singleBody.contains("recibirá recompensa"))
        assertFalse(singleBody.contains("recibirirá"))

        val rewardLine = EventTextCatalog.rawFormatted("event.rewards.single", "#FF9900", "reward" to "$1,500 + Piedra Trueno")
        assertTrue(rewardLine.contains("<bold>"))

        val summaryOne = EventTextCatalog.formatRewardSummary(
            ResolvedReward(
                money = 1850L,
                items = mutableListOf(
                    ResolvedRewardItem("cobblemon:thunder_stone", "Piedras Trueno", 1),
                    ResolvedRewardItem("cobblemon:rare_candy", "Caramelos Raros", 1),
                    ResolvedRewardItem("minecraft:golden_apple", "Manzanas Doradas", 2)
                )
            )
        )
        assertEquals("$1,850 + Piedra Trueno + Caramelo Raro + 2 Manzanas Doradas", summaryOne)
    }

    @Test
    fun `money by position is strictly descending and dual types match single type filter`(@TempDir tempDir: Path) {
        EventStore.configurePaths(tempDir.toFile(), File(tempDir.toFile(), "state.json"))
        EventStore.loadAll()

        val baseTop5 = EventDefinition(
            id = "base_top5_test",
            difficulty = EventDifficulty.BASE,
            objectiveType = ObjectiveType.DEFEAT_POKEMON,
            actionDescription = "derrotar 6 Pokémon salvajes de tipo Fuego",
            hudLabel = "Derrotar Fuego",
            amount = 6,
            durationSeconds = 540,
            maxWinners = 5,
            pokemonType = "fire"
        )
        val rewards = TimedEventManager.resolveRewardsForEvent(baseTop5, Random(123L))
        assertEquals(5, rewards.size)
        for (pos in 1 until 5) {
            assertTrue(rewards[pos]!!.money > rewards[pos + 1]!!.money, "Expected pos $pos > pos ${pos + 1}")
        }

        // Doble tipo (Fuego/Volador) debe contar para evento de tipo Fuego
        assertTrue(TimedEventManager.matchesTypes(setOf("fire", "flying"), "fire", ""))
        assertFalse(TimedEventManager.matchesTypes(setOf("water", "flying"), "fire", ""))
        assertTrue(TimedEventManager.matchesTypes(setOf("fire", "flying"), "fire", "flying"))
    }

    @Test
    fun `end notice summarizes winners for all, top_n, single, and no winners`(@TempDir tempDir: Path) {
        EventStore.configurePaths(tempDir.toFile(), File(tempDir.toFile(), "state.json"))
        EventStore.loadAll()

        val allDef = EventDefinition(id = "e_all", maxWinners = 0)
        val allState = ActiveEventState(definition = allDef, winnerNames = mutableListOf("Kael", "Sofía", "Mateo"))
        val allEnd = EventTextCatalog.buildEndNoticeBody(allState, "event.ended.timeout", "#FF9900")
        assertTrue(allEnd.contains("Completaron el evento:"))
        assertTrue(allEnd.contains("Kael</color>\n"))
        assertTrue(allEnd.contains("Sofía</color>\n"))
        assertTrue(allEnd.endsWith("</color>") && allEnd.contains("Mateo"))

        val posDef = EventDefinition(id = "e_pos", maxWinners = 3)
        val posState = ActiveEventState(definition = posDef, winnerNames = mutableListOf("Kael", "Sofía"))
        val posEnd = EventTextCatalog.buildEndNoticeBody(posState, "event.ended.timeout", "#FF9900")
        assertTrue(posEnd.contains("Posiciones:"))
        assertTrue(posEnd.contains("1.°</bold> Kael"))
        assertTrue(posEnd.contains("2.°</bold> Sofía"))

        val singleDef = EventDefinition(id = "e_one", maxWinners = 1)
        val singleState = ActiveEventState(definition = singleDef, winnerNames = mutableListOf("Kael"))
        val singleEnd = EventTextCatalog.buildEndNoticeBody(singleState, "event.ended.completed", "#FF9900")
        assertTrue(singleEnd.contains("Ganador:</bold> Kael"))

        val emptyState = ActiveEventState(definition = singleDef, winnerNames = mutableListOf())
        val emptyEnd = EventTextCatalog.buildEndNoticeBody(emptyState, "event.ended.timeout", "#FF9900")
        assertTrue(emptyEnd.contains("Nadie logró completar el evento."))
    }

    @Test
    fun `special pokemon exclusion filters legendaries mythicals ultra beasts and paradoxes`() {
        assertTrue(TimedEventManager.isExcludedSpecialPokemon(setOf("legendary"), "custommon"))
        assertTrue(TimedEventManager.isExcludedSpecialPokemon(setOf("mythical"), "custommon"))
        assertTrue(TimedEventManager.isExcludedSpecialPokemon(setOf("ultra_beast"), "custommon"))
        assertTrue(TimedEventManager.isExcludedSpecialPokemon(setOf("paradox"), "custommon"))
        assertTrue(TimedEventManager.isExcludedSpecialPokemon(emptySet(), "cobblemon:mewtwo"))
        assertTrue(TimedEventManager.isExcludedSpecialPokemon(emptySet(), "cobblemon:fluttermane"))
        assertTrue(TimedEventManager.isExcludedSpecialPokemon(emptySet(), "cobblemon:nihilego"))
        assertFalse(TimedEventManager.isExcludedSpecialPokemon(setOf("gen1"), "cobblemon:pikachu"))
        assertFalse(TimedEventManager.isExcludedSpecialPokemon(emptySet(), "cobblemon:beldum"))
    }

    @Test
    fun `get item auto delivery computes consumption cleanly and warns players`(@TempDir tempDir: Path) {
        EventStore.configurePaths(tempDir.toFile(), File(tempDir.toFile(), "state.json"))
        EventStore.loadAll()

        // Tenía 16 bonguris antes del evento -> no se quitan ni cuentan si no consigue nuevos o los suelta y recoge
        assertEquals(TimedEventManager.AutoDeliveryStep(16, 0), TimedEventManager.computeAutoDelivery(16, 16, 0, 16))
        // Tira esos 16 bonguris al suelo -> baseline pasa a 0 sin consumir
        assertEquals(TimedEventManager.AutoDeliveryStep(0, 0), TimedEventManager.computeAutoDelivery(0, 16, 0, 16))
        // Los vuelve a recoger -> ahora sí cuenta y consume los 16
        assertEquals(TimedEventManager.AutoDeliveryStep(0, 16), TimedEventManager.computeAutoDelivery(16, 0, 0, 16))
        // Tenía 10 antes del evento -> no consume
        assertEquals(TimedEventManager.AutoDeliveryStep(10, 0), TimedEventManager.computeAutoDelivery(10, 10, 0, 24))
        // Entran 5 nuevos -> consume 5 y mantiene baseline en 10
        assertEquals(TimedEventManager.AutoDeliveryStep(10, 5), TimedEventManager.computeAutoDelivery(15, 10, 0, 24))
        // Entran más de los que faltan (progreso 20/24, entran 10) -> solo consume 4
        assertEquals(TimedEventManager.AutoDeliveryStep(10, 4), TimedEventManager.computeAutoDelivery(20, 10, 20, 24))
        // Tira ítems propios debajo del baseline -> reajusta baseline sin consumir
        assertEquals(TimedEventManager.AutoDeliveryStep(6, 0), TimedEventManager.computeAutoDelivery(6, 10, 5, 24))

        val getDef = EventDefinition(
            id = "test_delivery",
            difficulty = EventDifficulty.MEDIO,
            objectiveType = ObjectiveType.GET_ITEM,
            actionDescription = "entregar 20 diamantes",
            hudLabel = "Diamantes",
            amount = 20,
            durationSeconds = 600,
            maxWinners = 3,
            itemId = "minecraft:diamond"
        )
        val state = ActiveEventState(definition = getDef, targetAmount = 20, premiosPrivados = true)
        val chatLines = EventTextCatalog.buildStartMessages(state, "#FF9900")
        assertTrue(chatLines.any { it.string.contains("consumen automáticamente", ignoreCase = true) })
        val noticeBody = EventTextCatalog.buildStartNoticeBody(state, "#FF9900")
        assertTrue(noticeBody.contains("consumen automáticamente", ignoreCase = true))

        val catchDef = EventDefinition(id = "test_catch", objectiveType = ObjectiveType.CATCH_TYPE, actionDescription = "capturar 5 Pokémon", hudLabel = "Capturas")
        val catchNotice = EventTextCatalog.buildStartNoticeBody(ActiveEventState(definition = catchDef, premiosPrivados = true), "#FF9900")
        assertFalse(catchNotice.contains("consumen automáticamente", ignoreCase = true))

        // Recordatorio en chat sin título ni recompensas
        val reminderState = ActiveEventState(
            definition = getDef,
            targetAmount = 20,
            premiosPrivados = false,
            positionRewards = TimedEventManager.resolveRewardsForEvent(getDef, Random(3L))
        )
        val reminderLines = EventTextCatalog.buildStartChatReminder(reminderState, "#FF9900")
        assertEquals(2, reminderLines.size)
        assertTrue(reminderLines.none { it.string.equals("Evento", ignoreCase = true) })
        assertTrue(reminderLines.none { it.string.startsWith("Recompensa") || it.string.startsWith("1.°") })
        assertTrue(reminderLines.any { it.string.contains("entregar 20 diamantes") })
        assertTrue(reminderLines.any { it.string.contains("consumen automáticamente", ignoreCase = true) })

        // Craftear prefijado en etiqueta de progreso HUD
        val craftDef = EventDefinition(id = "test_craft", objectiveType = ObjectiveType.CRAFT_ITEM, actionDescription = "craftear 16 Poké Balls", hudLabel = "Poké Balls")
        assertEquals("Craftear Poké Balls", TimedEventManager.formatHudLabel(craftDef))
        val alreadyPrefixed = craftDef.copy(hudLabel = "Craftear Ultra Balls")
        assertEquals("Craftear Ultra Balls", TimedEventManager.formatHudLabel(alreadyPrefixed))
        assertEquals("Diamantes", TimedEventManager.formatHudLabel(getDef))
    }
}
