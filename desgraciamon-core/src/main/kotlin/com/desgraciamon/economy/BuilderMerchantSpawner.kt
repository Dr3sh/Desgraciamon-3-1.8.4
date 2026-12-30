package com.desgraciamon.economy

import com.google.gson.GsonBuilder
import com.google.gson.JsonParser
import fr.harmex.cobbledollars.common.world.entity.CobbleDollarsEntities
import fr.harmex.cobbledollars.common.world.entity.CobbleMerchant
import net.minecraft.ChatFormatting
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import org.slf4j.LoggerFactory
import java.io.File
import java.math.BigInteger

data class BuilderVendorConfig(
    var vendorName: String = "Maestro Constructor"
)

object BuilderMerchantSpawner {
    private val logger = LoggerFactory.getLogger("desgraciamon4-economy")
    private val gson = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()
    private val vendorConfigFile = File("config/desgraciamon4_economy/builder_vendor.json")
    private val shopConfigFile = File("config/desgraciamon4_economy/builder_shop.json")

    var config: BuilderVendorConfig = BuilderVendorConfig()
        private set

    private data class BuilderOfferEntry(val stack: ItemStack, val price: Long)
    private data class BuilderCategoryEntry(val name: String, val offers: List<BuilderOfferEntry>)

    fun loadConfig() {
        try {
            vendorConfigFile.parentFile?.mkdirs()
            if (!vendorConfigFile.exists()) {
                config = BuilderVendorConfig()
                saveConfig()
                return
            }
            config = gson.fromJson(vendorConfigFile.reader(Charsets.UTF_8), BuilderVendorConfig::class.java)
                ?: BuilderVendorConfig()
            if (config.vendorName.isBlank()) {
                config.vendorName = "Maestro Constructor"
            }
            saveConfig()
        } catch (e: Throwable) {
            logger.error("Error cargando builder_vendor.json", e)
            config = BuilderVendorConfig()
        }
    }

    fun saveConfig() {
        try {
            vendorConfigFile.parentFile?.mkdirs()
            vendorConfigFile.writeText(gson.toJson(config), Charsets.UTF_8)
        } catch (e: Throwable) {
            logger.error("Error guardando builder_vendor.json", e)
        }
    }

    private fun loadBuilderCategories(): List<BuilderCategoryEntry> {
        if (!shopConfigFile.exists()) {
            logger.warn("builder_shop.json no encontrado en ${shopConfigFile.absolutePath}")
            return emptyList()
        }
        val categories = ArrayList<BuilderCategoryEntry>()
        try {
            val rootArray = JsonParser.parseReader(shopConfigFile.reader(Charsets.UTF_8)).asJsonArray
            for (element in rootArray) {
                if (!element.isJsonObject) continue
                val obj = element.asJsonObject
                for ((catName, offersElement) in obj.entrySet()) {
                    val offersArray = offersElement.asJsonArray
                    val offersList = ArrayList<BuilderOfferEntry>()
                    for (offerEl in offersArray) {
                        val offerObj = offerEl.asJsonObject
                        val itemId = offerObj.get("item").asString
                        val price = offerObj.get("price").asLong
                        val rl = ResourceLocation.tryParse(itemId)
                        if (rl == null) {
                            logger.warn("ID de ítem inválido en builder_shop.json: '$itemId' (omitido)")
                            continue
                        }
                        val item = BuiltInRegistries.ITEM.getOptional(rl).orElse(null)
                        if (item == null || item == Items.AIR) {
                            logger.warn("Ítem no encontrado en builder_shop.json: '$itemId' (omitido)")
                            continue
                        }
                        val stack = ItemStack(item)
                        if (!stack.isEmpty && price > 0L) {
                            offersList.add(BuilderOfferEntry(stack, price))
                        } else {
                            logger.warn("Oferta inválida en builder_shop.json para '$itemId' con precio $price (omitida)")
                        }
                    }
                    if (offersList.isNotEmpty()) {
                        categories.add(BuilderCategoryEntry(catName, offersList))
                    }
                }
            }
            logger.info("Cargadas ${categories.size} categorías de construcción para ${config.vendorName}.")
        } catch (e: Throwable) {
            logger.error("Error al cargar builder_shop.json", e)
        }
        return categories
    }

