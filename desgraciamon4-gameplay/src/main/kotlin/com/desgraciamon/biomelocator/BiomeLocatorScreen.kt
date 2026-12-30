package com.desgraciamon.biomelocator

import com.cobblemon.mod.common.api.pokemon.PokemonProperties
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies
import com.cobblemon.mod.common.client.gui.ProfileTransformType
import com.cobblemon.mod.common.client.gui.drawProfilePokemon
import com.cobblemon.mod.common.client.render.models.blockbench.FloatingState
import com.cobblemon.mod.common.entity.PoseType
import com.cobblemon.mod.common.item.PokemonItem
import com.cobblemon.mod.common.pokemon.RenderablePokemon
import com.mojang.blaze3d.systems.RenderSystem
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.locale.Language
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.ItemStack
import org.joml.Quaternionf
import java.text.Collator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class BiomeLocatorScreen(private val previousScreen: Screen? = null) : Screen(Component.literal("Codex de Hábitats & Expediciones")) {
    companion object {
        const val BASE_W = 590
        const val BASE_H = 340
        private val SPANISH_COLLATOR: Collator = Collator.getInstance(Locale("es", "ES")).apply {
            strength = Collator.PRIMARY
        }
    }

    private var uiScale: Float = 1.0f
    private var renderX: Float = 0f
    private var renderY: Float = 0f

    private fun enableScaledScissor(graphics: GuiGraphics, x1: Int, y1: Int, x2: Int, y2: Int) {
        val sx1 = (renderX + x1 * uiScale).toInt()
        val sy1 = (renderY + y1 * uiScale).toInt()
        val sx2 = (renderX + x2 * uiScale).toInt()
        val sy2 = (renderY + y2 * uiScale).toInt()
        graphics.enableScissor(sx1, sy1, sx2, sy2)
    }

    private data class CachedSpawnModel(
        val renderable: RenderablePokemon,
        val state: FloatingState
    )

    private val openedAtNanos = System.nanoTime()
    private val spawnItemCache = HashMap<String, ItemStack>()
    private val spawnModelCache = HashMap<String, CachedSpawnModel?>()
    private val displayBiomeNameCache = HashMap<String, String>()
    private val historyDateFormat = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())

    private var cachedBiomesKey: String = ""
    private var cachedFilteredBiomes: List<BiomeLocatorPackets.BiomeEntryData> = emptyList()
    private var cachedSpawnsKey: String = ""
    private var cachedFilteredSpawns: List<CobblemonSpawnIntegration.BiomePokemonSpawnEntry> = emptyList()

    private var selectedDimension: String = "overworld"
    private var selectedCategory: String = "ALL"
    private var selectedRarityFilter: String = "ALL"
    private var onlyRegisteredFilter: Boolean = false
    private var showHistoryView: Boolean = false
    private var searchQuery: String = ""
    private var pendingPokemonSearchQuery: String = ""
    private var pendingPokemonSearchAtMs: Long = 0L
    private var lastRequestedPokemonQuery: String = ""
    private var searchBox: EditBox? = null

    private fun resolveDisplayBiomeName(id: String, fallbackName: String = ""): String {
        return displayBiomeNameCache.computeIfAbsent(id) {
            val res = ResourceLocation.tryParse(id.trim())
            if (res != null) {
                val lang = Language.getInstance()
                val dotKey = "biome.${res.namespace}.${res.path.replace('/', '.')}"
                if (lang.has(dotKey)) {
                    val translated = lang.getOrDefault(dotKey)
                    if (translated.isNotBlank() && translated != dotKey && !translated.contains('/')) {
                        return@computeIfAbsent translated
                    }
                }
                val slashKey = "biome.${res.namespace}.${res.path}"
                if (lang.has(slashKey)) {
                    val translated = lang.getOrDefault(slashKey)
                    if (translated.isNotBlank() && translated != slashKey) {
                        return@computeIfAbsent translated.substringAfterLast('/')
                    }
                }
            }
            BiomeLocatorServer.translateBiomeName(id, fallbackName)
        }
    }

    private fun getLeftListY(top: Int = 0): Int = if (searchQuery.isNotBlank()) top + 99 else top + 80
    private fun getLeftListH(top: Int = 0): Int = (top + BASE_H - 12) - getLeftListY(top)

    // Selected Biome for Inspector Panel
    private var selectedBiome: BiomeLocatorPackets.BiomeEntryData? = null

    // Scrolling states
    private var leftScrollOffset: Double = 0.0
    private var leftMaxScroll: Double = 0.0
    private var isDraggingLeftScroll: Boolean = false

    private var rightScrollOffset: Double = 0.0
    private var rightMaxScroll: Double = 0.0
    private var isDraggingRightScroll: Boolean = false

    private val ICON_OVERWORLD = ResourceLocation.fromNamespaceAndPath("desgraciamon4_biome_locator", "textures/gui/icon_overworld.png")
    private val ICON_NETHER = ResourceLocation.fromNamespaceAndPath("desgraciamon4_biome_locator", "textures/gui/icon_nether.png")
    private val ICON_END = ResourceLocation.fromNamespaceAndPath("desgraciamon4_biome_locator", "textures/gui/icon_end.png")
    private val ICON_LOCK = ResourceLocation.fromNamespaceAndPath("desgraciamon4_biome_locator", "textures/gui/icon_lock.png")
    private val ICON_SEARCH = ResourceLocation.fromNamespaceAndPath("desgraciamon4_biome_locator", "textures/gui/icon_search.png")

    override fun init() {
        super.init()
        val margin = 10f
        val maxW = width - margin * 2f
        val maxH = height - margin * 2f
        uiScale = minOf(1.0f, maxW / BASE_W.toFloat(), maxH / BASE_H.toFloat())
        renderX = (width - BASE_W * uiScale) / 2f
        renderY = (height - BASE_H * uiScale) / 2f

        val left = 0
        val top = 0

        // Search edit box on top of left column (clean bounds, no overlap)
        val searchX = left + 14
        val searchY = top + 42
        val searchW = 214
        val searchH = 16

        val currentText = searchBox?.value ?: ""
        searchBox = EditBox(font, searchX + 16, searchY + 2, searchW - 20, searchH - 4, Component.literal("Buscar")).apply {
            setMaxLength(36)
            setBordered(false)
            setTextColor(0xFFF3E9D2.toInt())
            setValue(currentText)
            setResponder {
                val normalized = it.trim().lowercase()
                if (normalized == searchQuery) return@setResponder
                searchQuery = normalized
                leftScrollOffset = 0.0
                if (searchQuery.length >= 2) {
                    pendingPokemonSearchQuery = searchQuery
                    pendingPokemonSearchAtMs = System.currentTimeMillis() + 250L
                } else {
                    pendingPokemonSearchQuery = ""
                    lastRequestedPokemonQuery = ""
                    BiomeLocatorClientState.matchedPokemonQuery = ""
                    BiomeLocatorClientState.matchedPokemonName = ""
                    BiomeLocatorClientState.matchedPokemonBiomeIds = emptySet()
                }
                recalculateLeftScroll()
                autoSelectOnSearch()
            }
        }
        addWidget(searchBox!!)

        // Auto-select first available biome if none selected
        if (selectedBiome == null) {
            val biomes = getFilteredBiomes()
            if (biomes.isNotEmpty()) {
                selectBiome(biomes.first())
            }
        }

        recalculateLeftScroll()
        recalculateRightScroll()
    }

    override fun tick() {
        super.tick()
        val pending = pendingPokemonSearchQuery
        if (pending.length >= 2 && System.currentTimeMillis() >= pendingPokemonSearchAtMs) {
            pendingPokemonSearchQuery = ""
            if (pending != lastRequestedPokemonQuery) {
                lastRequestedPokemonQuery = pending
                BiomeLocatorClientState.requestPokemonSearch(pending)
            }
        }
    }

    fun onSyncUpdated() {
        cachedBiomesKey = ""
        recalculateLeftScroll()
        recalculateRightScroll()
    }

    fun onSpawnsReceived(biomeId: String) {
        cachedBiomesKey = ""
        cachedSpawnsKey = ""
        if (selectedBiome?.id == biomeId) {
            recalculateRightScroll()
        }
    }

    fun onPokemonSearchResults(query: String, pokemonName: String, biomeIds: Set<String>) {
        cachedBiomesKey = ""
        if (searchQuery == query.trim().lowercase()) {
            recalculateLeftScroll()
            autoSelectOnSearch()
        }
    }

    private fun selectBiome(biome: BiomeLocatorPackets.BiomeEntryData) {
        showHistoryView = false
        selectedBiome = biome
        rightScrollOffset = 0.0
        cachedSpawnsKey = ""
        if (!BiomeLocatorClientState.biomeSpawnsCache.containsKey(biome.id)) {
            BiomeLocatorClientState.requestSpawns(biome.id)
        }
        recalculateRightScroll()
    }

    private fun autoSelectOnSearch() {
        val biomes = getFilteredBiomes()
        if (biomes.isNotEmpty() && (selectedBiome == null || !biomes.any { it.id == selectedBiome!!.id })) {
            selectBiome(biomes.first())
        }
    }

    private fun recalculateLeftScroll() {
        val filtered = getFilteredBiomes()
        val itemHeight = 38
        val visibleHeight = getLeftListH()
        leftMaxScroll = maxOf(0.0, (filtered.size * itemHeight + 6 - visibleHeight).toDouble())
        leftScrollOffset = leftScrollOffset.coerceIn(0.0, leftMaxScroll)
    }

    private fun recalculateRightScroll() {
        val visibleHeight = 222
        if (showHistoryView) {
            val totalRows = BiomeLocatorClientState.coordinateHistory.size
            val rowH = 38
            rightMaxScroll = maxOf(0.0, (totalRows * rowH - visibleHeight).toDouble())
            rightScrollOffset = rightScrollOffset.coerceIn(0.0, rightMaxScroll)
            return
        }
        val spawns = getFilteredSpawns()
        val totalRows = (spawns.size + 1) / 2
        val cardH = 50
        val cardGap = 5
        rightMaxScroll = maxOf(0.0, (totalRows * (cardH + cardGap) - visibleHeight).toDouble())
        rightScrollOffset = rightScrollOffset.coerceIn(0.0, rightMaxScroll)
    }

    private fun getFilteredBiomes(): List<BiomeLocatorPackets.BiomeEntryData> {
        val hasPokemonMatch = BiomeLocatorClientState.matchedPokemonQuery == searchQuery && BiomeLocatorClientState.matchedPokemonBiomeIds.isNotEmpty()
        val key = "${BiomeLocatorClientState.allBiomes.size}|${BiomeLocatorClientState.unlockedBiomes.size}|$selectedDimension|$selectedCategory|$onlyRegisteredFilter|$searchQuery|$hasPokemonMatch|${BiomeLocatorClientState.matchedPokemonBiomeIds.size}|${BiomeLocatorClientState.biomeSpawnsCache.size}"
        if (key == cachedBiomesKey) return cachedFilteredBiomes

        val result = BiomeLocatorClientState.allBiomes.filter { b ->
            if (b.dimension.lowercase() != selectedDimension.lowercase()) return@filter false
            if (onlyRegisteredFilter && !BiomeLocatorClientState.isBiomeUnlocked(b.id)) return@filter false
            if (selectedCategory != "ALL") {
                if (!b.category.contains(selectedCategory, ignoreCase = true)) return@filter false
            }
            if (searchQuery.isNotBlank()) {
                val spanishName = resolveDisplayBiomeName(b.id, b.name).lowercase()
                val englishWords = b.id.substringAfter(':').substringAfterLast('/').replace('_', ' ').lowercase()
                val matchBiome = spanishName.contains(searchQuery) ||
                    b.name.lowercase().contains(searchQuery) ||
                    b.id.lowercase().contains(searchQuery) ||
                    englishWords.contains(searchQuery) ||
                    b.category.lowercase().contains(searchQuery)
                val cachedSpawns = BiomeLocatorClientState.biomeSpawnsCache[b.id]
                val matchLocalSpawn = cachedSpawns != null && cachedSpawns.any {
                    it.displayName.lowercase().contains(searchQuery) || it.speciesId.lowercase().contains(searchQuery)
                }
                val matchRemotePokemon = hasPokemonMatch && BiomeLocatorClientState.matchedPokemonBiomeIds.contains(b.id)
                if (!matchBiome && !matchLocalSpawn && !matchRemotePokemon) return@filter false
            }
            true
        }.sortedWith { a, b ->
            SPANISH_COLLATOR.compare(resolveDisplayBiomeName(a.id, a.name), resolveDisplayBiomeName(b.id, b.name))
        }
        cachedBiomesKey = key
        cachedFilteredBiomes = result
        return result
    }

    private fun getFilteredSpawns(): List<CobblemonSpawnIntegration.BiomePokemonSpawnEntry> {
        val biome = selectedBiome ?: return emptyList()
        val allSpawns = BiomeLocatorClientState.biomeSpawnsCache[biome.id] ?: return emptyList()
        val q = searchQuery
        val key = "${biome.id}|${allSpawns.size}|$q"
        if (key == cachedSpawnsKey) return cachedFilteredSpawns

        val deduplicated = allSpawns.distinctBy {
            "${it.speciesId.lowercase()}#${it.aspects.map { a -> a.lowercase() }.sorted().joinToString(",")}"
        }

        val result = deduplicated.sortedWith(Comparator { a, b ->
            if (q.isNotBlank()) {
                val hitA = a.displayName.lowercase().contains(q) || a.speciesId.lowercase().contains(q)
                val hitB = b.displayName.lowercase().contains(q) || b.speciesId.lowercase().contains(q)
                if (hitA != hitB) return@Comparator if (hitA) -1 else 1
            }
            SPANISH_COLLATOR.compare(a.displayName, b.displayName)
        })
        cachedSpawnsKey = key
        cachedFilteredSpawns = result
        return result
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, scrollX: Double, scrollY: Double): Boolean {
        val localX = (mouseX - renderX) / uiScale
        val localY = (mouseY - renderY) / uiScale
        return handleMouseScrolled(localX, localY, scrollX, scrollY)
    }

    override fun mouseReleased(mouseX: Double, mouseY: Double, button: Int): Boolean {
        isDraggingLeftScroll = false
        isDraggingRightScroll = false
        val localX = (mouseX - renderX) / uiScale
        val localY = (mouseY - renderY) / uiScale
        return super.mouseReleased(localX, localY, button)
    }

    override fun mouseDragged(mouseX: Double, mouseY: Double, button: Int, dragX: Double, dragY: Double): Boolean {
        val localX = (mouseX - renderX) / uiScale
        val localY = (mouseY - renderY) / uiScale
        val dragDeltaY = dragY / uiScale

        if (isDraggingLeftScroll && leftMaxScroll > 0) {
            val top = 0
            val listY = getLeftListY(top)
            val listH = getLeftListH(top)
            val leftBarH = listH - 6
            val thumbH = maxOf(16, (leftBarH * (listH / (leftMaxScroll + listH))).toInt())
            val usableH = leftBarH - thumbH
            if (usableH > 0) {
                leftScrollOffset = (leftScrollOffset + (dragDeltaY / usableH * leftMaxScroll)).coerceIn(0.0, leftMaxScroll)
            }
            return true
        }

        if (isDraggingRightScroll && rightMaxScroll > 0) {
            val top = 0
            val rightY = top + 68
            val rightH = BASE_H.toInt() - 78
            val spawnsListY = rightY + 36
            val spawnsListH = rightH - 40
            val rightBarH = spawnsListH
            val thumbH = maxOf(16, (rightBarH * (spawnsListH / (rightMaxScroll + spawnsListH))).toInt())
            val usableH = rightBarH - thumbH
            if (usableH > 0) {
                rightScrollOffset = (rightScrollOffset + (dragDeltaY / usableH * rightMaxScroll)).coerceIn(0.0, rightMaxScroll)
            }
            return true
        }

        return super.mouseDragged(localX, localY, button, dragX / uiScale, dragY / uiScale)
    }

    private fun handleMouseScrolled(mouseX: Double, mouseY: Double, scrollX: Double, scrollY: Double): Boolean {
        val panelHeight = BASE_H
        val left = 0
        val top = 0

        val leftColW = 214
        val listY = getLeftListY(top)

        if (mouseX >= left + 14 && mouseX <= left + 14 + leftColW && mouseY >= listY && mouseY <= top + panelHeight - 12) {
            if (leftMaxScroll > 0) {
                leftScrollOffset = (leftScrollOffset - scrollY * 26.0).coerceIn(0.0, leftMaxScroll)
                return true
            }
        } else {
            if (rightMaxScroll > 0) {
                rightScrollOffset = (rightScrollOffset - scrollY * 28.0).coerceIn(0.0, rightMaxScroll)
                return true
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY)
    }

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        val localX = (mouseX - renderX) / uiScale
        val localY = (mouseY - renderY) / uiScale
        return handleMouseClicked(localX, localY, button)
    }

    override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
        if (searchBox?.isFocused == true) {
            if (keyCode == 256) {
                searchBox?.isFocused = false
                this.focused = null
                return true
            }
            if (searchBox!!.keyPressed(keyCode, scanCode, modifiers)) {
                return true
            }
            if (minecraft?.options?.keyInventory?.matches(keyCode, scanCode) == true ||
                BiomeLocatorClient.KEY_OPEN.matches(keyCode, scanCode)
            ) {
                return true
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers)
    }

    override fun charTyped(codePoint: Char, modifiers: Int): Boolean {
        if (searchBox?.isFocused == true && searchBox!!.charTyped(codePoint, modifiers)) {
            return true
        }
        return super.charTyped(codePoint, modifiers)
    }

    private fun handleMouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        val panelWidth = BASE_W
        val panelHeight = BASE_H
        val left = 0
        val top = 0

        // Scrollbar Click Detection
        run {
            val sbListY = getLeftListY(top)
            val sbListH = getLeftListH(top)
            val leftBarX = left + 14 + 214 - 7
            val leftBarY = sbListY + 3
            val leftBarH = sbListH - 6
            if (leftMaxScroll > 0 && mouseX >= leftBarX - 6 && mouseX <= leftBarX + 16 && mouseY >= leftBarY && mouseY <= leftBarY + leftBarH) {
                isDraggingLeftScroll = true
                val thumbH = maxOf(16, (leftBarH * (sbListH / (leftMaxScroll + sbListH))).toInt())
                val usableH = leftBarH - thumbH
                if (usableH > 0) {
                    leftScrollOffset = ((mouseY - leftBarY - thumbH / 2.0) / usableH * leftMaxScroll).coerceIn(0.0, leftMaxScroll)
                }
                return true
            }

            val sbRightX = left + 242
            val sbRightW = panelWidth.toInt() - sbRightX - 14
            val sbRightY = top + 68
            val sbRightH = panelHeight.toInt() - 78
            val spawnsListY = sbRightY + 36
            val spawnsListH = sbRightH - 40
            val rightBarX = sbRightX + sbRightW - 7
            val rightBarY = spawnsListY
            val rightBarH = spawnsListH
            if (rightMaxScroll > 0 && mouseX >= rightBarX - 6 && mouseX <= rightBarX + 16 && mouseY >= rightBarY && mouseY <= rightBarY + rightBarH) {
                isDraggingRightScroll = true
                val thumbH = maxOf(16, (rightBarH * (spawnsListH / (rightMaxScroll + spawnsListH))).toInt())
                val usableH = rightBarH - thumbH
                if (usableH > 0) {
                    rightScrollOffset = ((mouseY - rightBarY - thumbH / 2.0) / usableH * rightMaxScroll).coerceIn(0.0, rightMaxScroll)
                }
                return true
            }
        }

        // 0. Search Bar Click Handling
        if (mouseX >= left + 12 && mouseX <= left + 230 && mouseY >= top + 38 && mouseY <= top + 60) {
            searchBox?.isFocused = true
            this.focused = searchBox
            if (button == 1) {
                searchBox?.value = ""
            } else {
                searchBox?.mouseClicked(mouseX, mouseY, button)
            }
            return true
        } else {
            searchBox?.isFocused = false
            if (this.focused == searchBox) {
                this.focused = null
            }
        }

        // 1. Dimension Tabs
        val tabW = 86
        val tabH = 19
        val tabY = top + 8
        val dims = listOf("overworld" to "Overworld", "nether" to "Nether", "end" to "The End")

        for (i in dims.indices) {
            val (dimKey, _) = dims[i]
            val tx = left + 14 + i * (tabW + 6)
            if (mouseX >= tx && mouseX <= tx + tabW && mouseY >= tabY && mouseY <= tabY + tabH) {
                if (BiomeLocatorClientState.isDimensionUnlocked(dimKey)) {
                    selectedDimension = dimKey
                    leftScrollOffset = 0.0
                    selectedBiome = null
                    recalculateLeftScroll()
                    autoSelectOnSearch()
                    return true
                }
            }
        }

        // 2. Stop Tracking Button in Header
        if (BiomeLocatorClientState.activeTrackedBiome != null) {
            val stopX = left + panelWidth - 84
            val stopY = top + 9
            if (mouseX >= stopX && mouseX <= stopX + 72 && mouseY >= stopY && mouseY <= stopY + 17) {
                BiomeLocatorClientState.requestStop()
                return true
            }
        }

        // 3. Category Pills (Right side of header)
        val catY = top + 42
        val catStartX = left + 236
        val categories = listOf("ALL" to "Todos", "Bosque" to "Bosques", "Árido" to "Áridos", "Acuático" to "Acuáticos", "Montaña" to "Montañas", "Gélido" to "Gélidos")
        var currentPillX = catStartX

        for ((catKey, catLabel) in categories) {
            val pw = font.width(catLabel) + 10
            if (mouseX >= currentPillX && mouseX <= currentPillX + pw && mouseY >= catY && mouseY <= catY + 16) {
                selectedCategory = catKey
                leftScrollOffset = 0.0
                recalculateLeftScroll()
                autoSelectOnSearch()
                return true
            }
            currentPillX += pw + 4
        }

        // 3b. "Registrados" + "Historial" Toggle Row (Left Column, below search bar)
        val regFilterX = left + 14
        val regFilterY = top + 61
        val regFilterW = 132
        val regFilterH = 16
        if (mouseX >= regFilterX && mouseX <= regFilterX + regFilterW && mouseY >= regFilterY && mouseY <= regFilterY + regFilterH) {
            onlyRegisteredFilter = !onlyRegisteredFilter
            leftScrollOffset = 0.0
            recalculateLeftScroll()
            autoSelectOnSearch()
            return true
        }
        val histBtnX = regFilterX + regFilterW + 4
        val histBtnW = 78
        if (mouseX >= histBtnX && mouseX <= histBtnX + histBtnW && mouseY >= regFilterY && mouseY <= regFilterY + regFilterH) {
            showHistoryView = !showHistoryView
            rightScrollOffset = 0.0
            recalculateRightScroll()
            return true
        }

        // 4. Biome Cards in Left Column
        val listX = left + 14
        val listW = 214
        val listY = getLeftListY(top)
        val listH = getLeftListH(top)

        if (mouseX >= listX && mouseX <= listX + listW && mouseY >= listY && mouseY <= listY + listH) {
            val filtered = getFilteredBiomes()
            val cardH = 34
            val cardGap = 4

            for (i in filtered.indices) {
                val cy = listY + 3 + i * (cardH + cardGap) - leftScrollOffset.toInt()
                if (cy + cardH < listY || cy > listY + listH) continue

                if (mouseY >= cy && mouseY <= cy + cardH) {
                    selectBiome(filtered[i])
                    return true
                }
            }
        }

        // 5. Right Inspector Actions (History list or Biome Actions)
        val rightX = left + 242
        val rightY = top + 68
        val rightW = panelWidth - 256
        val rightH = panelHeight - 78

        if (showHistoryView) {
            val histListY = rightY + 36
            val histListH = rightH - 40
            if (mouseX >= rightX + 2 && mouseX <= rightX + rightW - 2 && mouseY >= histListY && mouseY <= histListY + histListH) {
                val history = BiomeLocatorClientState.coordinateHistory
                val rowH = 38
                for (i in history.indices) {
                    val cy = histListY + 4 + i * rowH - rightScrollOffset.toInt()
                    if (cy + 34 < histListY || cy > histListY + histListH) continue
                    val btnW = 58
                    val btnX = rightX + rightW - btnW - 14
                    val btnY = cy + 8
                    if (mouseX >= btnX && mouseX <= btnX + btnW && mouseY >= btnY && mouseY <= btnY + 18) {
                        BiomeLocatorClientState.requestTrackCoords(history[i])
                        return true
                    }
                }
            }
            return super.mouseClicked(mouseX, mouseY, button)
        }

        selectedBiome?.let { b ->
            val isUnlocked = BiomeLocatorClientState.isBiomeUnlocked(b.id)
            val isTracked = BiomeLocatorClientState.isBiomeTracked(b.id)
            val actionBtnH = 18
            val actionBtnY = rightY + 8

            if (isUnlocked) {
                val primaryW = 64
                val primaryX = rightX + rightW - primaryW - 8
                val anotherW = 86
                val anotherX = primaryX - anotherW - 4

                // Free "Rastrear otro" button
                if (mouseX >= anotherX && mouseX <= anotherX + anotherW && mouseY >= actionBtnY && mouseY <= actionBtnY + actionBtnH) {
                    BiomeLocatorClientState.requestTrackAnother(b.id)
                    return true
                }

                // Primary Track / Stop button
                if (mouseX >= primaryX && mouseX <= primaryX + primaryW && mouseY >= actionBtnY && mouseY <= actionBtnY + actionBtnH) {
                    if (isTracked) {
                        BiomeLocatorClientState.requestStop()
                    } else {
                        BiomeLocatorClientState.requestTrack(b.id)
                    }
                    return true
                }
            } else {
                val actionBtnW = 138
                val actionBtnX = rightX + rightW - actionBtnW - 8
                if (mouseX >= actionBtnX && mouseX <= actionBtnX + actionBtnW && mouseY >= actionBtnY && mouseY <= actionBtnY + actionBtnH) {
                    if (BiomeLocatorClientState.tokens > 0) {
                        BiomeLocatorClientState.requestUnlock(b.id)
                    }
                    return true
                }
            }
        }

        return super.mouseClicked(mouseX, mouseY, button)
    }

    override fun renderBackground(graphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float) {
        // No-op to avoid double/delayed blur passes
    }

    private fun currentOpeningScale(): Float {
        val progress = ((System.nanoTime() - openedAtNanos) / 280_000_000.0f).coerceIn(0f, 1f)
        if (progress >= 1.0f) return 1.0f
        val ease = 1f - (1f - progress).let { it * it * it }
        return 0.08f + 0.92f * ease
    }

    override fun render(graphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float) {
        // 1. Dim background with warm dark tint (skip heavy blur shader for low-end PC responsiveness)
        graphics.fill(0, 0, width, height, 0xCC0C0A09.toInt())

        val localMouseX = ((mouseX - renderX) / uiScale).toInt()
        val localMouseY = ((mouseY - renderY) / uiScale).toInt()

        val left = 0
        val top = 0
        val panelWidth = BASE_W
        val panelHeight = BASE_H

        val pose = graphics.pose()
        pose.pushPose()
        try {
            pose.translate(renderX, renderY, 0f)
            pose.scale(uiScale, uiScale, 1.0f)

            // Opening animation ease (Guild pop-in)
            val scale = currentOpeningScale()
            if (scale < 1.0f) {
                val cx = BASE_W / 2f
                val cy = BASE_H / 2f
                pose.translate(cx, cy, 0f)
                pose.scale(scale, scale, 1f)
                pose.translate(-cx, -cy, 0f)
            }

            // --- ENCYCLOPEDIA CODEX FRAME ---
            // 1. Antique Leather Outer Binding
            graphics.fill(left, top, left + panelWidth, top + panelHeight, 0xF8181412.toInt())
            drawBorder(graphics, left, top, panelWidth, panelHeight, 0xFF4A3A2C.toInt())
            drawBorder(graphics, left + 1, top + 1, panelWidth - 2, panelHeight - 2, 0xFF2A2018.toInt())

            // 2. Parchment page background (Left & Right pages)
            val pageY = top + 34
            val pageH = panelHeight - 44
            graphics.fill(left + 6, pageY, left + panelWidth - 6, pageY + pageH, 0xF61C1815.toInt())
            drawBorder(graphics, left + 6, pageY, panelWidth - 12, pageH, 0xFF3D2F23.toInt())

            // 3. Central Book Spine Embossed Divider
            val spineX = left + 233
            graphics.fill(spineX, pageY, spineX + 3, pageY + pageH, 0xFF120E0C.toInt())
            graphics.fill(spineX + 1, pageY + 4, spineX + 2, pageY + pageH - 4, 0xFF5C4736.toInt())

            // Top Bookmark Ribbon Tabs
            renderDimensionTabs(graphics, left, top, localMouseX, localMouseY)

            // Header Medallions & Study Progress
            renderHeaderStats(graphics, left, top, panelWidth)

            // Subheader (Search bar & Category pills)
            renderSubheader(graphics, left, top, panelWidth, localMouseX, localMouseY)

            // Left Page: Biome Index List
            renderBiomeList(graphics, left, top, panelHeight, localMouseX, localMouseY)

            // Right Page: Field Observations & Pokemon Grid
            renderBiomeInspector(graphics, left, top, panelWidth, panelHeight, localMouseX, localMouseY, partialTick)

            // Render searchBox inside the scaled canvas at its local bounds
            searchBox?.render(graphics, localMouseX, localMouseY, partialTick)
        } finally {
            pose.popPose()
        }

        // Tooltips rendered on top in screen space
        renderTooltips(graphics, left, top, panelWidth, panelHeight, localMouseX, localMouseY, mouseX, mouseY)
    }

    private fun renderDimensionTabs(graphics: GuiGraphics, left: Int, top: Int, mouseX: Int, mouseY: Int) {
        val tabW = 86
        val tabH = 19
        val tabY = top + 8
        val dims = listOf(
            Triple("overworld", "Overworld", ICON_OVERWORLD),
            Triple("nether", "Nether", ICON_NETHER),
            Triple("end", "The End", ICON_END)
        )

        for (i in dims.indices) {
            val (dimKey, label, icon) = dims[i]
            val tx = left + 14 + i * (tabW + 6)
            val isSelected = selectedDimension == dimKey
            val isUnlocked = BiomeLocatorClientState.isDimensionUnlocked(dimKey)
            val isHovered = mouseX >= tx && mouseX <= tx + tabW && mouseY >= tabY && mouseY <= tabY + tabH

            val bg = when {
                !isUnlocked -> 0xFF1E1714.toInt()
                isSelected -> 0xFF3A2B1E.toInt()
                isHovered -> 0xFF2A2016.toInt()
                else -> 0xFF1F1813.toInt()
            }

            graphics.fill(tx, tabY, tx + tabW, tabY + tabH, bg)
            val borderCol = if (isSelected) 0xFFD4AF37.toInt() else 0xFF4A392A.toInt()
            drawBorder(graphics, tx, tabY, tabW, tabH, borderCol)

            if (isUnlocked) {
                graphics.blit(icon, tx + 6, tabY + 2, 0f, 0f, 16, 16, 16, 16)
                val textColor = if (isSelected) 0xFFFFE8A3.toInt() else 0xFFBCA789.toInt()
                graphics.drawString(font, label, tx + 26, tabY + 5, textColor, false)
            } else {
                graphics.blit(ICON_LOCK, tx + 6, tabY + 2, 0f, 0f, 16, 16, 16, 16)
                graphics.drawString(font, "Bloqueado", tx + 26, tabY + 5, 0xFF7A6A5C.toInt(), false)
            }
        }
    }

    private fun renderHeaderStats(graphics: GuiGraphics, left: Int, top: Int, panelWidth: Int) {
        val count = BiomeLocatorClientState.discoveredCount
        val tokens = BiomeLocatorClientState.tokens
        val progressInTier = BiomeLocatorClientState.tierProgress
        val tierGoal = maxOf(1, BiomeLocatorClientState.currentTierGoal)
        val ratio = (progressInTier.toFloat() / tierGoal.toFloat()).coerceIn(0f, 1f)

        // Token Brass Medallion
        val tokenX = left + 296
        val tokenY = top + 9
        val tokenW = 96
        val tokenH = 17
        graphics.fill(tokenX, tokenY, tokenX + tokenW, tokenY + tokenH, 0xFF2A2012.toInt())
        drawBorder(graphics, tokenX, tokenY, tokenW, tokenH, 0xFFC59B27.toInt())
        graphics.drawCenteredString(font, "$tokens Fichas", tokenX + tokenW / 2, tokenY + 4, 0xFFFFE57F.toInt())

        // Archival Study Bar
        val barX = tokenX + tokenW + 8
        val barY = top + 9
        val barW = 104
        val barH = 17

        graphics.fill(barX, barY, barX + barW, barY + barH, 0xFF19130F.toInt())
        val fillW = (barW * ratio).toInt()
        if (fillW > 0) {
            graphics.fill(barX, barY, barX + fillW, barY + barH, 0xFF5A4325.toInt())
            graphics.fill(barX, barY + barH - 2, barX + fillW, barY + barH, 0xFFD4AF37.toInt())
        }
        drawBorder(graphics, barX, barY, barW, barH, 0xFF4A3724.toInt())
        graphics.drawCenteredString(font, "Estudios: $count ($progressInTier/$tierGoal)", barX + barW / 2, barY + 4, 0xFFF5ECD7.toInt())

        // Stop Tracking Button
        if (BiomeLocatorClientState.activeTrackedBiome != null) {
            val stopX = left + panelWidth - 84
            val stopY = top + 9
            graphics.fill(stopX, stopY, stopX + 72, stopY + 17, 0xFF5E1D1D.toInt())
            drawBorder(graphics, stopX, stopY, 72, 17, 0xFFA83636.toInt())
            graphics.drawCenteredString(font, "Detener", stopX + 36, stopY + 4, 0xFFFFFFFF.toInt())
        }
    }

    private fun renderSubheader(graphics: GuiGraphics, left: Int, top: Int, panelWidth: Int, mouseX: Int, mouseY: Int) {
        val searchX = left + 14
        val searchY = top + 42
        val searchW = 214
        val searchH = 16

        // Search Input Box (styled as a scholar's parchment scroll)
        graphics.fill(searchX, searchY, searchX + searchW, searchY + searchH, 0xFF171310.toInt())
        val searchBorder = if (searchBox?.isFocused == true) 0xFFD4AF37.toInt() else 0xFF4A392A.toInt()
        drawBorder(graphics, searchX, searchY, searchW, searchH, searchBorder)
        graphics.blit(ICON_SEARCH, searchX + 4, searchY + 3, 0f, 0f, 10, 10, 10, 10)

        // Category Pills (styled as antique chapter bookmark ribbons)
        val catY = top + 42
        val catStartX = left + 236
        val categories = listOf("ALL" to "Todos", "Bosque" to "Bosques", "Árido" to "Áridos", "Acuático" to "Acuáticos", "Montaña" to "Montañas", "Gélido" to "Gélidos")
        var currentPillX = catStartX

        for ((catKey, catLabel) in categories) {
            val pw = font.width(catLabel) + 10
            val isSelected = selectedCategory == catKey
            val isHovered = mouseX >= currentPillX && mouseX <= currentPillX + pw && mouseY >= catY && mouseY <= catY + 16

            val bg = when {
                isSelected -> 0xFF4A3724.toInt()
                isHovered -> 0xFF2A2016.toInt()
                else -> 0xFF1A1410.toInt()
            }
            graphics.fill(currentPillX, catY, currentPillX + pw, catY + 16, bg)
            val border = if (isSelected) 0xFFD4AF37.toInt() else 0xFF3D2D1E.toInt()
            drawBorder(graphics, currentPillX, catY, pw, 16, border)

            val textCol = if (isSelected) 0xFFFFE8A3.toInt() else 0xFFBCA789.toInt()
            graphics.drawCenteredString(font, catLabel, currentPillX + pw / 2, catY + 4, textCol)
            currentPillX += pw + 4
        }
    }

    private fun renderBiomeList(graphics: GuiGraphics, left: Int, top: Int, panelHeight: Int, mouseX: Int, mouseY: Int) {
        val listX = left + 14
        val listW = 214

        // "Registrados" + "Historial" Toggle Row
        val regFilterY = top + 61
        val regFilterH = 16
        val regFilterW = 132
        val regHover = mouseX >= listX && mouseX <= listX + regFilterW && mouseY >= regFilterY && mouseY <= regFilterY + regFilterH
        val registeredInDim = BiomeLocatorClientState.allBiomes.count {
            it.dimension.lowercase() == selectedDimension.lowercase() && BiomeLocatorClientState.isBiomeUnlocked(it.id)
        }
        val regBg = when {
            onlyRegisteredFilter -> 0xFF1F3B2E.toInt()
            regHover -> 0xFF2A2016.toInt()
            else -> 0xFF1A1410.toInt()
        }
        val regBorder = when {
            onlyRegisteredFilter -> 0xFF5BC0A7.toInt()
            regHover -> 0xFF5A432F.toInt()
            else -> 0xFF3D2D1E.toInt()
        }
        val regTextCol = if (onlyRegisteredFilter) 0xFF9DE6A6.toInt() else 0xFFBCA789.toInt()
        val regPrefix = if (onlyRegisteredFilter) "✔ " else "☐ "
        graphics.fill(listX, regFilterY, listX + regFilterW, regFilterY + regFilterH, regBg)
        drawBorder(graphics, listX, regFilterY, regFilterW, regFilterH, regBorder)
        val regLabel = font.plainSubstrByWidth("${regPrefix}Registrados ($registeredInDim)", regFilterW - 8)
        graphics.drawString(font, regLabel, listX + 4, regFilterY + 4, regTextCol, false)

        val histX = listX + regFilterW + 4
        val histW = 78
        val histHover = mouseX >= histX && mouseX <= histX + histW && mouseY >= regFilterY && mouseY <= regFilterY + regFilterH
        val histBg = when {
            showHistoryView -> 0xFF4A3724.toInt()
            histHover -> 0xFF2A2016.toInt()
            else -> 0xFF1A1410.toInt()
        }
        val histBorder = if (showHistoryView) 0xFFD4AF37.toInt() else if (histHover) 0xFF5A432F.toInt() else 0xFF3D2D1E.toInt()
        val histTextCol = if (showHistoryView) 0xFFFFE8A3.toInt() else 0xFFBCA789.toInt()
        graphics.fill(histX, regFilterY, histX + histW, regFilterY + regFilterH, histBg)
        drawBorder(graphics, histX, regFilterY, histW, regFilterH, histBorder)
        graphics.drawCenteredString(font, "Historial (${BiomeLocatorClientState.coordinateHistory.size})", histX + histW / 2, regFilterY + 4, histTextCol)

        // Clean Search Banner handling (never overlaps searchBox or filter toggle)
        val hasPokemonMatch = BiomeLocatorClientState.matchedPokemonQuery == searchQuery && BiomeLocatorClientState.matchedPokemonName.isNotBlank()
        val hasSearch = searchQuery.isNotBlank()

        val listY = getLeftListY(top)
        val listH = getLeftListH(top)

        if (hasSearch) {
            val bannerY = top + 80
            val matchCount = getFilteredBiomes().size
            graphics.fill(listX, bannerY, listX + listW, bannerY + 16, 0xFF2A2012.toInt())
            drawBorder(graphics, listX, bannerY, listW, 16, 0xFFC59B27.toInt())

            val bannerRaw = if (hasPokemonMatch) {
                "Hábitats de: ${BiomeLocatorClientState.matchedPokemonName} ($matchCount)"
            } else {
                "Filtrando: $searchQuery ($matchCount biomas)"
            }
            val clippedBanner = font.plainSubstrByWidth(bannerRaw, listW - 10)
            graphics.drawString(font, clippedBanner, listX + 5, bannerY + 4, 0xFFFFE8A3.toInt(), false)
        }

        // List frame (Parchment folio column)
        graphics.fill(listX, listY, listX + listW, listY + listH, 0xFF14100D.toInt())
        drawBorder(graphics, listX, listY, listW, listH, 0xFF3A2D22.toInt())

        enableScaledScissor(graphics, listX + 1, listY + 1, listX + listW - 1, listY + listH - 1)

        val filtered = getFilteredBiomes()
        val cardH = 34
        val cardGap = 4
        val cardW = listW - 8

        for (i in filtered.indices) {
            val cy = listY + 3 + i * (cardH + cardGap) - leftScrollOffset.toInt()
            if (cy + cardH < listY || cy > listY + listH) continue

            val biome = filtered[i]
            val isSelected = selectedBiome?.id == biome.id
            val isUnlocked = BiomeLocatorClientState.isBiomeUnlocked(biome.id)
            val isTracked = BiomeLocatorClientState.isBiomeTracked(biome.id)
            val isHovered = mouseX >= listX + 3 && mouseX <= listX + listW - 5 && mouseY >= cy && mouseY <= cy + cardH

            val bg = when {
                isSelected -> 0xFF3A2A1B.toInt()
                isHovered -> 0xFF261D15.toInt()
                else -> 0xFF1A1410.toInt()
            }
            val border = when {
                isSelected -> 0xFFD4AF37.toInt()
                isTracked -> 0xFF5BC0A7.toInt()
                isHovered -> 0xFF5A432F.toInt()
                else -> 0xFF30241A.toInt()
            }

            graphics.fill(listX + 3, cy, listX + 3 + cardW, cy + cardH, bg)
            drawBorder(graphics, listX + 3, cy, cardW, cardH, border)

            // Biome Name translated to Spanish and strictly clipped to card width
            val nameColor = if (isSelected) 0xFFFFFAEB.toInt() else 0xFFE2D6C3.toInt()
            val displayBiomeName = resolveDisplayBiomeName(biome.id, biome.name)
            val clippedName = font.plainSubstrByWidth(displayBiomeName, cardW - 10)
            graphics.drawString(font, clippedName, listX + 7, cy + 4, nameColor, false)

            // Category & Status Tag strictly clipped to card width
            val statusLabel = if (isTracked) "§bRastreando" else if (isUnlocked) "§aRegistrado" else "§7Inexplorado"
            val subtextRaw = "${biome.category} • $statusLabel"
            val clippedSubtext = font.plainSubstrByWidth(subtextRaw, cardW - 10)
            graphics.drawString(font, clippedSubtext, listX + 7, cy + 18, 0xFF9E8B75.toInt(), false)
        }

        graphics.disableScissor()

        // Antique Scrollbar
        if (leftMaxScroll > 0) {
            val barW = 6
            val barH = listH - 6
            val barX = listX + listW - 7
            val barY = listY + 3
            val thumbH = maxOf(16, (barH * (listH / (leftMaxScroll + listH))).toInt())
            val thumbY = barY + ((barH - thumbH) * (leftScrollOffset / leftMaxScroll)).toInt()

            graphics.fill(barX, barY, barX + barW, barY + barH, 0xFF19130F.toInt())
            graphics.fill(barX, thumbY, barX + barW, thumbY + thumbH, 0xFFC59B27.toInt())
            graphics.renderOutline(barX, thumbY, barW, thumbH, 0xFFF3E9D2.toInt())
        }
    }

    private fun renderBiomeInspector(graphics: GuiGraphics, left: Int, top: Int, panelWidth: Int, panelHeight: Int, mouseX: Int, mouseY: Int, partialTick: Float) {
        val rightX = left + 242
        val rightY = top + 68
        val rightW = panelWidth - 256
        val rightH = panelHeight - 78

        // Frame
        graphics.fill(rightX, rightY, rightX + rightW, rightY + rightH, 0xFF14100D.toInt())
        drawBorder(graphics, rightX, rightY, rightW, rightH, 0xFF3A2D22.toInt())

        if (showHistoryView) {
            renderHistoryPanel(graphics, rightX, rightY, rightW, rightH, mouseX, mouseY)
            return
        }

        val biome = selectedBiome
        if (biome == null) {
            graphics.drawCenteredString(font, "Selecciona un bioma para consultar sus registros y especies.", rightX + rightW / 2, rightY + rightH / 2 - 6, 0xFF9E8B75.toInt())
            return
        }

        val isUnlocked = BiomeLocatorClientState.isBiomeUnlocked(biome.id)
        val isTracked = BiomeLocatorClientState.isBiomeTracked(biome.id)

        // Action Button(s)
        val actionBtnH = 18
        val actionBtnY = rightY + 8
        val titleMaxWidth: Int

        if (isUnlocked) {
            val primaryW = 64
            val primaryX = rightX + rightW - primaryW - 8
            val anotherW = 86
            val anotherX = primaryX - anotherW - 4
            titleMaxWidth = (anotherX - rightX - 10).coerceAtLeast(40)

            val isHoverAnother = mouseX >= anotherX && mouseX <= anotherX + anotherW && mouseY >= actionBtnY && mouseY <= actionBtnY + actionBtnH
            val anotherBg = if (isHoverAnother) 0xFF24546B.toInt() else 0xFF1A3D4F.toInt()
            graphics.fill(anotherX, actionBtnY, anotherX + anotherW, actionBtnY + actionBtnH, anotherBg)
            drawBorder(graphics, anotherX, actionBtnY, anotherW, actionBtnH, 0xFF5BC0E8.toInt())
            graphics.drawCenteredString(font, "Rastrear otro", anotherX + anotherW / 2, actionBtnY + 5, 0xFFE6FAFF.toInt())

            val isHoverPrimary = mouseX >= primaryX && mouseX <= primaryX + primaryW && mouseY >= actionBtnY && mouseY <= actionBtnY + actionBtnH
            val (btnLabel, btnBg, btnBorder) = if (isTracked) {
                Triple("Detener", if (isHoverPrimary) 0xFF6D2424.toInt() else 0xFF541A1A.toInt(), 0xFFA83636.toInt())
            } else {
                Triple("Rastrear", if (isHoverPrimary) 0xFF3D6B58.toInt() else 0xFF2C5243.toInt(), 0xFF5BC0A7.toInt())
            }
            graphics.fill(primaryX, actionBtnY, primaryX + primaryW, actionBtnY + actionBtnH, btnBg)
            drawBorder(graphics, primaryX, actionBtnY, primaryW, actionBtnH, btnBorder)
            graphics.drawCenteredString(font, btnLabel, primaryX + primaryW / 2, actionBtnY + 5, 0xFFFFFFFF.toInt())
        } else {
            val actionBtnW = 138
            val actionBtnX = rightX + rightW - actionBtnW - 8
            titleMaxWidth = (actionBtnX - rightX - 12).coerceAtLeast(40)
            val isHoverAction = mouseX >= actionBtnX && mouseX <= actionBtnX + actionBtnW && mouseY >= actionBtnY && mouseY <= actionBtnY + actionBtnH

            val (btnLabel, btnBg, btnBorder) = if (BiomeLocatorClientState.tokens > 0) {
                Triple("Desbloquear (1 Ficha)", if (isHoverAction) 0xFF6B551C.toInt() else 0xFF524013.toInt(), 0xFFD4AF37.toInt())
            } else {
                Triple("Fichas Insuficientes", 0xFF261D15.toInt(), 0xFF3D2F23.toInt())
            }

            graphics.fill(actionBtnX, actionBtnY, actionBtnX + actionBtnW, actionBtnY + actionBtnH, btnBg)
            drawBorder(graphics, actionBtnX, actionBtnY, actionBtnW, actionBtnH, btnBorder)
            graphics.drawCenteredString(font, btnLabel, actionBtnX + actionBtnW / 2, actionBtnY + 5, 0xFFFFFFFF.toInt())
        }

        // Inspector Header strictly bounded to not touch action button(s)
        val displayBiomeTitle = resolveDisplayBiomeName(biome.id, biome.name)
        val clippedTitle = font.plainSubstrByWidth(displayBiomeTitle, titleMaxWidth)
        graphics.drawString(font, clippedTitle, rightX + 8, rightY + 8, 0xFFFFFAEB.toInt(), false)

        val clippedCat = font.plainSubstrByWidth("Hábitat: ${biome.category}", titleMaxWidth)
        graphics.drawString(font, clippedCat, rightX + 8, rightY + 20, 0xFF9E8B75.toInt(), false)

        // Horizontal separator line
        graphics.fill(rightX + 6, rightY + 32, rightX + rightW - 6, rightY + 33, 0xFF3A2D22.toInt())

        // --- POKEMON GRID (CUADRÍCULA DE 2 COLUMNAS) ---
        val spawnsListY = rightY + 36
        val spawnsListH = rightH - 40
        enableScaledScissor(graphics, rightX + 2, spawnsListY, rightX + rightW - 2, spawnsListY + spawnsListH)
        try {
            val spawns = getFilteredSpawns()
            if (spawns.isEmpty()) {
                if (!BiomeLocatorClientState.biomeSpawnsCache.containsKey(biome.id)) {
                    graphics.drawCenteredString(font, "Consultando archivos de hábitat...", rightX + rightW / 2, spawnsListY + 36, 0xFFBCA789.toInt())
                } else {
                    graphics.drawCenteredString(font, "No se registran especies silvestres en este hábitat.", rightX + rightW / 2, spawnsListY + 36, 0xFF7A6A5C.toInt())
                }
            } else {
                val cardW = (rightW - 18) / 2
                val cardH = 50
                val cardGap = 5
                val animAngle = ((System.currentTimeMillis() % 16000L) / 16000f) * 360f

                for (i in spawns.indices) {
                    val col = i % 2
                    val row = i / 2
                    val cx = rightX + 6 + col * (cardW + 6)
                    val cy = spawnsListY + 4 + row * (cardH + cardGap) - rightScrollOffset.toInt()

                    if (cy + cardH < spawnsListY || cy > spawnsListY + spawnsListH) continue

                    val spawn = spawns[i]

                    // Check if this card matches the active search query
                    val isSearchHit = searchQuery.isNotBlank() && (spawn.displayName.lowercase().contains(searchQuery) || spawn.speciesId.lowercase().contains(searchQuery))

                    // Card background (folio card)
                    val cardBg = if (isSearchHit) 0xFF2E2415.toInt() else 0xFF19130F.toInt()
                    val cardBorder = if (isSearchHit) 0xFFFFD700.toInt() else 0xFF3A2D22.toInt()
                    graphics.fill(cx, cy, cx + cardW, cy + cardH, cardBg)
                    drawBorder(graphics, cx, cy, cardW, cardH, cardBorder)

                    // Left decorative gold strip (sin colores de rareza)
                    graphics.fill(cx, cy, cx + 3, cy + cardH, if (isSearchHit) 0xFFFFD700.toInt() else 0xFFC59B27.toInt())

                    // Modelo 3D cacheado en miniatura con fallback a sprite 2D si falla
                    val modelBoxX = cx + 6
                    val modelBoxY = cy + 6
                    val modelBoxSize = 38
                    graphics.fill(modelBoxX, modelBoxY, modelBoxX + modelBoxSize, modelBoxY + modelBoxSize, 0xFF100D0B.toInt())
                    drawBorder(graphics, modelBoxX, modelBoxY, modelBoxSize, modelBoxSize, 0xFF2B2017.toInt())

                    var rendered3d = false
                    val cachedModel = getCachedSpawnModel(spawn)
                    val clipX1 = maxOf(rightX + 2, modelBoxX + 1)
                    val clipY1 = maxOf(spawnsListY, modelBoxY + 1)
                    val clipX2 = minOf(rightX + rightW - 2, modelBoxX + modelBoxSize - 1)
                    val clipY2 = minOf(spawnsListY + spawnsListH, modelBoxY + modelBoxSize - 1)
                    if (cachedModel != null && clipX2 > clipX1 && clipY2 > clipY1) {
                        graphics.flush()
                        RenderSystem.enableDepthTest()
                        enableScaledScissor(graphics, clipX1, clipY1, clipX2, clipY2)
                        val pose = graphics.pose()
                        pose.pushPose()
                        try {
                            val modelCenterX = modelBoxX + modelBoxSize / 2.0
                            val modelTranslateY = modelBoxY + 5.0
                            pose.translate(modelCenterX, modelTranslateY, 150.0)
                            pose.scale(1.0f, 1.0f, uiScale * currentOpeningScale())
                            val rotation = Quaternionf().rotationXYZ(
                                Math.toRadians(13.0).toFloat(),
                                Math.toRadians(animAngle.toDouble()).toFloat(),
                                0f
                            )
                            cachedModel.state.currentAspects = cachedModel.renderable.aspects
                            drawProfilePokemon(
                                renderablePokemon = cachedModel.renderable,
                                matrixStack = pose,
                                rotation = rotation,
                                poseType = PoseType.PROFILE,
                                state = cachedModel.state,
                                partialTicks = partialTick,
                                scale = 11.5f,
                                profileTransformType = ProfileTransformType.SUMMARY
                            )
                            rendered3d = true
                        } catch (_: Throwable) {
                            rendered3d = false
                        } finally {
                            pose.popPose()
                            graphics.flush()
                            graphics.disableScissor()
                            RenderSystem.disableDepthTest()
                        }
                    }

                    if (!rendered3d) {
                        val itemStack = getCachedSpawnItem(spawn)
                        if (!itemStack.isEmpty) {
                            graphics.pose().pushPose()
                            graphics.pose().translate((modelBoxX + 3).toFloat(), (modelBoxY + 3).toFloat(), 0f)
                            graphics.pose().scale(2.0f, 2.0f, 1.0f)
                            graphics.renderItem(itemStack, 0, 0)
                            graphics.pose().popPose()
                        }
                    }

                    // Solo nombre del Pokémon (sin rarezas, probabilidades ni condiciones)
                    val infoX = cx + 48
                    val infoW = cardW - 54
                    val clippedName = font.plainSubstrByWidth(spawn.displayName, infoW)
                    graphics.drawString(font, clippedName, infoX, cy + 21, 0xFFFFFAEB.toInt(), false)
                }
            }
        } finally {
            graphics.disableScissor()
        }

        // Right Scrollbar
        if (rightMaxScroll > 0) {
            val barW = 6
            val barH = spawnsListH
            val barX = rightX + rightW - 7
            val barY = spawnsListY
            val thumbH = maxOf(16, (barH * (spawnsListH / (rightMaxScroll + spawnsListH))).toInt())
            val thumbY = barY + ((barH - thumbH) * (rightScrollOffset / rightMaxScroll)).toInt()

            graphics.fill(barX, barY, barX + barW, barY + barH, 0xFF19130F.toInt())
            graphics.fill(barX, thumbY, barX + barW, thumbY + thumbH, 0xFFD4AF37.toInt())
            graphics.renderOutline(barX, thumbY, barW, thumbH, 0xFFF3E9D2.toInt())
        }
    }

    private fun renderTooltips(graphics: GuiGraphics, left: Int, top: Int, panelWidth: Int, panelHeight: Int, localMouseX: Int, localMouseY: Int, screenMouseX: Int, screenMouseY: Int) {
        val tabW = 86
        val tabH = 19
        val tabY = top + 8
        val dims = listOf("overworld" to "Overworld", "nether" to "Nether", "end" to "The End")

        for (i in dims.indices) {
            val (dimKey, label) = dims[i]
            val tx = left + 14 + i * (tabW + 6)
            if (localMouseX >= tx && localMouseX <= tx + tabW && localMouseY >= tabY && localMouseY <= tabY + tabH) {
                if (!BiomeLocatorClientState.isDimensionUnlocked(dimKey)) {
                    val tooltip = listOf(
                        Component.literal("§cDimensión Bloqueada"),
                        Component.literal("§7Viaja al " + label + " para registrar sus hábitats en este códex.")
                    )
                    graphics.renderComponentTooltip(font, tooltip, screenMouseX, screenMouseY)
                }
            }
        }

        // Tooltip for free "Rastrear otro" button
        selectedBiome?.let { b ->
            if (BiomeLocatorClientState.isBiomeUnlocked(b.id)) {
                val rightX = left + 242
                val rightY = top + 68
                val rightW = panelWidth - 256
                val primaryW = 64
                val primaryX = rightX + rightW - primaryW - 8
                val anotherW = 86
                val anotherX = primaryX - anotherW - 4
                val actionBtnY = rightY + 8
                val actionBtnH = 18
                if (localMouseX >= anotherX && localMouseX <= anotherX + anotherW && localMouseY >= actionBtnY && localMouseY <= actionBtnY + actionBtnH) {
                    val tooltip = listOf(
                        Component.literal("§bRastrear otro §a(Gratis)"),
                        Component.literal("§7Busca una instancia diferente de este bioma"),
                        Component.literal("§7sin gastar ninguna Ficha adicional.")
                    )
                    graphics.renderComponentTooltip(font, tooltip, screenMouseX, screenMouseY)
                }
            }
        }
    }

    private fun getCachedSpawnModel(spawn: CobblemonSpawnIntegration.BiomePokemonSpawnEntry): CachedSpawnModel? {
        val key = "${spawn.speciesId}#${spawn.aspects.sorted().joinToString(",")}"
        if (spawnModelCache.containsKey(key)) return spawnModelCache[key]

        val built = runCatching {
            val baseSpecies = spawn.speciesId.substringAfter(':').substringBefore('#').lowercase()
                .replace("_galarian", "").replace("-galarian", "").replace("_galar", "").replace("-galar", "")
                .replace("_alolan", "").replace("-alolan", "").replace("_alola", "").replace("-alola", "")
                .replace("_hisuian", "").replace("-hisuian", "").replace("_hisui", "").replace("-hisui", "")
                .replace("_paldean", "").replace("-paldean", "").replace("_paldea", "").replace("-paldea", "")
            val namespace = if (':' in spawn.speciesId) spawn.speciesId.substringBefore(':').lowercase() else "cobblemon"
            val speciesRes = ResourceLocation.tryParse("$namespace:$baseSpecies") ?: return@runCatching null
            val species = PokemonSpecies.getByIdentifier(speciesRes) ?: return@runCatching null

            val aspects = LinkedHashSet<String>()
            for (aspect in spawn.aspects) {
                val clean = aspect.trim().lowercase()
                if (clean.isNotBlank()) aspects.add(clean)
            }

            val rawForm = spawn.speciesId.substringAfter('#', "").trim()
            val checkStr = "${spawn.speciesId} ${spawn.displayName} ${spawn.aspects.joinToString(" ")}".lowercase()
            val regionalTokens = buildList {
                if (checkStr.contains("galar")) add("galar")
                if (checkStr.contains("hisui")) add("hisui")
                if (checkStr.contains("alola")) add("alola")
                if (checkStr.contains("paldea")) add("paldea")
            }

            val matchedForm = species.forms.firstOrNull { form ->
                (rawForm.isNotBlank() && (form.formOnlyShowdownId().equals(rawForm, true) || form.name.equals(rawForm, true))) ||
                    regionalTokens.any { tok -> form.name.contains(tok, true) || form.formOnlyShowdownId().contains(tok, true) }
            }
            if (matchedForm != null) {
                aspects.addAll(matchedForm.aspects)
            }

            val aspectSet = aspects.toSet()
            val renderable = RenderablePokemon(species, aspectSet)
            val state = FloatingState().also { it.currentAspects = aspectSet }
            CachedSpawnModel(renderable, state)
        }.getOrNull()

        spawnModelCache[key] = built
        return built
    }

    private fun getCachedSpawnItem(spawn: CobblemonSpawnIntegration.BiomePokemonSpawnEntry): ItemStack {
        val key = "${spawn.speciesId}#${spawn.aspects.sorted().joinToString(",")}"
        return spawnItemCache.computeIfAbsent(key) {
            runCatching {
                val baseSpecies = spawn.speciesId.substringAfter(':').substringBefore('#').lowercase()
                    .replace("_galarian", "").replace("-galarian", "").replace("_galar", "").replace("-galar", "")
                    .replace("_alolan", "").replace("-alolan", "").replace("_alola", "").replace("-alola", "")
                    .replace("_hisuian", "").replace("-hisuian", "").replace("_hisui", "").replace("-hisui", "")
                    .replace("_paldean", "").replace("-paldean", "").replace("_paldea", "").replace("-paldea", "")
                val query = StringBuilder(baseSpecies)
                val checkStr = "${spawn.speciesId} ${spawn.displayName} ${spawn.aspects.joinToString(" ")}".lowercase()
                if (checkStr.contains("galar")) query.append(" galarian")
                if (checkStr.contains("hisui")) query.append(" hisuian")
                if (checkStr.contains("alola")) query.append(" alolan")
                if (checkStr.contains("paldea")) query.append(" paldean")
                val props = PokemonProperties.Companion.parse(query.toString())
                PokemonItem.from(props, 1)
            }.getOrDefault(ItemStack.EMPTY)
        }
    }

    private fun renderHistoryPanel(graphics: GuiGraphics, rightX: Int, rightY: Int, rightW: Int, rightH: Int, mouseX: Int, mouseY: Int) {
        graphics.drawString(font, "Historial de Coordenadas", rightX + 8, rightY + 8, 0xFFFFFAEB.toInt(), false)
        graphics.drawString(font, "Registro personal de biomas localizados", rightX + 8, rightY + 20, 0xFF9E8B75.toInt(), false)
        graphics.fill(rightX + 6, rightY + 32, rightX + rightW - 6, rightY + 33, 0xFF3A2D22.toInt())

        val histListY = rightY + 36
        val histListH = rightH - 40
        val history = BiomeLocatorClientState.coordinateHistory
        if (history.isEmpty()) {
            graphics.drawCenteredString(font, "Aún no has rastreado ningún bioma.", rightX + rightW / 2, histListY + 40, 0xFF7A6A5C.toInt())
            return
        }

        enableScaledScissor(graphics, rightX + 2, histListY, rightX + rightW - 2, histListY + histListH)
        try {
            val rowH = 38
            for (i in history.indices) {
                val rec = history[i]
                val cy = histListY + 4 + i * rowH - rightScrollOffset.toInt()
                if (cy + 34 < histListY || cy > histListY + histListH) continue

                val cardX = rightX + 6
                val cardW = rightW - 18
                graphics.fill(cardX, cy, cardX + cardW, cy + 34, 0xFF19130F.toInt())
                drawBorder(graphics, cardX, cy, cardW, 34, 0xFF3A2D22.toInt())
                graphics.fill(cardX, cy, cardX + 3, cy + 34, 0xFFD4AF37.toInt())

                val btnW = 58
                val btnX = cardX + cardW - btnW - 6
                val btnY = cy + 8
                val hoveredBtn = mouseX >= btnX && mouseX <= btnX + btnW && mouseY >= btnY && mouseY <= btnY + 18
                graphics.fill(btnX, btnY, btnX + btnW, btnY + 18, if (hoveredBtn) 0xFF3D6B58.toInt() else 0xFF2C5243.toInt())
                drawBorder(graphics, btnX, btnY, btnW, 18, 0xFF5BC0A7.toInt())
                graphics.drawCenteredString(font, "Rastrear", btnX + btnW / 2, btnY + 5, 0xFFFFFFFF.toInt())

                val dimLabel = when (rec.dimension.lowercase()) {
                    "nether" -> "Nether"
                    "end" -> "End"
                    else -> "Overworld"
                }
                val title = font.plainSubstrByWidth(resolveDisplayBiomeName(rec.biomeId, rec.biomeName), (btnX - cardX - 14).coerceAtLeast(40))
                graphics.drawString(font, title, cardX + 8, cy + 5, 0xFFFFFAEB.toInt(), false)
                val dateStr = if (rec.foundAtMs > 0L) historyDateFormat.format(Date(rec.foundAtMs)) else ""
                val coordsLine = font.plainSubstrByWidth("$dimLabel · X:${rec.x} Y:${rec.y} Z:${rec.z} · $dateStr", (btnX - cardX - 14).coerceAtLeast(40))
                graphics.drawString(font, coordsLine, cardX + 8, cy + 19, 0xFF9E8B75.toInt(), false)
            }
        } finally {
            graphics.disableScissor()
        }

        if (rightMaxScroll > 0) {
            val barW = 6
            val barH = histListH
            val barX = rightX + rightW - 7
            val barY = histListY
            val thumbH = maxOf(16, (barH * (histListH / (rightMaxScroll + histListH))).toInt())
            val thumbY = barY + ((barH - thumbH) * (rightScrollOffset / rightMaxScroll)).toInt()
            graphics.fill(barX, barY, barX + barW, barY + barH, 0xFF19130F.toInt())
            graphics.fill(barX, thumbY, barX + barW, thumbY + thumbH, 0xFFD4AF37.toInt())
            graphics.renderOutline(barX, thumbY, barW, thumbH, 0xFFF3E9D2.toInt())
        }
    }

    private fun drawBorder(graphics: GuiGraphics, x: Int, y: Int, w: Int, h: Int, color: Int) {
        graphics.fill(x, y, x + w, y + 1, color)
        graphics.fill(x, y + h - 1, x + w, y + h, color)
        graphics.fill(x, y + 1, x + 1, y + h - 1, color)
        graphics.fill(x + w - 1, y + 1, x + w, y + h - 1, color)
    }

    override fun isPauseScreen(): Boolean = false
}
