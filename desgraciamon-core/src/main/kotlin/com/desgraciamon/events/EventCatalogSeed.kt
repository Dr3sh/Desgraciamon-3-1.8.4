package com.desgraciamon.events

import com.desgraciamon.announcements.ObjectiveType

object EventCatalogSeed {

    fun defaultEvents(): List<EventDefinition> {
        val list = mutableListOf<EventDefinition>()
        addBaseEvents(list)
        addMediumEvents(list)
        addHighEvents(list)
        addEliteEvents(list)
        return list
    }

    fun defaultRewards(): List<RewardPoolEntry> {
        val list = mutableListOf<RewardPoolEntry>()
        addBaseRewards(list)
        addMediumRewards(list)
        addHighRewards(list)
        addEliteRewards(list)
        return list
    }

    // ==================== EVENTOS (240 TOTAL: 65 BASE, 65 MEDIO, 55 ALTO, 55 ELITE) ====================

    private fun addBaseEvents(out: MutableList<EventDefinition>) {
        // 1..15: GET_ITEM (nombres exactos en español, entrega automática con consumo)
        val baseItems = listOf(
            Triple("minecraft:iron_ingot", "entregar 24 lingotes de hierro", "Lingotes de hierro") to 24,
            Triple("minecraft:raw_iron", "entregar 24 de hierro crudo", "Hierro crudo") to 24,
            Triple("minecraft:copper_ingot", "entregar 32 lingotes de cobre", "Lingotes de cobre") to 32,
            Triple("minecraft:coal", "entregar 32 unidades de carbón", "Carbón") to 32,
            Triple("minecraft:gold_ingot", "entregar 16 lingotes de oro", "Lingotes de oro") to 16,
            Triple("minecraft:redstone", "entregar 48 de polvo de redstone", "Polvo de redstone") to 48,
            Triple("minecraft:lapis_lazuli", "entregar 32 de lapislázuli", "Lapislázuli") to 32,
            Triple("minecraft:quartz", "entregar 32 de cuarzo del Nether", "Cuarzo del Nether") to 32,
            Triple("minecraft:oak_log", "entregar 48 troncos de roble", "Troncos de roble") to 48,
            Triple("minecraft:cobblestone", "entregar 64 de adoquín", "Adoquín") to 64,
            Triple("minecraft:sand", "entregar 64 bloques de arena", "Arena") to 64,
            Triple("minecraft:leather", "entregar 16 unidades de cuero", "Cuero") to 16,
            Triple("minecraft:sugar_cane", "entregar 32 cañas de azúcar", "Caña de azúcar") to 32,
            Triple("cobblemon:red_apricorn", "entregar 16 bonguris rojos", "Bonguri rojo") to 16,
            Triple("cobblemon:blue_apricorn", "entregar 16 bonguris azules", "Bonguri azul") to 16
        )
        baseItems.forEachIndexed { idx, (triple, amt) ->
            out += EventDefinition(
                id = "base_item_${idx + 1}",
                difficulty = EventDifficulty.BASE,
                objectiveType = ObjectiveType.GET_ITEM,
                actionDescription = triple.second,
                hudLabel = triple.third,
                amount = amt,
                durationSeconds = 480,
                maxWinners = if (idx % 3 == 0) 5 else 0,
                itemId = triple.first
            )
        }

        // 16..27: CRAFT_ITEM
        val baseCrafts = listOf(
            Triple("cobblemon:poke_ball", "craftear 16 Poké Balls", "Poké Balls") to 16,
            Triple("cobblemon:great_ball", "craftear 12 Super Balls", "Super Balls") to 12,
            Triple("cobblemon:ultra_ball", "craftear 10 Ultra Balls", "Ultra Balls") to 10,
            Triple("cobblemon:heal_ball", "craftear 8 Sana Balls", "Sana Balls") to 8,
            Triple("cobblemon:net_ball", "craftear 8 Malla Balls", "Malla Balls") to 8,
            Triple("cobblemon:nest_ball", "craftear 8 Nido Balls", "Nido Balls") to 8,
            Triple("cobblemon:potion", "craftear 8 Pociones", "Pociones") to 8,
            Triple("minecraft:bread", "craftear 16 panes", "Panes") to 16,
            Triple("minecraft:torch", "craftear 32 antorchas", "Antorchas") to 32,
            Triple("minecraft:chest", "craftear 8 cofres", "Cofres") to 8,
            Triple("minecraft:glass", "entregar 32 bloques de cristal", "Bloques de cristal") to 32,
            Triple("minecraft:baked_potato", "entregar 16 patatas asadas", "Patatas asadas") to 16
        )
        baseCrafts.forEachIndexed { idx, (triple, amt) ->
            val objType = if (idx >= 10) ObjectiveType.GET_ITEM else ObjectiveType.CRAFT_ITEM
            out += EventDefinition(
                id = "base_craft_${idx + 1}",
                difficulty = EventDifficulty.BASE,
                objectiveType = objType,
                actionDescription = triple.second,
                hudLabel = triple.third,
                amount = amt,
                durationSeconds = 480,
                maxWinners = if (idx % 2 == 0) 0 else 5,
                itemId = triple.first
            )
        }

        // 28..45: CATCH_TYPE (18 tipos en versión fácil)
        val allTypes = listOf(
            "normal" to "Normal", "fire" to "Fuego", "water" to "Agua", "grass" to "Planta",
            "electric" to "Eléctrico", "ice" to "Hielo", "fighting" to "Lucha", "poison" to "Veneno",
            "ground" to "Tierra", "flying" to "Volador", "psychic" to "Psíquico", "bug" to "Bicho",
            "rock" to "Roca", "ghost" to "Fantasma", "dragon" to "Dragón", "dark" to "Siniestro",
            "steel" to "Acero", "fairy" to "Hada"
        )
        allTypes.forEachIndexed { idx, (typeKey, typeEs) ->
            out += EventDefinition(
                id = "base_catch_type_${typeKey}",
                difficulty = EventDifficulty.BASE,
                objectiveType = ObjectiveType.CATCH_TYPE,
                actionDescription = "capturar 4 Pokémon de tipo $typeEs",
                hudLabel = "Capturas tipo $typeEs",
                amount = 4,
                durationSeconds = 600,
                maxWinners = if (idx % 2 == 0) 0 else 5,
                pokemonType = typeKey
            )
        }

        // 46..55: DEFEAT_POKEMON base
        val defeatTypesBase = listOf(
            "normal" to "Normal", "bug" to "Bicho", "grass" to "Planta", "water" to "Agua",
            "flying" to "Volador", "rock" to "Roca", "ground" to "Tierra", "fire" to "Fuego",
            "electric" to "Eléctrico", "poison" to "Veneno"
        )
        defeatTypesBase.forEachIndexed { idx, (typeKey, typeEs) ->
            out += EventDefinition(
                id = "base_defeat_${typeKey}",
                difficulty = EventDifficulty.BASE,
                objectiveType = ObjectiveType.DEFEAT_POKEMON,
                actionDescription = "derrotar 6 Pokémon salvajes de tipo $typeEs",
                hudLabel = "Derrotar tipo $typeEs",
                amount = 6,
                durationSeconds = 540,
                maxWinners = if (idx % 3 == 0) 5 else 0,
                pokemonType = typeKey
            )
        }

        // 56..60: EVOLVE_SPECIES base
        repeat(5) { idx ->
            val amt = if (idx < 3) 1 else 2
            val label = if (amt == 1) "evolucionar 1 Pokémon" else "evolucionar 2 Pokémon"
            out += EventDefinition(
                id = "base_evolve_${idx + 1}",
                difficulty = EventDifficulty.BASE,
                objectiveType = ObjectiveType.EVOLVE_SPECIES,
                actionDescription = label,
                hudLabel = "Evoluciones",
                amount = amt,
                durationSeconds = 600,
                maxWinners = if (idx % 2 == 0) 0 else 5
            )
        }

        // 61..65: Economía / Combate suave
        out += EventDefinition("base_earn_1", EventDifficulty.BASE, ObjectiveType.EARN_MONEY, "ganar 2,500 monedas", "Ganar monedas", 2500, 600, 0)
        out += EventDefinition("base_spend_1", EventDifficulty.BASE, ObjectiveType.SPEND_MONEY, "gastar 2,000 monedas", "Gastar monedas", 2000, 600, 0)
        out += EventDefinition("base_rct_1", EventDifficulty.BASE, ObjectiveType.DEFEAT_RCT_NPC, "derrotar a 2 entrenadores NPC", "Entrenadores NPC", 2, 600, 0)
        out += EventDefinition("base_catch_female", EventDifficulty.BASE, ObjectiveType.CATCH_TYPE, "capturar 3 Pokémon hembra", "Pokémon hembra", 3, 600, 5, gender = "female")
        out += EventDefinition("base_catch_male", EventDifficulty.BASE, ObjectiveType.CATCH_TYPE, "capturar 3 Pokémon macho", "Pokémon macho", 3, 600, 5, gender = "male")
    }

