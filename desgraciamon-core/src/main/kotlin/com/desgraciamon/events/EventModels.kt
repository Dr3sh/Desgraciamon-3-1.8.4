package com.desgraciamon.events

import com.desgraciamon.announcements.ObjectiveType
import com.google.gson.annotations.SerializedName

enum class EventDifficulty {
    @SerializedName("BASE") BASE,
    @SerializedName("MEDIO") MEDIO,
    @SerializedName("ALTO") ALTO,
    @SerializedName("ELITE") ELITE;

    fun stepDown(steps: Int): EventDifficulty {
        val idx = (ordinal - steps).coerceAtLeast(0)
        return entries[idx]
    }
}

data class EventSettings(
    var timezone: String = "America/Caracas",
    var eventsPerDay: Int = 2,
    var windowStart: String = "08:00",
    var windowEnd: String = "19:00",
    var minGapMinutes: Int = 120,
    var minOnlinePlayers: Int = 1,
    var premiosPrivados: Boolean = false,
    var chatColorHex: String = "#FF9900",
    var hudNoticeDurationSeconds: Int = 15,
    var allowSameDayRepeatType: Boolean = false,
    var allowTwoElitePerDay: Boolean = false
)

data class EventDefinition(
    var id: String = "",
    var difficulty: EventDifficulty = EventDifficulty.BASE,
    var objectiveType: ObjectiveType = ObjectiveType.GET_ITEM,
    var actionDescription: String = "",
    var hudLabel: String = "",
    var amount: Int = 1,
    var durationSeconds: Int = 600,
    var maxWinners: Int = 0, // 0 = todos ganan lo mismo, >= 1 = cupos limitados por orden de llegada
    var itemId: String = "",
    var pokemonId: String = "",
    var pokemonType: String = "",
    var secondaryPokemonType: String = "",
    var pokemonProperties: String = "",
    var gender: String = "", // "", "female", "male", "genderless"
    var shiny: Boolean? = null,
    var minPerfectIvs: Int = 0,
    var minTotalIvs: Int = 0,
    var minTotalEvs: Int = 0,
    var minLevel: Int = 0,
    var minEvolutionStage: Int = 0,
    var badgeId: String = "",
    var weight: Int = 10,
    var premiosPrivadosOverride: Boolean? = null
)

data class RewardItemSpec(
    var itemId: String = "",
    var displayName: String = "",
    var minCount: Int = 1,
    var maxCount: Int = 1
)

data class RewardPoolEntry(
    var id: String = "",
    var difficulty: EventDifficulty = EventDifficulty.BASE,
    var weight: Int = 10,
    var minMoney: Long = 1000L,
    var maxMoney: Long = 2000L,
    var items: MutableList<RewardItemSpec> = mutableListOf()
)

data class ResolvedRewardItem(
    var itemId: String = "",
    var displayName: String = "",
    var count: Int = 1
)

data class ResolvedReward(
    var money: Long = 0L,
    var items: MutableList<ResolvedRewardItem> = mutableListOf()
)

data class ActiveEventState(
    var definition: EventDefinition = EventDefinition(),
    var targetAmount: Int = 1,
    var startedAtEpochMs: Long = 0L,
    var endsAtEpochMs: Long = 0L,
    var premiosPrivados: Boolean = false,
    var positionRewards: MutableMap<Int, ResolvedReward> = mutableMapOf(),
    var progressByPlayer: MutableMap<String, Int> = mutableMapOf(),
    var winners: MutableList<String> = mutableListOf(),
    var winnerNames: MutableList<String> = mutableListOf(),
    var itemBaselines: MutableMap<String, Int> = mutableMapOf()
)

data class PersistedEventsState(
    var dayKey: String = "",
    var scheduledEpochSeconds: MutableList<Long> = mutableListOf(),
    var completedTodayCount: Int = 0,
    var todayUsedTypes: MutableSet<String> = mutableSetOf(),
    var todayHadElite: Boolean = false,
    var lastEventId: String = "",
    var activeEvent: ActiveEventState? = null
)