    /**
     * Recarga la configuración de nombre y la tienda del vendedor constructor.
     * Devuelve la cantidad de categorías cargadas.
     */
    fun reloadBuilderShop(): Int {
        loadConfig()
        return loadBuilderCategories().size
    }

    private fun buildCobbleDollarsShop(entries: List<BuilderCategoryEntry>): Any? {
        return try {
            val offerClass = Class.forName("fr.harmex.cobbledollars.common.api.shop.Offer")
            val offerCtor = offerClass.getConstructor(ItemStack::class.java, BigInteger::class.java, Int::class.javaPrimitiveType)

            val categoryClass = Class.forName("fr.harmex.cobbledollars.common.api.shop.Category")
            val categoryCtor = categoryClass.getConstructor(String::class.java, List::class.java)

            val shopClass = Class.forName("fr.harmex.cobbledollars.common.api.shop.Shop")
            val shopCtor = shopClass.getConstructor(List::class.java)

            val categories = ArrayList<Any>(entries.size)
            for (entry in entries) {
                val offers = ArrayList<Any>(entry.offers.size)
                for (offer in entry.offers) {
                    if (offer.stack.isEmpty) continue
                    offers.add(offerCtor.newInstance(offer.stack.copy(), BigInteger.valueOf(offer.price), -1))
                }
                if (offers.isNotEmpty()) {
                    categories.add(categoryCtor.newInstance(entry.name, offers))
                }
            }
            shopCtor.newInstance(categories)
        } catch (e: Throwable) {
            logger.error("Error construyendo Shop de CobbleDollars 2.0 para ${config.vendorName}", e)
            null
        }
    }

    private fun applyShopToMerchant(merchant: CobbleMerchant, entries: List<BuilderCategoryEntry>): Boolean {
        val shopObj = buildCobbleDollarsShop(entries) ?: return false
        return try {
            val inlineClass = Class.forName("fr.harmex.cobbledollars.common.world.item.trading.CobbleDollarsShopHolder\$ShopRef\$Inline")
            val shopClass = Class.forName("fr.harmex.cobbledollars.common.api.shop.Shop")
            val inlineCtor = inlineClass.getConstructor(shopClass)
            val shopRef = inlineCtor.newInstance(shopObj)

            val shopRefInterface = Class.forName("fr.harmex.cobbledollars.common.world.item.trading.CobbleDollarsShopHolder\$ShopRef")
            val setShopRefMethod = merchant.javaClass.getMethod("setShopRef", shopRefInterface)
            setShopRefMethod.invoke(merchant, shopRef)
            true
        } catch (e: Throwable) {
            logger.error("Error aplicando ShopRef a CobbleMerchant ${config.vendorName}", e)
            false
        }
    }

    fun spawn(player: ServerPlayer, noAi: Boolean = true): Boolean {
        return try {
            val level = player.serverLevel()
            val merchant = CobbleMerchant(CobbleDollarsEntities.COBBLE_MERCHANT, level)
            merchant.moveTo(player.x, player.y, player.z, player.yRot, 0f)
            merchant.customName = Component.literal(config.vendorName).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
            merchant.isCustomNameVisible = true
            merchant.isInvulnerable = true
            merchant.setNoAi(noAi)
            merchant.setPersistenceRequired()
            val categories = loadBuilderCategories()
            if (!applyShopToMerchant(merchant, categories)) {
                return false
            }
            level.addFreshEntity(merchant)
            true
        } catch (e: Throwable) {
            logger.error("Error al spawnear ${config.vendorName}", e)
            false
        }
    }
}