    private fun addMediumEvents(out: MutableList<EventDefinition>) {
        // 1..15: GET_ITEM medios (entrega automática con consumo)
        val medItems = listOf(
            Triple("minecraft:diamond", "entregar 20 diamantes", "Diamantes") to 20,
            Triple("minecraft:emerald", "entregar 24 esmeraldas", "Esmeraldas") to 24,
            Triple("minecraft:gold_block", "entregar 4 bloques de oro", "Bloques de oro") to 4,
            Triple("minecraft:iron_block", "entregar 6 bloques de hierro", "Bloques de hierro") to 6,
            Triple("minecraft:ender_pearl", "entregar 12 perlas de Ender", "Perlas de Ender") to 12,
            Triple("minecraft:blaze_rod", "entregar 10 varas de Blaze", "Varas de Blaze") to 10,
            Triple("minecraft:obsidian", "entregar 24 bloques de obsidiana", "Obsidiana") to 24,
            Triple("minecraft:amethyst_shard", "entregar 32 fragmentos de amatista", "Fragmentos de amatista") to 32,
            Triple("minecraft:glowstone_dust", "entregar 48 de polvo de piedra luminosa", "Polvo luminoso") to 48,
            Triple("minecraft:slime_ball", "entregar 16 bolas de slime", "Bolas de slime") to 16,
            Triple("minecraft:honeycomb", "entregar 16 panales", "Panales") to 16,
            Triple("cobblemon:yellow_apricorn", "entregar 24 bonguris amarillos", "Bonguri amarillo") to 24,
            Triple("cobblemon:green_apricorn", "entregar 24 bonguris verdes", "Bonguri verde") to 24,
            Triple("cobblemon:black_apricorn", "entregar 24 bonguris negros", "Bonguri negro") to 24,
            Triple("cobblemon:white_apricorn", "entregar 24 bonguris blancos", "Bonguri blanco") to 24
        )
        medItems.forEachIndexed { idx, (triple, amt) ->
            out += EventDefinition(
                id = "med_item_${idx + 1}",
                difficulty = EventDifficulty.MEDIO,
                objectiveType = ObjectiveType.GET_ITEM,
                actionDescription = triple.second,
                hudLabel = triple.third,
                amount = amt,
                durationSeconds = 600,
                maxWinners = if (idx % 2 == 0) 3 else 5,
                itemId = triple.first
            )
        }

        // 16..25: CRAFT_ITEM medios
        val medCrafts = listOf(
            Triple("cobblemon:ultra_ball", "craftear 20 Ultra Balls", "Ultra Balls") to 20,
            Triple("cobblemon:quick_ball", "craftear 12 Veloz Balls", "Veloz Balls") to 12,
            Triple("cobblemon:dusk_ball", "craftear 12 Ocaso Balls", "Ocaso Balls") to 12,
            Triple("cobblemon:timer_ball", "craftear 12 Turno Balls", "Turno Balls") to 12,
            Triple("cobblemon:luxury_ball", "craftear 12 Lujo Balls", "Lujo Balls") to 12,
            Triple("cobblemon:repeat_ball", "craftear 12 Acopio Balls", "Acopio Balls") to 12,
            Triple("cobblemon:super_potion", "craftear 10 Superpociones", "Superpociones") to 10,
            Triple("cobblemon:hyper_potion", "craftear 6 Hiperpociones", "Hiperpociones") to 6,
            Triple("minecraft:golden_apple", "craftear 4 manzanas doradas", "Manzanas doradas") to 4,
            Triple("minecraft:anvil", "craftear 2 yunques", "Yunques") to 2
        )
        medCrafts.forEachIndexed { idx, (triple, amt) ->
            out += EventDefinition(
                id = "med_craft_${idx + 1}",
                difficulty = EventDifficulty.MEDIO,
                objectiveType = ObjectiveType.CRAFT_ITEM,
                actionDescription = triple.second,
                hudLabel = triple.third,
                amount = amt,
                durationSeconds = 600,
                maxWinners = if (idx % 2 == 0) 3 else 0,
                itemId = triple.first
            )
        }

        // 26..43: CATCH_TYPE medios (8..10 Pokémon o nivel 20+)
        val medTypes = listOf(
            "fire" to "Fuego", "water" to "Agua", "grass" to "Planta", "electric" to "Eléctrico",
            "fighting" to "Lucha", "psychic" to "Psíquico", "dark" to "Siniestro", "ghost" to "Fantasma",
            "dragon" to "Dragón", "steel" to "Acero", "fairy" to "Hada", "ice" to "Hielo",
            "rock" to "Roca", "ground" to "Tierra", "poison" to "Veneno", "flying" to "Volador",
            "bug" to "Bicho", "normal" to "Normal"
        )
        medTypes.forEachIndexed { idx, (typeKey, typeEs) ->
            val withLvl = idx % 3 == 0
            val amt = if (withLvl) 5 else 8
            val desc = if (withLvl) {
                "capturar $amt Pokémon de tipo $typeEs de nivel 20 o superior"
            } else {
                "capturar $amt Pokémon de tipo $typeEs"
            }
            out += EventDefinition(
                id = "med_catch_type_${typeKey}",
                difficulty = EventDifficulty.MEDIO,
                objectiveType = ObjectiveType.CATCH_TYPE,
                actionDescription = desc,
                hudLabel = "Capturas tipo $typeEs",
                amount = amt,
                durationSeconds = 600,
                maxWinners = if (idx % 2 == 0) 5 else 3,
                pokemonType = typeKey,
                minLevel = if (withLvl) 20 else 0
            )
        }

        // 44..55: Género / Especies accesibles
        val medSpecies = listOf(
            "pikachu" to "Pikachu", "eevee" to "Eevee", "gastly" to "Gastly", "magikarp" to "Magikarp",
            "abra" to "Abra", "machop" to "Machop", "geodude" to "Geodude", "growlithe" to "Growlithe",
            "vulpix" to "Vulpix", "ralts" to "Ralts", "riolu" to "Riolu", "aron" to "Aron"
        )
        medSpecies.forEachIndexed { idx, (sp, nameEs) ->
            out += EventDefinition(
                id = "med_species_${sp}",
                difficulty = EventDifficulty.MEDIO,
                objectiveType = ObjectiveType.CATCH_SPECIES,
                actionDescription = "capturar 2 $nameEs",
                hudLabel = "Capturar $nameEs",
                amount = 2,
                durationSeconds = 720,
                maxWinners = if (idx % 2 == 0) 3 else 5,
                pokemonId = "cobblemon:$sp"
            )
        }

        // 56..65: Combate / Género / Economía medios
        out += EventDefinition("med_female_5", EventDifficulty.MEDIO, ObjectiveType.CATCH_TYPE, "capturar 5 Pokémon hembra", "Pokémon hembra", 5, 600, 3, gender = "female")
        out += EventDefinition("med_male_5", EventDifficulty.MEDIO, ObjectiveType.CATCH_TYPE, "capturar 5 Pokémon macho", "Pokémon macho", 5, 600, 3, gender = "male")
        out += EventDefinition("med_genderless_2", EventDifficulty.MEDIO, ObjectiveType.CATCH_TYPE, "capturar 2 Pokémon sin género", "Sin género", 2, 720, 3, gender = "genderless")
        out += EventDefinition("med_defeat_12", EventDifficulty.MEDIO, ObjectiveType.DEFEAT_POKEMON, "derrotar 12 Pokémon salvajes", "Derrotar Pokémon", 12, 600, 5)
        out += EventDefinition("med_defeat_dragon", EventDifficulty.MEDIO, ObjectiveType.DEFEAT_POKEMON, "derrotar 5 Pokémon salvajes de tipo Dragón", "Derrotar Dragón", 5, 720, 3, pokemonType = "dragon")
        out += EventDefinition("med_evolve_3", EventDifficulty.MEDIO, ObjectiveType.EVOLVE_SPECIES, "evolucionar 3 Pokémon", "Evoluciones", 3, 600, 0)
        out += EventDefinition("med_pvp_1", EventDifficulty.MEDIO, ObjectiveType.WIN_PVP_OR_SHOWDOWN, "ganar 1 combate PvP o Showdown", "Victoria PvP/Showdown", 1, 720, 3)
        out += EventDefinition("med_rct_3", EventDifficulty.MEDIO, ObjectiveType.DEFEAT_RCT_NPC, "derrotar a 3 entrenadores NPC", "Entrenadores NPC", 3, 720, 3)
        out += EventDefinition("med_earn_6k", EventDifficulty.MEDIO, ObjectiveType.EARN_MONEY, "ganar 6,000 monedas", "Ganar monedas", 6000, 600, 3)
        out += EventDefinition("med_spend_5k", EventDifficulty.MEDIO, ObjectiveType.SPEND_MONEY, "gastar 5,000 monedas", "Gastar monedas", 5000, 600, 0)
    }

    private fun addHighEvents(out: MutableList<EventDefinition>) {
        // 1..8: GET_ITEM altos (entrega automática con consumo)
        val highItems = listOf(
            Triple("minecraft:diamond_block", "entregar 4 bloques de diamante", "Bloques de diamante") to 4,
            Triple("minecraft:netherite_scrap", "entregar 4 fragmentos de netherita", "Fragmentos de netherita") to 4,
            Triple("minecraft:ancient_debris", "entregar 4 bloques de escombros ancestrales", "Escombros ancestrales") to 4,
            Triple("minecraft:ghast_tear", "entregar 4 lágrimas de Ghast", "Lágrimas de Ghast") to 4,
            Triple("minecraft:prismarine_crystals", "entregar 24 cristales de prismarina", "Cristales de prismarina") to 24,
            Triple("minecraft:shulker_shell", "entregar 2 caparazones de Shulker", "Caparazones de Shulker") to 2,
            Triple("cobblemon:relic_coin", "entregar 32 monedas reliquia", "Monedas reliquia") to 32,
            Triple("cobblemon:ultra_ball", "craftear 40 Ultra Balls", "Ultra Balls") to 40
        )
        highItems.forEachIndexed { idx, (triple, amt) ->
            val objType = if (idx == 7) ObjectiveType.CRAFT_ITEM else ObjectiveType.GET_ITEM
            out += EventDefinition(
                id = "high_item_${idx + 1}",
                difficulty = EventDifficulty.ALTO,
                objectiveType = objType,
                actionDescription = triple.second,
                hudLabel = triple.third,
                amount = amt,
                durationSeconds = 900,
                maxWinners = 3,
                itemId = triple.first
            )
        }

        // 9..13: Nivel alto y tercera etapa evolutiva (sin IVs RNG, tiempos generosos)
        out += EventDefinition("high_lvl40_dragon", EventDifficulty.ALTO, ObjectiveType.CATCH_TYPE, "capturar 2 Pokémon de tipo Dragón de nivel 40 o superior", "Dragón Nv.40+", 2, 900, 3, pokemonType = "dragon", minLevel = 40)
        out += EventDefinition("high_lvl40_steel", EventDifficulty.ALTO, ObjectiveType.CATCH_TYPE, "capturar 2 Pokémon de tipo Acero de nivel 40 o superior", "Acero Nv.40+", 2, 900, 3, pokemonType = "steel", minLevel = 40)
        out += EventDefinition("high_lvl45_any", EventDifficulty.ALTO, ObjectiveType.CATCH_TYPE, "capturar 3 Pokémon de nivel 45 o superior", "Pokémon Nv.45+", 3, 900, 3, minLevel = 45)
        out += EventDefinition("high_stage3_1", EventDifficulty.ALTO, ObjectiveType.CATCH_TYPE, "capturar 1 Pokémon en tercera etapa evolutiva", "3.ª etapa evolutiva", 1, 900, 3, minEvolutionStage = 3)
        out += EventDefinition("high_stage3_2", EventDifficulty.ALTO, ObjectiveType.CATCH_TYPE, "capturar 2 Pokémon en tercera etapa evolutiva", "3.ª etapa evolutiva", 2, 1080, 2, minEvolutionStage = 3)

        // 14..23: Doble tipo altos
        val dualTypes = listOf(
            Triple("water", "ground", "Agua y Tierra"),
            Triple("fire", "flying", "Fuego y Volador"),
            Triple("steel", "psychic", "Acero y Psíquico"),
            Triple("dragon", "ground", "Dragón y Tierra"),
            Triple("ghost", "poison", "Fantasma y Veneno"),
            Triple("rock", "dark", "Roca y Siniestro"),
            Triple("grass", "poison", "Planta y Veneno"),
            Triple("bug", "flying", "Bicho y Volador"),
            Triple("water", "ice", "Agua y Hielo"),
            Triple("ground", "rock", "Tierra y Roca")
        )
        dualTypes.forEachIndexed { idx, (t1, t2, labelEs) ->
            out += EventDefinition(
                id = "high_dual_${idx + 1}",
                difficulty = EventDifficulty.ALTO,
                objectiveType = ObjectiveType.CATCH_TYPE,
                actionDescription = "capturar 2 Pokémon de doble tipo $labelEs",
                hudLabel = "Tipo $labelEs",
                amount = 2,
                durationSeconds = 900,
                maxWinners = 3,
                pokemonType = t1,
                secondaryPokemonType = t2
            )
        }

        // 24..31: Especies raras altas
        val highSpecies = listOf(
            "dratini" to "Dratini", "larvitar" to "Larvitar", "bagon" to "Bagon",
            "beldum" to "Beldum", "gible" to "Gible", "deino" to "Deino",
            "goomy" to "Goomy", "dreepy" to "Dreepy"
        )
        highSpecies.forEach { (sp, nameEs) ->
            out += EventDefinition(
                id = "high_species_${sp}",
                difficulty = EventDifficulty.ALTO,
                objectiveType = ObjectiveType.CATCH_SPECIES,
                actionDescription = "capturar 2 $nameEs",
                hudLabel = "Capturar $nameEs",
                amount = 2,
                durationSeconds = 1080,
                maxWinners = 2,
                pokemonId = "cobblemon:$sp"
            )
        }

        // 32..55: Combates, Evoluciones, Capturas por tipo/género y Economía alta
        out += EventDefinition("high_pvp_2", EventDifficulty.ALTO, ObjectiveType.WIN_PVP, "ganar 2 combates PvP", "Victorias PvP", 2, 1080, 2)
        out += EventDefinition("high_showdown_2", EventDifficulty.ALTO, ObjectiveType.WIN_SHOWDOWN, "ganar 2 combates en Showdown", "Victorias Showdown", 2, 1080, 2)
        out += EventDefinition("high_pvp_or_sd_3", EventDifficulty.ALTO, ObjectiveType.WIN_PVP_OR_SHOWDOWN, "ganar 3 combates PvP o Showdown", "PvP / Showdown", 3, 1080, 3)
        out += EventDefinition("high_rct_5", EventDifficulty.ALTO, ObjectiveType.DEFEAT_RCT_NPC, "derrotar a 5 entrenadores NPC", "Entrenadores NPC", 5, 900, 3)
        out += EventDefinition("high_defeat_20", EventDifficulty.ALTO, ObjectiveType.DEFEAT_POKEMON, "derrotar 20 Pokémon salvajes", "Derrotar Pokémon", 20, 900, 3)
        out += EventDefinition("high_defeat_lvl40", EventDifficulty.ALTO, ObjectiveType.DEFEAT_POKEMON, "derrotar 8 Pokémon salvajes de nivel 40 o superior", "Derrotar Nv.40+", 8, 900, 3, minLevel = 40)
        out += EventDefinition("high_defeat_dragon_8", EventDifficulty.ALTO, ObjectiveType.DEFEAT_POKEMON, "derrotar 8 Pokémon salvajes de tipo Dragón", "Derrotar Dragón", 8, 900, 3, pokemonType = "dragon")
        out += EventDefinition("high_defeat_steel_8", EventDifficulty.ALTO, ObjectiveType.DEFEAT_POKEMON, "derrotar 8 Pokémon salvajes de tipo Acero", "Derrotar Acero", 8, 900, 3, pokemonType = "steel")
        out += EventDefinition("high_evolve_5", EventDifficulty.ALTO, ObjectiveType.EVOLVE_SPECIES, "evolucionar 5 Pokémon", "Evoluciones", 5, 900, 3)
        out += EventDefinition("high_catch_10_psychic", EventDifficulty.ALTO, ObjectiveType.CATCH_TYPE, "capturar 10 Pokémon de tipo Psíquico", "Capturas Psíquico", 10, 900, 3, pokemonType = "psychic")
        out += EventDefinition("high_catch_12_ghost", EventDifficulty.ALTO, ObjectiveType.CATCH_TYPE, "capturar 10 Pokémon de tipo Fantasma", "Capturas Fantasma", 10, 900, 3, pokemonType = "ghost")
        out += EventDefinition("high_catch_12_ice", EventDifficulty.ALTO, ObjectiveType.CATCH_TYPE, "capturar 10 Pokémon de tipo Hielo", "Capturas Hielo", 10, 900, 3, pokemonType = "ice")
        out += EventDefinition("high_catch_10_dark", EventDifficulty.ALTO, ObjectiveType.CATCH_TYPE, "capturar 10 Pokémon de tipo Siniestro", "Capturas Siniestro", 10, 900, 3, pokemonType = "dark")
        out += EventDefinition("high_catch_10_electric", EventDifficulty.ALTO, ObjectiveType.CATCH_TYPE, "capturar 10 Pokémon de tipo Eléctrico", "Capturas Eléctrico", 10, 900, 3, pokemonType = "electric")
        out += EventDefinition("high_catch_10_fire", EventDifficulty.ALTO, ObjectiveType.CATCH_TYPE, "capturar 10 Pokémon de tipo Fuego", "Capturas Fuego", 10, 900, 3, pokemonType = "fire")
        out += EventDefinition("high_catch_10_water", EventDifficulty.ALTO, ObjectiveType.CATCH_TYPE, "capturar 10 Pokémon de tipo Agua", "Capturas Agua", 10, 900, 3, pokemonType = "water")
        out += EventDefinition("high_catch_10_grass", EventDifficulty.ALTO, ObjectiveType.CATCH_TYPE, "capturar 10 Pokémon de tipo Planta", "Capturas Planta", 10, 900, 3, pokemonType = "grass")
        out += EventDefinition("high_catch_10_steel", EventDifficulty.ALTO, ObjectiveType.CATCH_TYPE, "capturar 8 Pokémon de tipo Acero", "Capturas Acero", 8, 900, 3, pokemonType = "steel")
        out += EventDefinition("high_female_dragon", EventDifficulty.ALTO, ObjectiveType.CATCH_TYPE, "capturar 3 Pokémon hembra de tipo Dragón", "Dragón hembra", 3, 900, 3, pokemonType = "dragon", gender = "female")
        out += EventDefinition("high_female_fairy", EventDifficulty.ALTO, ObjectiveType.CATCH_TYPE, "capturar 5 Pokémon hembra de tipo Hada", "Hada hembra", 5, 900, 3, pokemonType = "fairy", gender = "female")
        out += EventDefinition("high_male_fighting", EventDifficulty.ALTO, ObjectiveType.CATCH_TYPE, "capturar 6 Pokémon macho de tipo Lucha", "Lucha macho", 6, 900, 3, pokemonType = "fighting", gender = "male")
        out += EventDefinition("high_genderless_4", EventDifficulty.ALTO, ObjectiveType.CATCH_TYPE, "capturar 4 Pokémon sin género", "Sin género", 4, 900, 3, gender = "genderless")
        out += EventDefinition("high_earn_10k", EventDifficulty.ALTO, ObjectiveType.EARN_MONEY, "ganar 10,000 monedas", "Ganar monedas", 10000, 900, 3)
        out += EventDefinition("high_spend_8k", EventDifficulty.ALTO, ObjectiveType.SPEND_MONEY, "gastar 8,000 monedas", "Gastar monedas", 8000, 900, 3)
    }

    private fun addEliteEvents(out: MutableList<EventDefinition>) {
        // 55 Eventos ÉLITE (sin IVs RNG, sin insignias, sin legendarios/míticos/ultraentes/paradojas, tiempos generosos)
        out += EventDefinition("elite_shiny_any", EventDifficulty.ELITE, ObjectiveType.CATCH_TYPE, "capturar 1 Pokémon shiny", "Pokémon Shiny", 1, 1500, 1, shiny = true)
        out += EventDefinition("elite_shiny_top2", EventDifficulty.ELITE, ObjectiveType.CATCH_TYPE, "capturar 1 Pokémon shiny", "Pokémon Shiny", 1, 1500, 2, shiny = true)
        out += EventDefinition("elite_shiny_all", EventDifficulty.ELITE, ObjectiveType.CATCH_TYPE, "capturar 1 Pokémon shiny", "Pokémon Shiny", 1, 1800, 0, shiny = true)

        out += EventDefinition("elite_larvitar_2", EventDifficulty.ELITE, ObjectiveType.CATCH_SPECIES, "capturar 2 Larvitar", "Capturar Larvitar", 2, 1500, 1, pokemonId = "cobblemon:larvitar")
        out += EventDefinition("elite_gible_rare", EventDifficulty.ELITE, ObjectiveType.CATCH_SPECIES, "capturar 1 Gible de nivel 25 o superior", "Gible Nv.25+", 1, 1500, 1, pokemonId = "cobblemon:gible", minLevel = 25)
        out += EventDefinition("elite_beldum_rare", EventDifficulty.ELITE, ObjectiveType.CATCH_SPECIES, "capturar 1 Beldum", "Capturar Beldum", 1, 1500, 1, pokemonId = "cobblemon:beldum")
        out += EventDefinition("elite_dreepy_rare", EventDifficulty.ELITE, ObjectiveType.CATCH_SPECIES, "capturar 2 Dreepy", "Capturar Dreepy", 2, 1500, 2, pokemonId = "cobblemon:dreepy")
        out += EventDefinition("elite_jangmoo_rare", EventDifficulty.ELITE, ObjectiveType.CATCH_SPECIES, "capturar 2 Jangmo-o", "Capturar Jangmo-o", 2, 1500, 2, pokemonId = "cobblemon:jangmoo")
        out += EventDefinition("elite_frigibax_rare", EventDifficulty.ELITE, ObjectiveType.CATCH_SPECIES, "capturar 2 Frigibax", "Capturar Frigibax", 2, 1500, 2, pokemonId = "cobblemon:frigibax")
        out += EventDefinition("elite_dratini_2", EventDifficulty.ELITE, ObjectiveType.CATCH_SPECIES, "capturar 2 Dratini", "Capturar Dratini", 2, 1500, 2, pokemonId = "cobblemon:dratini")
        out += EventDefinition("elite_bagon_2", EventDifficulty.ELITE, ObjectiveType.CATCH_SPECIES, "capturar 2 Bagon", "Capturar Bagon", 2, 1500, 2, pokemonId = "cobblemon:bagon")
        out += EventDefinition("elite_deino_2", EventDifficulty.ELITE, ObjectiveType.CATCH_SPECIES, "capturar 2 Deino", "Capturar Deino", 2, 1500, 2, pokemonId = "cobblemon:deino")
        out += EventDefinition("elite_goomy_2", EventDifficulty.ELITE, ObjectiveType.CATCH_SPECIES, "capturar 2 Goomy", "Capturar Goomy", 2, 1500, 2, pokemonId = "cobblemon:goomy")
        out += EventDefinition("elite_axew_2", EventDifficulty.ELITE, ObjectiveType.CATCH_SPECIES, "capturar 2 Axew", "Capturar Axew", 2, 1500, 2, pokemonId = "cobblemon:axew")
        out += EventDefinition("elite_eevee_4", EventDifficulty.ELITE, ObjectiveType.CATCH_SPECIES, "capturar 4 Eevee", "Capturar Eevee", 4, 1200, 2, pokemonId = "cobblemon:eevee")
        out += EventDefinition("elite_riolu_3", EventDifficulty.ELITE, ObjectiveType.CATCH_SPECIES, "capturar 3 Riolu", "Capturar Riolu", 3, 1500, 2, pokemonId = "cobblemon:riolu")
        out += EventDefinition("elite_ralts_4", EventDifficulty.ELITE, ObjectiveType.CATCH_SPECIES, "capturar 4 Ralts", "Capturar Ralts", 4, 1200, 2, pokemonId = "cobblemon:ralts")
        out += EventDefinition("elite_charmander_2", EventDifficulty.ELITE, ObjectiveType.CATCH_SPECIES, "capturar 2 Charmander", "Capturar Charmander", 2, 1500, 2, pokemonId = "cobblemon:charmander")
        out += EventDefinition("elite_bulbasaur_2", EventDifficulty.ELITE, ObjectiveType.CATCH_SPECIES, "capturar 2 Bulbasaur", "Capturar Bulbasaur", 2, 1500, 2, pokemonId = "cobblemon:bulbasaur")
        out += EventDefinition("elite_squirtle_2", EventDifficulty.ELITE, ObjectiveType.CATCH_SPECIES, "capturar 2 Squirtle", "Capturar Squirtle", 2, 1500, 2, pokemonId = "cobblemon:squirtle")
        out += EventDefinition("elite_gastly_5", EventDifficulty.ELITE, ObjectiveType.CATCH_SPECIES, "capturar 5 Gastly", "Capturar Gastly", 5, 1200, 2, pokemonId = "cobblemon:gastly")
        out += EventDefinition("elite_scyther_3", EventDifficulty.ELITE, ObjectiveType.CATCH_SPECIES, "capturar 3 Scyther", "Capturar Scyther", 3, 1500, 2, pokemonId = "cobblemon:scyther")
        out += EventDefinition("elite_ditto_2", EventDifficulty.ELITE, ObjectiveType.CATCH_SPECIES, "capturar 2 Ditto", "Capturar Ditto", 2, 1500, 2, pokemonId = "cobblemon:ditto")

        out += EventDefinition("elite_pvp_3", EventDifficulty.ELITE, ObjectiveType.WIN_PVP, "ganar 3 combates PvP", "3 Victorias PvP", 3, 1500, 1)
        out += EventDefinition("elite_showdown_3", EventDifficulty.ELITE, ObjectiveType.WIN_SHOWDOWN, "ganar 3 combates en Showdown", "3 Victorias Showdown", 3, 1500, 1)
        out += EventDefinition("elite_pvp_or_sd_5", EventDifficulty.ELITE, ObjectiveType.WIN_PVP_OR_SHOWDOWN, "ganar 5 combates PvP o Showdown", "5 Victorias PvP/SD", 5, 1500, 2)
        out += EventDefinition("elite_pvp_4", EventDifficulty.ELITE, ObjectiveType.WIN_PVP, "ganar 4 combates PvP", "4 Victorias PvP", 4, 1500, 2)
        out += EventDefinition("elite_showdown_4", EventDifficulty.ELITE, ObjectiveType.WIN_SHOWDOWN, "ganar 4 combates en Showdown", "4 Victorias Showdown", 4, 1500, 2)
        out += EventDefinition("elite_rct_8", EventDifficulty.ELITE, ObjectiveType.DEFEAT_RCT_NPC, "derrotar a 8 entrenadores NPC", "8 Entrenadores NPC", 8, 1200, 2)
        out += EventDefinition("elite_rct_12", EventDifficulty.ELITE, ObjectiveType.DEFEAT_RCT_NPC, "derrotar a 12 entrenadores NPC", "12 Entrenadores NPC", 12, 1500, 2)

        out += EventDefinition("elite_defeat_35", EventDifficulty.ELITE, ObjectiveType.DEFEAT_POKEMON, "derrotar 35 Pokémon salvajes", "35 Derrotas", 35, 1200, 2)
        out += EventDefinition("elite_defeat_50", EventDifficulty.ELITE, ObjectiveType.DEFEAT_POKEMON, "derrotar 50 Pokémon salvajes", "50 Derrotas", 50, 1500, 2)
        out += EventDefinition("elite_defeat_lvl45", EventDifficulty.ELITE, ObjectiveType.DEFEAT_POKEMON, "derrotar 12 Pokémon salvajes de nivel 45 o superior", "Derrotar Nv.45+", 12, 1200, 2, minLevel = 45)
        out += EventDefinition("elite_evolve_10", EventDifficulty.ELITE, ObjectiveType.EVOLVE_SPECIES, "evolucionar 10 Pokémon", "10 Evoluciones", 10, 1500, 2)
        out += EventDefinition("elite_evolve_14", EventDifficulty.ELITE, ObjectiveType.EVOLVE_SPECIES, "evolucionar 14 Pokémon", "14 Evoluciones", 14, 1800, 2)

        out += EventDefinition("elite_stage3_5", EventDifficulty.ELITE, ObjectiveType.CATCH_TYPE, "capturar 4 Pokémon en tercera etapa evolutiva", "3.ª etapa evolutiva", 4, 1500, 2, minEvolutionStage = 3)
        out += EventDefinition("elite_stage3_6", EventDifficulty.ELITE, ObjectiveType.CATCH_TYPE, "capturar 6 Pokémon en tercera etapa evolutiva", "6x 3.ª etapa", 6, 1800, 2, minEvolutionStage = 3)
        out += EventDefinition("elite_lvl50_dragon", EventDifficulty.ELITE, ObjectiveType.CATCH_TYPE, "capturar 3 Pokémon de tipo Dragón de nivel 50 o superior", "Dragón Nv.50+", 3, 1500, 1, pokemonType = "dragon", minLevel = 50)
        out += EventDefinition("elite_lvl50_any", EventDifficulty.ELITE, ObjectiveType.CATCH_TYPE, "capturar 5 Pokémon de nivel 50 o superior", "Pokémon Nv.50+", 5, 1500, 2, minLevel = 50)
        out += EventDefinition("elite_lvl55_any", EventDifficulty.ELITE, ObjectiveType.CATCH_TYPE, "capturar 3 Pokémon de nivel 55 o superior", "Pokémon Nv.55+", 3, 1500, 1, minLevel = 55)
        out += EventDefinition("elite_dual_dragon_flying", EventDifficulty.ELITE, ObjectiveType.CATCH_TYPE, "capturar 3 Pokémon de doble tipo Dragón y Volador", "Dragón y Volador", 3, 1500, 2, pokemonType = "dragon", secondaryPokemonType = "flying")
        out += EventDefinition("elite_dual_steel_fairy", EventDifficulty.ELITE, ObjectiveType.CATCH_TYPE, "capturar 2 Pokémon de doble tipo Acero y Hada", "Acero y Hada", 2, 1500, 2, pokemonType = "steel", secondaryPokemonType = "fairy")
        out += EventDefinition("elite_dual_ghost_fire", EventDifficulty.ELITE, ObjectiveType.CATCH_TYPE, "capturar 2 Pokémon de doble tipo Fantasma y Fuego", "Fantasma y Fuego", 2, 1500, 2, pokemonType = "ghost", secondaryPokemonType = "fire")
        out += EventDefinition("elite_catch_15_dragon", EventDifficulty.ELITE, ObjectiveType.CATCH_TYPE, "capturar 12 Pokémon de tipo Dragón", "Capturas Dragón", 12, 1500, 2, pokemonType = "dragon")
        out += EventDefinition("elite_catch_15_steel", EventDifficulty.ELITE, ObjectiveType.CATCH_TYPE, "capturar 12 Pokémon de tipo Acero", "Capturas Acero", 12, 1500, 2, pokemonType = "steel")

        out += EventDefinition("elite_netherite_ingot", EventDifficulty.ELITE, ObjectiveType.GET_ITEM, "entregar 2 lingotes de netherita", "Lingotes de netherita", 2, 1200, 2, itemId = "minecraft:netherite_ingot")
        out += EventDefinition("elite_diamond_block_10", EventDifficulty.ELITE, ObjectiveType.GET_ITEM, "entregar 10 bloques de diamante", "Bloques de diamante", 10, 1200, 2, itemId = "minecraft:diamond_block")
        out += EventDefinition("elite_emerald_block_8", EventDifficulty.ELITE, ObjectiveType.GET_ITEM, "entregar 8 bloques de esmeralda", "Bloques de esmeralda", 8, 1200, 2, itemId = "minecraft:emerald_block")
        out += EventDefinition("elite_gold_block_12", EventDifficulty.ELITE, ObjectiveType.GET_ITEM, "entregar 12 bloques de oro", "Bloques de oro", 12, 1200, 2, itemId = "minecraft:gold_block")
        out += EventDefinition("elite_relic_coin_sack_2", EventDifficulty.ELITE, ObjectiveType.GET_ITEM, "entregar 2 sacos de monedas reliquia", "Sacos de monedas", 2, 1200, 2, itemId = "cobblemon:relic_coin_sack")
        out += EventDefinition("elite_shulker_shell_4", EventDifficulty.ELITE, ObjectiveType.GET_ITEM, "entregar 4 caparazones de Shulker", "Caparazones de Shulker", 4, 1500, 2, itemId = "minecraft:shulker_shell")
        out += EventDefinition("elite_craft_ultra_60", EventDifficulty.ELITE, ObjectiveType.CRAFT_ITEM, "craftear 60 Ultra Balls", "Ultra Balls", 60, 1200, 2, itemId = "cobblemon:ultra_ball")
        out += EventDefinition("elite_craft_quick_32", EventDifficulty.ELITE, ObjectiveType.CRAFT_ITEM, "craftear 32 Veloz Balls", "Veloz Balls", 32, 1200, 2, itemId = "cobblemon:quick_ball")
        out += EventDefinition("elite_earn_25k", EventDifficulty.ELITE, ObjectiveType.EARN_MONEY, "ganar 25,000 monedas", "Ganar monedas", 25000, 1200, 2)
        out += EventDefinition("elite_spend_20k", EventDifficulty.ELITE, ObjectiveType.SPEND_MONEY, "gastar 20,000 monedas", "Gastar monedas", 20000, 1200, 2)
    }

    // ==================== PRIZE POOLS (200 TOTAL: 50 POR DIFICULTAD, SIN TOKEN PIRATA) ====================

    private fun addBaseRewards(out: MutableList<RewardPoolEntry>) {
        val baseItemPacks = listOf(
            RewardItemSpec("cobblemon:exp_candy_m", "Caramelos Exp. M", 3, 5),
            RewardItemSpec("cobblemon:exp_candy_l", "Caramelos Exp. L", 1, 3),
            RewardItemSpec("cobblemon:ultra_ball", "Ultra Balls", 6, 12),
            RewardItemSpec("cobblemon:great_ball", "Super Balls", 10, 18),
            RewardItemSpec("cobblemon:quick_ball", "Veloz Balls", 4, 8),
            RewardItemSpec("cobblemon:dusk_ball", "Ocaso Balls", 4, 8),
            RewardItemSpec("cobblemon:timer_ball", "Turno Balls", 4, 8),
            RewardItemSpec("cobblemon:luxury_ball", "Lujo Balls", 4, 8),
            RewardItemSpec("cobblemon:full_restore", "Restaura Todo", 3, 6),
            RewardItemSpec("cobblemon:max_potion", "Pociones Máximas", 4, 8),
            RewardItemSpec("cobblemon:max_revive", "Revivir Máximos", 2, 4),
            RewardItemSpec("cobblemon:max_elixir", "Elixires Máximos", 2, 4),
            RewardItemSpec("cobblemon:relic_coin", "Monedas Reliquia", 12, 24),
            RewardItemSpec("cobblemon:relic_coin_pouch", "Bolsas de Monedas Reliquia", 1, 2),
            RewardItemSpec("cobblemon:rare_candy", "Caramelos Raros", 1, 1),
            RewardItemSpec("cobblemon:fire_stone", "Piedras Fuego", 1, 2),
            RewardItemSpec("cobblemon:water_stone", "Piedras Agua", 1, 2),
            RewardItemSpec("cobblemon:thunder_stone", "Piedras Trueno", 1, 2),
            RewardItemSpec("cobblemon:leaf_stone", "Piedras Hoja", 1, 2),
            RewardItemSpec("cobblemon:moon_stone", "Piedras Lunares", 1, 2),
            RewardItemSpec("cobblemon:sun_stone", "Piedras Solares", 1, 2),
            RewardItemSpec("cobblemon:ice_stone", "Piedras Hielo", 1, 2),
            RewardItemSpec("minecraft:diamond", "Diamantes", 4, 8),
            RewardItemSpec("minecraft:emerald", "Esmeraldas", 8, 16),
            RewardItemSpec("minecraft:golden_apple", "Manzanas Doradas", 2, 4)
        )
        for (i in 0 until 50) {
            val itemA = baseItemPacks[i % baseItemPacks.size]
            val itemB = baseItemPacks[(i + 7) % baseItemPacks.size]
            val items = if (i % 3 == 0 && itemA.itemId != itemB.itemId) {
                mutableListOf(itemA.copy(), itemB.copy())
            } else {
                mutableListOf(itemA.copy())
            }
            val minMoney = 1000L + ((i % 5) * 200L)
            val maxMoney = minMoney + 700L
            out += RewardPoolEntry(
                id = "pool_base_${i + 1}",
                difficulty = EventDifficulty.BASE,
                weight = 10,
                minMoney = minMoney,
                maxMoney = maxMoney.coerceAtMost(2500L),
                items = items
            )
        }
    }

    private fun addMediumRewards(out: MutableList<RewardPoolEntry>) {
        val medMain = listOf(
            RewardItemSpec("cobblemon:rare_candy", "Caramelos Raros", 2, 3),
            RewardItemSpec("cobblemon:exp_candy_xl", "Caramelos Exp. XL", 2, 4),
            RewardItemSpec("cobblemon:exp_candy_l", "Caramelos Exp. L", 4, 7),
            RewardItemSpec("cobblemon:protein", "Proteínas", 4, 6),
            RewardItemSpec("cobblemon:calcium", "Calcios", 4, 6),
            RewardItemSpec("cobblemon:carbos", "Carburantes", 4, 6),
            RewardItemSpec("cobblemon:hp_up", "Más PS", 4, 6),
            RewardItemSpec("cobblemon:iron", "Hierros (Vitamina)", 4, 6),
            RewardItemSpec("cobblemon:zinc", "Zincs", 4, 6),
            RewardItemSpec("cobblemon:pp_up", "Más PP", 1, 2),
            RewardItemSpec("cobblemon:relic_coin_pouch", "Bolsas de Monedas Reliquia", 2, 4),
            RewardItemSpec("cobblemon:destiny_knot", "Lazo Destino", 1, 1),
            RewardItemSpec("cobblemon:everstone", "Piedra Eterna", 1, 1),
            RewardItemSpec("cobblemon:dusk_stone", "Piedra Noche", 1, 2),
            RewardItemSpec("cobblemon:shiny_stone", "Piedra Día", 1, 2),
            RewardItemSpec("cobblemon:dawn_stone", "Piedra Alba", 1, 2),
            RewardItemSpec("cobblemon:quick_ball", "Veloz Balls", 10, 16),
            RewardItemSpec("cobblemon:dusk_ball", "Ocaso Balls", 10, 16),
            RewardItemSpec("cobblemon:timer_ball", "Turno Balls", 10, 16),
            RewardItemSpec("cobblemon:luxury_ball", "Lujo Balls", 10, 16),
            RewardItemSpec("cobblemon:ultra_ball", "Ultra Balls", 16, 24),
            RewardItemSpec("cobblemon:full_restore", "Restaura Todo", 6, 10),
            RewardItemSpec("cobblemon:max_revive", "Revivir Máximos", 4, 6),
            RewardItemSpec("minecraft:diamond", "Diamantes", 10, 18),
            RewardItemSpec("mega_showdown:mega_stone", "Megapiedra Vacía", 1, 1)
        )
        for (i in 0 until 50) {
            val primary = medMain[i % medMain.size]
            val secondary = medMain[(i + 5) % medMain.size]
            val items = if (primary.itemId != secondary.itemId && primary.itemId != "mega_showdown:mega_stone") {
                mutableListOf(primary.copy(), secondary.copy())
            } else {
                mutableListOf(primary.copy())
            }
            val minMoney = 2500L + ((i % 6) * 300L)
            val maxMoney = (minMoney + 1000L).coerceAtMost(5000L)
            out += RewardPoolEntry(
                id = "pool_medio_${i + 1}",
                difficulty = EventDifficulty.MEDIO,
                weight = if (primary.itemId == "mega_showdown:mega_stone") 6 else 10,
                minMoney = minMoney,
                maxMoney = maxMoney,
                items = items
            )
        }
    }

    private fun addHighRewards(out: MutableList<RewardPoolEntry>) {
        val highRare = listOf(
            RewardItemSpec("cobblemon:ability_capsule", "Cápsula Habilidad", 1, 1),
            RewardItemSpec("cobblemon:pp_max", "Más PP Máx", 1, 2),
            RewardItemSpec("cobblemon:jolly_mint", "Menta Alegre", 1, 2),
            RewardItemSpec("cobblemon:timid_mint", "Menta Miedosa", 1, 2),
            RewardItemSpec("cobblemon:adamant_mint", "Menta Firme", 1, 2),
            RewardItemSpec("cobblemon:modest_mint", "Menta Modesta", 1, 2),
            RewardItemSpec("cobblemon:bold_mint", "Menta Osada", 1, 2),
            RewardItemSpec("cobblemon:calm_mint", "Menta Serena", 1, 2),
            RewardItemSpec("cobblemon:impish_mint", "Menta Agitada", 1, 2),
            RewardItemSpec("cobblemon:careful_mint", "Menta Cauta", 1, 2),
            RewardItemSpec("cobblemon:leftovers", "Restos", 1, 1),
            RewardItemSpec("cobblemon:life_orb", "Vidasfera", 1, 1),
            RewardItemSpec("cobblemon:focus_sash", "Banda Focus", 1, 1),
            RewardItemSpec("cobblemon:choice_band", "Cinta Elección", 1, 1),
            RewardItemSpec("cobblemon:choice_specs", "Gafas Elección", 1, 1),
            RewardItemSpec("cobblemon:choice_scarf", "Pañuelo Elección", 1, 1),
            RewardItemSpec("cobblemon:assault_vest", "Chaleco Asalto", 1, 1),
            RewardItemSpec("cobblemon:eviolite", "Mineral Evolutivo", 1, 1),
            RewardItemSpec("cobblemon:rocky_helmet", "Casco Dentado", 1, 1),
            RewardItemSpec("cobblemon:heavy_duty_boots", "Botas Gruesas", 1, 1),
            RewardItemSpec("cobblemon:relic_coin_sack", "Sacos de Monedas Reliquia", 1, 2),
            RewardItemSpec("cobblemon:rare_candy", "Caramelos Raros", 3, 5),
            RewardItemSpec("cobblemon:exp_candy_xl", "Caramelos Exp. XL", 4, 6),
            RewardItemSpec("mega_showdown:mega_stone", "Megapiedra Vacía", 1, 2),
            RewardItemSpec("minecraft:netherite_ingot", "Lingotes de Netherita", 1, 2)
        )
        val highBonus = listOf(
            RewardItemSpec("cobblemon:exp_candy_xl", "Caramelos Exp. XL", 2, 3),
            RewardItemSpec("cobblemon:rare_candy", "Caramelos Raros", 1, 2),
            RewardItemSpec("cobblemon:pp_up", "Más PP", 1, 2),
            RewardItemSpec("cobblemon:ultra_ball", "Ultra Balls", 12, 20),
            RewardItemSpec("cobblemon:relic_coin_pouch", "Bolsas de Monedas Reliquia", 2, 3)
        )
        for (i in 0 until 50) {
            val mainItem = highRare[i % highRare.size]
            val bonusItem = highBonus[i % highBonus.size]
            val items = if (mainItem.itemId != bonusItem.itemId) {
                mutableListOf(mainItem.copy(), bonusItem.copy())
            } else {
                mutableListOf(mainItem.copy())
            }
            val minMoney = 7500L + ((i % 6) * 675L)
            val maxMoney = (minMoney + 1875L).coerceAtMost(12750L)
            out += RewardPoolEntry(
                id = "pool_alto_${i + 1}",
                difficulty = EventDifficulty.ALTO,
                weight = 10,
                minMoney = minMoney,
                maxMoney = maxMoney,
                items = items
            )
        }
    }

    private fun addEliteRewards(out: MutableList<RewardPoolEntry>) {
        // 50 pools ÉLITE con Megapiedras mainstream (mega_showdown), Parche Habilidad, Master Ball, packs competitivos
        val megastones = listOf(
            "mega_showdown:charizardite_x" to "Charizardita X",
            "mega_showdown:charizardite_y" to "Charizardita Y",
            "mega_showdown:lucarionite" to "Lucarita",
            "mega_showdown:gengarite" to "Gengarita",
            "mega_showdown:gardevoirite" to "Gardevoirita",
            "mega_showdown:metagrossite" to "Metagrossita",
            "mega_showdown:salamencite" to "Salamencita",
            "mega_showdown:garchompite" to "Garchompita",
            "mega_showdown:tyranitarite" to "Tyranitarita",
            "mega_showdown:scizorite" to "Scizorita",
            "mega_showdown:blazikenite" to "Blazikenita",
            "mega_showdown:swampertite" to "Swampertita",
            "mega_showdown:sceptilite" to "Sceptilita",
            "mega_showdown:gyaradosite" to "Gyaradosita",
            "mega_showdown:alakazite" to "Alakazita",
            "mega_showdown:galladite" to "Galladita",
            "mega_showdown:greninjite" to "Greninjita",
            "mega_showdown:dragoninite" to "Dragonita",
            "mega_showdown:absolite" to "Absolita",
            "mega_showdown:venusaurite" to "Venusaurita",
            "mega_showdown:blastoisinite" to "Blastoisita",
            "mega_showdown:kangaskhanite" to "Kangaskhanita",
            "mega_showdown:mawile" to "Mawilita" // overridden below safely
        ).map { (id, name) ->
            if (id == "mega_showdown:mawile") "mega_showdown:mawilite" to "Mawilita" else id to name
        }

        val eliteCore = listOf(
            RewardItemSpec("cobblemon:ability_patch", "Parche Habilidad", 1, 1),
            RewardItemSpec("cobblemon:master_ball", "Master Ball", 1, 1),
            RewardItemSpec("cobblemon:ability_capsule", "Cápsulas Habilidad", 1, 2),
            RewardItemSpec("cobblemon:relic_coin_sack", "Sacos de Monedas Reliquia", 2, 3),
            RewardItemSpec("cobblemon:pp_max", "Más PP Máx", 2, 3),
            RewardItemSpec("cobblemon:rare_candy", "Caramelos Raros", 5, 8),
            RewardItemSpec("cobblemon:exp_candy_xl", "Caramelos Exp. XL", 6, 10)
        )

        val eliteSupport = listOf(
            RewardItemSpec("cobblemon:exp_candy_xl", "Caramelos Exp. XL", 3, 5),
            RewardItemSpec("cobblemon:rare_candy", "Caramelos Raros", 2, 3),
            RewardItemSpec("cobblemon:pp_max", "Más PP Máx", 1, 2),
            RewardItemSpec("cobblemon:jolly_mint", "Menta Alegre", 1, 1),
            RewardItemSpec("cobblemon:timid_mint", "Menta Miedosa", 1, 1),
            RewardItemSpec("cobblemon:adamant_mint", "Menta Firme", 1, 1),
            RewardItemSpec("cobblemon:modest_mint", "Menta Modesta", 1, 1)
        )

        for (i in 0 until 50) {
            val items = mutableListOf<RewardItemSpec>()
            if (i < 23) {
                val (megaId, megaName) = megastones[i]
                items += RewardItemSpec(megaId, megaName, 1, 1)
                items += eliteSupport[i % eliteSupport.size].copy()
            } else {
                val core = eliteCore[(i - 23) % eliteCore.size]
                val sup = eliteSupport[i % eliteSupport.size]
                items += core.copy()
                if (core.itemId != sup.itemId) {
                    items += sup.copy()
                }
            }
            val minMoney = 13500L + ((i % 7) * 1050L)
            val maxMoney = (minMoney + 2700L).coerceAtMost(22500L)
            out += RewardPoolEntry(
                id = "pool_elite_${i + 1}",
                difficulty = EventDifficulty.ELITE,
                weight = if (i < 23) 12 else 10,
                minMoney = minMoney,
                maxMoney = maxMoney,
                items = items
            )
        }
    }
}
